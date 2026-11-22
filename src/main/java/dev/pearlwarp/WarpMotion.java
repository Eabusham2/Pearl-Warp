package dev.pearlwarp;

import net.minecraft.util.math.Vec3d;

/** Render-time curves, evaluated against the game clock so pausing also pauses the glide. */
record WarpMotion(Vec3d departureOffset, double startTicks, double durationTicks, double entryPulse, double lensStrength) {
    static WarpMotion atLanding(LandingTracker.Landing landing, WarpSettings settings, double entryPulse) {
        Vec3d offset = landing.from().subtract(landing.to());
        double ticks = settings.durationMs() / 50;
        if (landing.pointBlank()) {
            // A small accent even when the flight was too fast to draw. Cap the
            // nudge as well as scaling it; never pull the camera back a full block.
            double length = offset.length();
            if (length > 0) offset = offset.multiply(Math.min(0.10, 0.15 / length));
            return new WarpMotion(offset, landing.renderTime(), Math.min(1.6, ticks), 0, 0.125);
        }
        return new WarpMotion(offset, landing.renderTime(), ticks, entryPulse, 1);
    }

    double progress(double nowTicks) {
        return Math.clamp((nowTicks - startTicks) / durationTicks, 0, 1);
    }

    double remaining(double nowTicks) {
        return 1 - smoothstep(progress(nowTicks));
    }

    double lensPulse(double nowTicks) {
        double p = progress(nowTicks);
        double peak = 0.22;
        double pulse = p < peak ? entryPulse + (1 - entryPulse) * smoothstep(p / peak) : 1 - smoothstep((p - peak) / (1 - peak));
        return lensStrength * pulse;
    }

    private static double smoothstep(double t) {
        return t * t * (3 - 2 * t);
    }
}
