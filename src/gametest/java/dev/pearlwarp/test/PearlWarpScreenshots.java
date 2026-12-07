package dev.pearlwarp.test;

import java.time.Duration;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.OptionalChunk;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.rule.GameRules;

/**
 * Throws real ender pearls across an end stone island at several angles and saves a frame every
 * tick, so the mod icon and gallery can use genuine in-game shots of the landing effect.
 * Run with the "Screenshots" workflow; it saves images and does not assert anything.
 */
public final class PearlWarpScreenshots implements FabricClientGameTest {
    private static volatile boolean creatingWorld;

    static {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            if (creatingWorld && !server.isDedicated()) prepareSpawn(server);
        });
    }

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = createWorld(context)) {
            TestServerContext server = world.getServer();
            BlockPos spawn = server.computeOnServer(s -> s.getSpawnPoint().getPos());
            int x = spawn.getX();
            int z = spawn.getZ();
            server.runCommand("gamemode creative @a");
            server.runCommand("weather clear");
            server.runCommand(fill(x - 16, 100, z - 16, x + 16, 112, z + 16, "end_stone"));
            server.runCommand(fill(x - 16, 113, z - 16, x + 16, 130, z + 16, "air"));
            server.runCommand("item replace entity @p hotbar.0 with minecraft:ender_pearl 16");
            world.getClientWorld().waitForChunksRender();
            context.runOnClient(client -> {
                client.options.hudHidden = true;
                client.options.getFov().setValue(50);
                client.options.getBobView().setValue(false);
            });

            // Daylight, throwing south: a sweep of angles, each at two points inside the tick.
            server.runCommand("time set 6000");
            for (int pitch : new int[] {12, 18, 25, 35}) {
                throwPearl(context, server, "noon", x + 0.5, z - 10.5, 0, pitch, 1f, false);
                throwPearl(context, server, "noon", x + 0.5, z - 10.5, 0, pitch, 0.5f, false);
            }
            throwPearl(context, server, "noon", x + 0.5, z - 10.5, 0, 18, 1f, true);

            // Sunset, throwing west into the low sun.
            server.runCommand("time set 12300");
            for (int pitch : new int[] {15, 25}) {
                throwPearl(context, server, "sunset", x + 10.5, z + 0.5, 90, pitch, 1f, false);
            }
        }
    }

    /** Resets the player, throws one pearl and saves a frame for every tick of the flight and glide. */
    private static void throwPearl(ClientGameTestContext context, TestServerContext server, String scene,
                                   double x, double z, float yaw, int pitch, float tickDelta, boolean wide) {
        server.runCommand(String.format(Locale.ROOT, "tp @p %.1f 113 %.1f %.1f %d", x, z, yaw, pitch));
        context.waitTicks(30); // ender pearl cooldown, and lets the previous glide finish
        String base = scene + "-p" + pitch + "-d" + Math.round(tickDelta * 10) + (wide ? "-wide" : "");
        shot(context, base + "-before", tickDelta, wide);
        context.getInput().pressKey(options -> options.useKey);
        for (int frame = 0; frame < 10; frame++) {
            shot(context, String.format(Locale.ROOT, "%s-f%02d", base, frame), tickDelta, wide);
        }
    }

    private static TestSingleplayerContext createWorld(ClientGameTestContext context) {
        // Spawn exactly on the world spawn, whose chunks prepareSpawn has already loaded.
        creatingWorld = true;
        try {
            return context.worldBuilder()
                    .adjustSettings(settings -> settings.getGameRules().setValue(GameRules.RESPAWN_RADIUS, 0, null))
                    .create();
        } finally {
            creatingWorld = false;
        }
    }

    /**
     * On slow CI runners the spawn chunks never finish inside the gametest's world-load timeout,
     * because test ticks share the server's task budget. Load them up front with the same ticket
     * and radius vanilla uses for a joining player.
     */
    private static void prepareSpawn(MinecraftServer server) {
        var level = server.getOverworld();
        var spawn = new ChunkPos(server.getSpawnPoint().getPos());
        var loaded = level.getChunkManager().addChunkLoadingTicket(ChunkTicketType.PLAYER_SPAWN, spawn, 3);
        long deadline = System.nanoTime() + Duration.ofSeconds(120).toNanos();
        server.runTasks(() -> loaded.isDone() || System.nanoTime() >= deadline);
        if (!loaded.isDone()) throw new AssertionError("Timed out loading the spawn chunks around " + spawn);
        if (!(loaded.join() instanceof OptionalChunk<?> result) || !result.isPresent()) {
            throw new AssertionError("Minecraft failed to load the spawn chunks around " + spawn);
        }
    }

    private static String fill(int x1, int y1, int z1, int x2, int y2, int z2, String block) {
        return "fill " + x1 + " " + y1 + " " + z1 + " " + x2 + " " + y2 + " " + z2 + " minecraft:" + block;
    }

    /** Each screenshot advances the game by one tick. */
    private static void shot(ClientGameTestContext context, String name, float tickDelta, boolean wide) {
        context.takeScreenshot(TestScreenshotOptions.of("pearl-" + name)
                .withSize(wide ? 1280 : 1024, wide ? 720 : 1024)
                .withTickDelta(tickDelta)
                .disableCounterPrefix());
    }
}
