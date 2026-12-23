package dev.twf.finalboss.weapon.staff;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A single world-space definition for both collision sweeps and the rendered head/trail. */
record EclipseBloom(Vec3 center, double phase) {
    static final int LANES = 6, COUNT = LANES * 2;
    static final int FLIGHT = 10, DELAY = 2, END = FLIGHT + DELAY;
    static final double REACH = 3.6, HALF_SIZE = 0.16;
    static final int DAMAGE = 4, MAX_TARGETS = 4;

    static EclipseBloom from(StaffBeam.Sight sight) {
        if (!sight.aligned()) return null;
        Vec3 dir = sight.focus().subtract(sight.sun().from());
        return new EclipseBloom(sight.focus(), Math.atan2(dir.z, dir.x));
    }

    static boolean silver(int index) {
        return index >= LANES;
    }

    static int delay(int index) {
        return silver(index) ? DELAY : 0;
    }

    // Start as paired spokes, then curl across the adjacent spokes in opposite directions.
    private Vec3 point(int index, int tick) {
        double t = (double) tick / FLIGHT;
        double curl = 0.09 + 0.91 * t * t * (1.55 - 0.55 * t);
        double a = phase + (index % LANES) * (2 * Math.PI / LANES) + (silver(index) ? -curl : curl);
        double y = (silver(index) ? 0.62 : 0.43) * Math.sin(2.22 * t);
        return center.add(REACH * t * Math.cos(a), y, REACH * t * Math.sin(a));
    }

    // Interpolate the exact tick chords rather than drawing a different continuous curve.
    Vec3 sample(int index, double age) {
        double t = Math.max(0, Math.min(FLIGHT, age - delay(index)));
        int tick = (int) t;
        Vec3 start = point(index, tick);
        return t == tick ? start : start.lerp(point(index, tick + 1), t - tick);
    }

    /** Sweep the square crystal core, including the case where a mob walks into it. */
    static Vec3 contact(Vec3 from, Vec3 to, AABB body) {
        AABB expanded = body.inflate(HALF_SIZE);
        return expanded.contains(from) ? from : expanded.clip(from, to).orElse(null);
    }

    static final class Ledger {
        private final Set<UUID> seen;
        private int count;

        Ledger(Set<UUID> direct) {
            seen = new HashSet<>(direct);
        }

        boolean full() {
            return count >= MAX_TARGETS;
        }

        boolean eligible(UUID id) {
            return !full() && !seen.contains(id);
        }

        boolean claim(UUID id) {
            if (full() || !seen.add(id)) return false;
            count++;
            return true;
        }
    }
}
