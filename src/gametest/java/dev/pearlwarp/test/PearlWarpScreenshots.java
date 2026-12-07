package dev.pearlwarp.test;

import java.time.Duration;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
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
 * Throws a real ender pearl from a sky platform onto an end stone island and saves a frame every
 * tick, so the mod icon and gallery can use genuine in-game shots of the landing effect.
 * Run with the "Screenshots" workflow; it saves images and does not assert anything.
 */
public final class PearlWarpScreenshots implements FabricClientGameTest {
    private static final int FLIGHT_TICKS = 45;
    private static volatile boolean creatingWorld;

    static {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            if (creatingWorld && !server.isDedicated()) prepareSpawn(server);
        });
    }

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = createWorld(context)) {
            var server = world.getServer();
            BlockPos spawn = server.computeOnServer(s -> s.getSpawnPoint().getPos());
            int x = spawn.getX();
            int z = spawn.getZ();
            server.runCommand("gamemode creative @a");
            server.runCommand("time set noon");
            server.runCommand("weather clear");
            server.runCommand(fill(x - 2, 119, z - 2, x + 2, 119, z + 2, "polished_blackstone"));
            server.runCommand(fill(x - 14, 112, z + 10, x + 14, 112, z + 40, "end_stone"));
            server.runCommand(fill(x - 3, 113, z + 25, x + 3, 113, z + 33, "purpur_block"));
            server.runCommand("tp @p " + x + ".5 120 " + z + ".5 0 8");
            server.runCommand("item replace entity @p hotbar.0 with minecraft:ender_pearl 16");
            world.getClientWorld().waitForChunksRender();
            context.runOnClient(client -> client.options.hudHidden = true);
            context.waitTicks(20);
            capture(context, "before");

            context.getInput().pressKey(options -> options.useKey);
            for (int tick = 0; tick < FLIGHT_TICKS; tick++) {
                context.waitTick();
                capture(context, String.format("t%02d", tick));
            }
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

    private static void capture(ClientGameTestContext context, String name) {
        context.takeScreenshot(TestScreenshotOptions.of("pearl-" + name + "-square").withSize(1024, 1024).disableCounterPrefix());
        context.takeScreenshot(TestScreenshotOptions.of("pearl-" + name + "-wide").withSize(1280, 720).disableCounterPrefix());
    }
}
