package dev.twf.finalboss.weapon.crossbow;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** A three-bit edge mask (AB, BC, CA) plus the server's decision on the interior. */
record StormPattern(List<Vec3> pins, int flags) {
    static final int INTERIOR = 8;
    static final int MAX_FLIGHTS = 9;
    static final int BOLT_TICKS = 10;
    static final int MAX_TICKS = 14;
    private static final double SPEED = 1.05;

    StormPattern {
        pins = List.copyOf(pins);
        if (pins.size() > 3 || (flags & ~15) != 0 || (flags & INTERIOR) != 0 && flags != 15
                || pins.size() < 3 && flags > 1 || pins.size() < 2 && flags != 0) {
            throw new IllegalArgumentException("Invalid storm pin layout");
        }
    }

    boolean linked(int i) {
        return (flags & (1 << i)) != 0;
    }

    record Flight(Vec3 from, Vec3 to, int delay, int ticks, double lift, boolean gold) {
        int end() { return delay + ticks; }

        private Vec3 sample(int time) {
            double u = Math.max(0, Math.min(1, (time - delay) / (double) ticks));
            return from.lerp(to, u).add(0, 4 * lift * u * (1 - u), 0);
        }

        // Both sides interpolate the exact chords swept by the server, even on a very short lane.
        Vec3 at(double time) {
            int t = (int) Math.floor(time);
            Vec3 a = sample(t);
            return t == time ? a : a.lerp(sample(t + 1), time - t);
        }

        /** Recover a fractional stop time from the authoritative hit point, including vertical shots. */
        double timeAt(Vec3 point) {
            Vec3 d = to.subtract(from), p = point.subtract(from);
            double u = lift == 0 ? p.dot(d) / d.lengthSqr()
                    : (p.x * d.x + p.z * d.z) / d.horizontalDistanceSqr();
            return delay + ticks * Math.max(0, Math.min(1, u));
        }

        static Flight bolt(Vec3 from, Vec3 to) {
            return new Flight(from, to, 0, BOLT_TICKS, 0, false);
        }

        static Flight feather(Vec3 start, Vec3 end, boolean gold, boolean line) {
            Vec3 a = start.add(0, StormCage.RAIL, 0), b = end.add(0, StormCage.RAIL, 0);
            int duration = Math.max(3, Math.min(MAX_TICKS - 1, (int) Math.ceil(a.distanceTo(b) / SPEED)));
            return new Flight(a, b, line || gold ? 0 : 1, duration, line ? 0 : gold ? .22 : .39, gold);
        }
    }

    List<Flight> flights() {
        List<Flight> paths = new ArrayList<>(MAX_FLIGHTS);
        for (int i = 0; i < 3; i++) {
            if (!linked(i)) continue;
            Vec3 source = pins.get(i), a = pins.get((i + 1) % 3);
            if ((flags & INTERIOR) != 0) {
                // Three points on the opposite edge. The median from each pin crosses the centroid.
                Vec3 b = pins.get((i + 2) % 3);
                for (int wing = -1; wing <= 1; wing++) {
                    paths.add(Flight.feather(source, a.lerp(b, .5 + .32 * wing), wing == 0, false));
                }
            } else {
                // Broken cages only fire along surviving links.
                paths.add(Flight.feather(source, a, true, true));
                paths.add(Flight.feather(a, source, false, true));
            }
        }
        return paths;
    }
}
