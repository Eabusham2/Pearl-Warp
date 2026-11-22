package dev.pearlwarp;

import java.util.Map;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.thrown.EnderPearlEntity;
import net.minecraft.item.Items;
import net.minecraft.util.ActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

public final class PearlWarp implements ClientModInitializer {
    private static final LandingTracker TRACKER = new LandingTracker();
    private static final GlideHandoff HANDOFF = new GlideHandoff();
    private static WarpSettings settings = WarpSettings.DEFAULTS;
    private static ClientWorld level;
    private static ClientPlayerEntity localPlayer;
    private static long ticks;
    private static float baseFov;
    private static ApproachCue approach;
    private record Departure(PearlSight view, Map<Integer, Vec3d> seen, ApproachCue cue, double pulse, long tick) {}
    private record Arrival(WarpMotion motion, PearlSight departure, Vec3d target) {}
    private static Departure departure;
    private static Arrival arrival;
    private static Vec3d landedAt; // also set for confirmed hidden landings, independently of animation
    private static boolean cameraShifted;
    private static boolean worldFrame;
    private static float frameBoost;

    @Override
    public void onInitializeClient() {
        settings = WarpSettings.load(FabricLoader.getInstance().getConfigDir().resolve("pearlwarp.properties"));

        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (world.isClient() && player.getStackInHand(hand).isOf(Items.ENDER_PEARL)
                    && !player.getItemCooldownManager().isCoolingDown(player.getStackInHand(hand))
                    && inSession(world) && player == localPlayer) {
                TRACKER.cast(player.getEntityPos(), player.getEyePos(), ticks);
            }
            return ActionResult.PASS; // Never consume or send the interaction ourselves.
        });
        ClientEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (entity instanceof EnderPearlEntity pearl && inSession(world)) {
                TRACKER.spawned(pearl.getId(), pearl.getOwner() == localPlayer, pearl.getEntityPos(), ticks);
                if (TRACKER.tracks(pearl.getId())) {
                    TRACKER.forecastAtLaunch(pearl.getId(), pearl.getEntityPos(), ImpactForecast.next(pearl), ticks);
                    updateApproach(ticks + (double) partialTick());
                }
            }
        });
        ClientEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            if (entity instanceof EnderPearlEntity pearl && inSession(world)) {
                ApproachCue cue = approach;
                if ((cue == null || cue.id() != pearl.getId()) && departure != null) cue = departure.cue;
                Vec3d contact = cue != null && cue.id() == pearl.getId() ? cue.contact() : null;
                TRACKER.removed(pearl.getId(), pearl.getEntityPos(), pearl.getTrackedPosition().getPos(), contact, ticks);
                tryStart();
            }
        });
        // In 1.21.11 this event runs after tickEntities. The start event would predict
        // from a one-tick-old position and can miss the entire lead-in before the packet.
        ClientTickEvents.END_WORLD_TICK.register(world -> {
            if (inSession(world)) {
                TRACKER.expire(++ticks);
                if (departure != null && !LandingTracker.canMatch(departure.tick, ticks)) departure = null;
                // A side-wall impact can leave the player falling several blocks straight
                // down the same face. Leave the landing column horizontally, not vertically.
                if (landedAt != null && Math.hypot(localPlayer.getX() - landedAt.x, localPlayer.getZ() - landedAt.z) > 2) {
                    landedAt = null;
                }
                if (arrival != null && arrival.motion.progress(ticks) >= 1) {
                    arrival = null;
                    HANDOFF.forget();
                }
                updateApproach(ticks);
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> reset(null, null));
    }

    private static boolean inSession(World source) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (source != client.world) return false;
        if (source == null || client.player == null || !client.player.isAlive()
                || client.player.isSpectator() || !settings.enabled()) {
            if (level != null) reset(null, null);
            return false;
        }
        if (client.world != level || client.player != localPlayer) reset(client.world, client.player);
        return true;
    }

    private static void reset(ClientWorld world, ClientPlayerEntity player) {
        TRACKER.clear();
        approach = null;
        departure = null;
        arrival = null;
        landedAt = null;
        cameraShifted = false;
        worldFrame = false;
        frameBoost = 0;
        HANDOFF.close();
        baseFov = 0;
        ticks = 0;
        level = world;
        localPlayer = player;
    }

    private static float partialTick() {
        return MinecraftClient.getInstance().getRenderTickCounter().getTickProgress(false);
    }

    private static PearlSight sight() {
        return PearlSight.current(localPlayer, unboostedFov());
    }

    private static float unboostedFov() {
        return baseFov > 0 ? baseFov : MinecraftClient.getInstance().options.getFov().getValue();
    }

    public static void beginWorldFrame(boolean normalView) {
        worldFrame = normalView && viewingPlayer(localPlayer);
        frameBoost = 0;
        if (!worldFrame) HANDOFF.forget();
    }

    public static void pearlDrawn(int id, double x, double y, double z) {
        if (!worldFrame || !TRACKER.tracks(id)) return;
        Vec3d pos = new Vec3d(x, y, z);
        if (PearlSight.rendered(localPlayer, unboostedFov()).sees(localPlayer, pos)) TRACKER.drawn(id, pos, ticks);
    }

    public static void finishWorldFrame(float partial) {
        if (worldFrame) {
            var client = MinecraftClient.getInstance();
            var fb = client.getFramebuffer();
            if (HANDOFF.releasing()) HANDOFF.composite(fb, ticks + (double) partial);
            else if (arrival != null && (cameraShifted || frameBoost > 0)) {
                HANDOFF.remember(fb, client.gameRenderer.getCamera().getCameraPos());
            }
        }
        TRACKER.finishWorldFrame();
        worldFrame = false;
    }

    public static void closeRenderer() {
        HANDOFF.close();
    }

    private static int rangeBlocks() {
        return MinecraftClient.getInstance().options.getViewDistance().getValue() * 16;
    }

    public static double pearlDrawDistance(EnderPearlEntity pearl, double vanilla) {
        return pearl.getEntityWorld() == level && TRACKER.tracks(pearl.getId())
                ? Math.max(vanilla, rangeBlocks()) : vanilla;
    }

    private static void updateApproach(double now) {
        ImpactForecast best = null;
        int bestId = -1;
        boolean bestVisible = false;
        if (!TRACKER.flights().isEmpty() && viewingPlayer(localPlayer)) {
            for (var flight : TRACKER.flights()) {
                if (TRACKER.expectsPointBlank(flight.getKey(), ticks)) continue; // only the confirmed, weak landing accent
                if (!(level.getEntityById(flight.getKey()) instanceof EnderPearlEntity pearl) || pearl.isRemoved()) continue;
                ImpactForecast hit = ImpactForecast.next(pearl);
                if (hit == null || !WarpSettings.inRange(rangeBlocks(), flight.getValue(), localPlayer.getEntityPos(), hit.destination())) continue;
                PearlSight view = sight();
                boolean visible = TRACKER.wasDrawn(pearl.getId(), ticks)
                        && view.sees(localPlayer, pearl.getBoundingBox().getCenter()) && view.sees(localPlayer, hit.contact());
                if (best == null || (visible && !bestVisible) || (visible == bestVisible && hit.ticksAway() < best.ticksAway())) {
                    best = hit;
                    bestId = pearl.getId();
                    bestVisible = visible;
                }
            }
        }
        if (best == null) {
            approach = null;
        } else if (approach == null || approach.id() != bestId) {
            approach = new ApproachCue(bestId, best.contact(), now, best.ticksAway());
        } else {
            // Refresh the contact (e.g. a moving entity), never the two-tick deadline.
            approach = new ApproachCue(bestId, best.contact(), approach.start(), approach.eta());
        }
    }

    private static double approachPulse(float partial, PearlSight view) {
        if (approach == null || !TRACKER.wasDrawn(approach.id(), ticks)) return 0;
        double pulse = approach.pulse(ticks + (double) partial);
        if (pulse == 0 || !(level.getEntityById(approach.id()) instanceof EnderPearlEntity pearl) || pearl.isRemoved()) return 0;
        Vec3d rendered = pearl.getLerpedPos(partial).add(0, pearl.getHeight() / 2, 0);
        return view.sees(localPlayer, rendered) && view.sees(localPlayer, approach.contact()) ? pulse : 0;
    }

    /** Snapshot the casting-side viewpoint before vanilla moves the player (including relative packets). */
    public static void beforeTeleport(Entity entity) {
        departure = null;
        if (!inSession(entity.getEntityWorld()) || !TRACKER.watching() || !viewingPlayer(entity)) return;
        PearlSight view = sight();
        departure = new Departure(view, TRACKER.witnessedAtDeparture(ticks), approach, approachPulse(partialTick(), view), ticks);
    }

    public static void teleported(Entity entity, Vec3d from) {
        if (!inSession(entity.getEntityWorld()) || entity != localPlayer) return;
        Vec3d to = entity.getEntityPos();
        if (!from.equals(to)) {
            arrival = null;
            landedAt = null;
            approach = null;
            HANDOFF.forget();
        }
        TRACKER.teleported(from, to, ticks, ticks + (double) partialTick());
        tryStart();
    }

    public static void landingSound(Vec3d pos) {
        if (!inSession(MinecraftClient.getInstance().world)) return;
        TRACKER.landingSound(pos, ticks);
        tryStart();
    }

    private static void tryStart() {
        LandingTracker.Landing landing = TRACKER.takeLanding(ticks, rangeBlocks());
        if (landing == null) return;
        landedAt = landing.to();
        if (departure == null || !viewingPlayer(localPlayer)) return;
        Departure atJump = departure;
        departure = null;
        Vec3d drawn = atJump.seen.get(landing.id());
        if (!atJump.view.sees(localPlayer, landing.pearlPos()) || !atJump.view.clearTo(localPlayer, landing.to())) return;
        if (!landing.pointBlank() && (drawn == null || !atJump.view.sees(localPlayer, drawn))) return;
        double entry = atJump.cue != null && atJump.cue.id() == landing.id() ? atJump.pulse : 0;
        HANDOFF.forget();
        arrival = new Arrival(WarpMotion.atLanding(landing, settings, entry), atJump.view, landing.pearlPos());
    }

    private static WarpMotion visibleArrival(float partial) {
        if (arrival != null) {
            // The pearl is gone. Retain its last sightline and use the live look direction:
            // arriving behind cover must never turn an unseen pearl into a visible one.
            if (sight().from(arrival.departure).sees(localPlayer, arrival.target)) return arrival.motion;
            interruptGlide(partial);
        }
        return null;
    }

    private static void interruptGlide(float partial) {
        HANDOFF.interrupt(ticks + (double) partial);
        arrival = null; // Losing sight is latched, even if the wall disappears before the fade finishes.
    }

    private static boolean viewingPlayer(Entity focused) {
        MinecraftClient client = MinecraftClient.getInstance();
        return focused != null && focused == localPlayer && focused == client.player && client.world == level
                && client.getCameraEntity() == focused && focused.isAlive() && !focused.isSpectator();
    }

    public static float worldFov(Entity focused, float partialTick, float vanilla) {
        if (focused != null && focused == localPlayer) baseFov = vanilla;
        if ((arrival == null && approach == null) || !viewingPlayer(focused)) return vanilla;
        WarpMotion motion = visibleArrival(partialTick);
        double pulse = motion == null ? approachPulse(partialTick, sight()) : motion.lensPulse(ticks + (double) partialTick);
        double strength = MinecraftClient.getInstance().options.getFovEffectScale().getValue();
        double boost = pulse * settings.fovBoostDegrees() * strength;
        // Don't push perspective towards its singularity, or undo another mod's existing FOV.
        float applied = (float) Math.min(boost, Math.max(0, 170 - vanilla));
        if (worldFrame) frameBoost = applied;
        return vanilla + applied;
    }

    public static Vec3d cameraPosition(World world, Entity focused, float partialTick, Vec3d vanilla) {
        cameraShifted = false;
        if (arrival == null || world != level || !viewingPlayer(focused)) return vanilla;
        WarpMotion motion = visibleArrival(partialTick);
        if (motion == null) return vanilla;
        double scale = MinecraftClient.getInstance().options.getDistortionEffectScale().getValue() * settings.cameraTravel();
        double weight = motion.remaining(ticks + (double) partialTick) * scale;
        if (weight <= 0) return vanilla;
        Vec3d offset = motion.departureOffset().multiply(weight);
        double length = offset.length();
        if (length < 0.001) return vanilla;

        // Clip on the destination side of obstructions, including multi-block walls.
        Vec3d desired = vanilla.add(offset);
        double allowed = length;
        for (int i = 0; i < 8; i++) {
            Vec3d start = vanilla.add((i & 1) == 0 ? -0.1 : 0.1, (i & 2) == 0 ? -0.1 : 0.1, (i & 4) == 0 ? -0.1 : 0.1);
            Vec3d end = start.add(offset);
            BlockHitResult hit = world.raycast(new RaycastContext(start, end,
                    RaycastContext.ShapeType.VISUAL, RaycastContext.FluidHandling.NONE, focused));
            if (hit.getType() != HitResult.Type.MISS) {
                if (hit.isInsideBlock() && onlyGrazesLandingFace(world, focused, vanilla, start, end, hit)) continue;
                allowed = Math.min(allowed, start.distanceTo(hit.getPos()) - 0.05);
            }
        }
        Vec3d candidate = allowed <= 0 ? vanilla : allowed == length ? desired : vanilla.add(offset.multiply(allowed / length));
        Vec3d previous = HANDOFF.savedCamera();
        // A newly placed block can also intersect the camera route but miss the
        // eye-to-pearl ray (the camera and the projectile have different heights).
        if (previous != null && !previous.equals(candidate) && world.raycast(new RaycastContext(previous, candidate,
                RaycastContext.ShapeType.VISUAL, RaycastContext.FluidHandling.NONE, focused)).getType() != HitResult.Type.MISS) {
            interruptGlide(partialTick);
            return vanilla;
        }
        cameraShifted = candidate != vanilla;
        return candidate;
    }

    // The real eye can be outside stone while a ±0.1 corner starts just inside it.
    // Only ignore that corner hit if the whole reverse path is clear until the same face.
    private static boolean onlyGrazesLandingFace(World world, Entity focused, Vec3d center, Vec3d corner, Vec3d far, BlockHitResult hit) {
        BlockPos eyeBlock = BlockPos.ofFloored(center);
        if (eyeBlock.equals(hit.getBlockPos())) {
            var shape = world.getBlockState(eyeBlock).getCameraCollisionShape(world, eyeBlock, net.minecraft.block.ShapeContext.of(focused));
            if (shape.getBoundingBoxes().stream().anyMatch(box -> box.offset(eyeBlock).contains(center))) return false;
        }
        BlockHitResult reverse = world.raycast(new RaycastContext(far, corner,
                RaycastContext.ShapeType.VISUAL, RaycastContext.FluidHandling.NONE, focused));
        return reverse.getType() == HitResult.Type.BLOCK && !reverse.isInsideBlock() && reverse.getBlockPos().equals(hit.getBlockPos())
                && reverse.getPos().squaredDistanceTo(corner) <= 0.15 * 0.15;
    }

    /** At a pearl landing, a corner of the player's head can graze stone long after the glide ends. */
    public static BlockState landingWallOverlay(Entity player, BlockState vanilla) {
        if ((landedAt == null && !cameraShifted) || !viewingPlayer(player)) return vanilla;
        Vec3d eye = MinecraftClient.getInstance().gameRenderer.getCamera().getCameraPos();
        BlockPos pos = BlockPos.ofFloored(eye);
        BlockState state = level.getBlockState(pos);
        return state.getRenderType() != BlockRenderType.INVISIBLE && state.shouldBlockVision(level, pos) ? state : null;
    }
}
