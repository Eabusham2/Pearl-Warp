package dev.pearlwarp;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.util.math.Vec3d;

/** Joins vanilla client observations; no scan for nearby entities and no server mod or custom packets. */
final class LandingTracker {
    private static final int LANDING_WINDOW = 3; // ticks; packets can straddle a client tick
    private static final int SPAWN_WINDOW = 60;
    private static final int QUEUE_LIMIT = 12;
    private record Cast(Vec3d feet, Vec3d eye, long tick) {}
    private record Draw(Vec3d pos, long tick, long frame) {}
    private record InitialHit(ImpactForecast forecast, long tick) {}
    private record End(int id, Vec3d origin, Vec3d predicted, Vec3d synced, Vec3d contact, Draw draw,
                       InitialHit immediate, long tick) {}
    private record Sound(Vec3d pos, long tick) {}
    private record Jump(Vec3d from, Vec3d to, long tick, double renderTime) {}
    record Landing(int id, Vec3d from, Vec3d to, Vec3d pearlPos, double renderTime, boolean pointBlank) {}

    private final Deque<Cast> casts = new ArrayDeque<>();
    private final Map<Integer, Vec3d> inFlight = new HashMap<>();
    private final Map<Integer, InitialHit> immediateHits = new HashMap<>();
    private final Map<Integer, Draw> drawn = new HashMap<>();
    private long frame;
    private final Deque<End> ends = new ArrayDeque<>();
    private final Deque<Sound> sounds = new ArrayDeque<>();
    private Jump jump;

    void cast(Vec3d feet, Vec3d eye, long tick) {
        add(casts, new Cast(feet, eye, tick));
    }

    void spawned(int id, boolean owned, Vec3d spawn, long tick) {
        inFlight.remove(id);
        drawn.remove(id);
        immediateHits.remove(id);
        ends.removeIf(end -> end.id == id);
        if (!owned) return;
        // Require a local item use as well as ownership. A reloaded stasis pearl is not a new throw.
        for (var it = casts.iterator(); it.hasNext();) {
            Cast cast = it.next();
            if (tick - cast.tick <= SPAWN_WINDOW && cast.eye.squaredDistanceTo(spawn) <= 16) {
                inFlight.put(id, cast.feet);
                it.remove();
                return;
            }
        }
    }

    void removed(int id, Vec3d predicted, Vec3d synced, Vec3d contact, long tick) {
        Vec3d origin = inFlight.remove(id);
        Draw last = drawn.remove(id);
        InitialHit immediate = immediateHits.remove(id);
        if (origin != null) add(ends, new End(id, origin, predicted, synced, contact,
                current(last, tick) ? last : null, immediate, tick));
    }

    void forecastAtLaunch(int id, Vec3d release, ImpactForecast hit, long tick) {
        if (hit != null && tracks(id) && hit.pointBlankAtLaunch(release)) immediateHits.put(id, new InitialHit(hit, tick));
    }

    private static boolean immediateAt(InitialHit hit, long tick) {
        return hit != null && tick - hit.tick <= ImpactForecast.HORIZON + LANDING_WINDOW;
    }

    boolean expectsPointBlank(int id, long tick) {
        return immediateAt(immediateHits.get(id), tick);
    }

    // Projection is calculated before entities are drawn. Only publish evidence from
    // the completed world frame, never from a prediction or a render-distance query.
    void drawn(int id, Vec3d pos, long tick) {
        if (tracks(id)) drawn.put(id, new Draw(pos, tick, frame + 1));
    }

    void finishWorldFrame() {
        frame++;
    }

    private boolean current(Draw draw, long tick) {
        return draw != null && draw.frame == frame && tick - draw.tick <= ImpactForecast.HORIZON;
    }

    boolean wasDrawn(int id, long tick) {
        return current(drawn.get(id), tick);
    }

    Map<Integer, Vec3d> witnessedAtDeparture(long tick) {
        Map<Integer, Vec3d> positions = new HashMap<>();
        // The removal packet can precede the teleport. Freeze the last frame in
        // which the entity was alive, but never extend its two-tick lifetime.
        for (End end : ends) {
            if (end.draw != null && tick - end.draw.tick <= ImpactForecast.HORIZON) {
                positions.put(end.id, end.draw.pos);
            }
        }
        drawn.forEach((id, draw) -> {
            if (current(draw, tick)) positions.put(id, draw.pos);
        });
        return Map.copyOf(positions);
    }

