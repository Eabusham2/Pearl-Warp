package dev.pearlwarp;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Properties;
import net.minecraft.util.math.Vec3d;
import org.slf4j.LoggerFactory;

record WarpSettings(boolean enabled, double durationMs, double fovBoostDegrees, double cameraTravel) {
    static final WarpSettings DEFAULTS = new WarpSettings(true, 110, 16, 1);

    static boolean inRange(double maxDistanceBlocks, Vec3d launch, Vec3d departure, Vec3d destination) {
        double limit = maxDistanceBlocks * maxDistanceBlocks;
        return limit > 0 && launch.squaredDistanceTo(destination) <= limit && departure.squaredDistanceTo(destination) <= limit;
    }

    static WarpSettings load(Path file) {
        try {
            Files.createDirectories(file.getParent());
            try {
                Files.writeString(file, """
                        # Pearl Warp | changes take effect next time Minecraft starts
                        # Range follows the in-game Render Distance slider (chunks x 16).
                        enabled=true
                        # Camera glide after impact in milliseconds at normal game speed (50..600).
                        durationMs=110
                        # Extra degrees at the peak (0..35); also scaled by FOV Effects.
                        fovBoostDegrees=16
                        # Fraction of the teleport to visually glide across (0..1).
                        # Also scaled by Distortion Effects. Set to 0 for FOV only.
                        cameraTravel=1.0
                        """, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                return DEFAULTS;
            } catch (FileAlreadyExistsException existing) {
                Properties p = new Properties();
                try (var reader = Files.newBufferedReader(file)) {
                    p.load(reader);
                }
                boolean enabled = !"false".equalsIgnoreCase(p.getProperty("enabled", Boolean.toString(DEFAULTS.enabled)).strip());
                return new WarpSettings(enabled,
                        value(p, "durationMs", DEFAULTS.durationMs, 50, 600),
                        value(p, "fovBoostDegrees", DEFAULTS.fovBoostDegrees, 0, 35),
                        value(p, "cameraTravel", DEFAULTS.cameraTravel, 0, 1));
            }
        } catch (IOException | IllegalArgumentException e) {
            LoggerFactory.getLogger("pearlwarp").warn("Cannot read {}; using Pearl Warp defaults", file, e);
            return DEFAULTS;
        }
    }

    private static double value(Properties p, String key, double fallback, double min, double max) {
        String raw = p.getProperty(key);
        if (raw != null) {
            try {
                double n = Double.parseDouble(raw.strip());
                if (Double.isFinite(n)) return Math.clamp(n, min, max);
            } catch (NumberFormatException ignored) {
                // One invalid setting must not discard valid changes to the others.
            }
        }
        return fallback;
    }
}
