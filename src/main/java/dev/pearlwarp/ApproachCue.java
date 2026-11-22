package dev.pearlwarp;

import net.minecraft.util.math.Vec3d;

/** A short, non-renewing lens lead-in. A stalled prediction cannot hold the FOV open. */
record ApproachCue(int id, Vec3d contact, double start, double eta) {
    double pulse(double now) {
        double age = now - start;
        if (age <= 0 || age >= ImpactForecast.HORIZON) return 0;
        double rise = Math.clamp(age / Math.max(0.4, eta), 0, 1);
        double timeout = Math.min(1, (ImpactForecast.HORIZON - age) / 0.35);
        return 0.65 * rise * rise * (3 - 2 * rise) * timeout;
    }
}