    Set<Map.Entry<Integer, Vec3d>> flights() {
        return inFlight.entrySet();
    }

    boolean tracks(int id) {
        return inFlight.containsKey(id);
    }

    boolean watching() {
        return !inFlight.isEmpty() || !ends.isEmpty();
    }

    void teleported(Vec3d from, Vec3d to, long tick, double renderTime) {
        jump = new Jump(from, to, tick, renderTime);
    }

    void landingSound(Vec3d pos, long tick) {
        add(sounds, new Sound(pos, tick));
    }

    Landing takeLanding(long tick, double rangeBlocks) {
        expire(tick);
        if (jump == null || ends.isEmpty() || sounds.isEmpty()) return null;

        Sound cue = null;
        for (Sound sound : sounds) {
            if (sameSoundPosition(jump.to, sound.pos)) {
                cue = sound;
                break;
            }
        }
        if (cue == null) return null;

        // The client's projectile may be a few physics steps ahead of or behind the server.
        End best = null;
        double closest = 4.5 * 4.5;
        for (End end : ends) {
            double error = Math.min(end.predicted.squaredDistanceTo(jump.to), end.synced.squaredDistanceTo(jump.to));
            if (error <= closest) {
                closest = error;
                best = end;
            }
        }
        if (best == null) return null;

        Jump landed = jump;
        jump = null;
        sounds.remove(cue);
        ends.remove(best);
        if (!WarpSettings.inRange(rangeBlocks, best.origin, landed.from, landed.to)) return null;
        // A high lob can return to the thrower. A short teleport isn't enough:
        // require an immediate launch forecast matching the server's final segment.
        if (immediateAt(best.immediate, landed.tick)) {
            ImpactForecast hit = best.immediate.forecast;
            if (hit.destination().squaredDistanceTo(landed.to) <= 0.25 && landed.from.squaredDistanceTo(hit.contact()) <= 3.5 * 3.5) {
                return new Landing(best.id, landed.from, landed.to, hit.contact(), landed.renderTime, true);
            }
        }
        Vec3d pearlPos = best.predicted.squaredDistanceTo(landed.to) <= 4.5 * 4.5 ? best.predicted : best.synced;
        if (best.contact != null && best.contact.squaredDistanceTo(landed.to) <= 4.5 * 4.5) pearlPos = best.contact;
        return new Landing(best.id, landed.from, landed.to, pearlPos, landed.renderTime, false);
    }

    private static boolean sameSoundPosition(Vec3d destination, Vec3d sound) {
        // PlaySoundS2CPacket packs coordinates in eighths, then decodes using float division.
        // Reproduce that rounding, including negative coordinates and locations near the world border.
        return packedSoundCoord(destination.x) == sound.x && packedSoundCoord(destination.y) == sound.y
                && packedSoundCoord(destination.z) == sound.z;
    }

    private static double packedSoundCoord(double coord) {
        return (int) (coord * 8) / 8.0F;
    }

    private static <T> void add(Deque<T> queue, T item) {
        if (queue.size() == QUEUE_LIMIT) queue.removeFirst();
        queue.addLast(item);
    }

    static boolean canMatch(long event, long now) {
        return now - event <= LANDING_WINDOW;
    }

    void expire(long tick) {
        while (!casts.isEmpty() && tick - casts.getFirst().tick > SPAWN_WINDOW) casts.removeFirst();
        while (!ends.isEmpty() && tick - ends.getFirst().tick > LANDING_WINDOW) ends.removeFirst();
        while (!sounds.isEmpty() && tick - sounds.getFirst().tick > LANDING_WINDOW) sounds.removeFirst();
        if (jump != null && !canMatch(jump.tick, tick)) jump = null;
    }

    void clear() {
        casts.clear();
        inFlight.clear();
        immediateHits.clear();
        drawn.clear();
        frame = 0;
        ends.clear();
        sounds.clear();
        jump = null;
    }
}
