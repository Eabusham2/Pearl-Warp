package dev.pearlwarp.test;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;

/**
 * Throws a real ender pearl from a sky platform onto an end stone island and saves a frame every
 * tick, so the mod icon and gallery can use genuine in-game shots of the landing effect.
 * Run with the "Screenshots" workflow; it saves images and does not assert anything.
 */
public final class PearlWarpScreenshots implements FabricClientGameTest {
    private static final int FLIGHT_TICKS = 45;

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            var server = world.getServer();
            server.runCommand("gamemode creative @a");
            server.runCommand("time set noon");
            server.runCommand("weather clear");
            server.runCommand("fill -2 119 -2 2 119 2 minecraft:polished_blackstone");
            server.runCommand("fill -14 112 10 14 112 50 minecraft:end_stone");
            server.runCommand("fill -3 113 25 3 113 33 minecraft:purpur_block");
            server.runCommand("tp @p 0.5 120 0.5 0 8");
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

    private static void capture(ClientGameTestContext context, String name) {
        context.takeScreenshot(TestScreenshotOptions.of("pearl-" + name + "-square").withSize(1024, 1024).disableCounterPrefix());
        context.takeScreenshot(TestScreenshotOptions.of("pearl-" + name + "-wide").withSize(1280, 720).disableCounterPrefix());
    }
}
