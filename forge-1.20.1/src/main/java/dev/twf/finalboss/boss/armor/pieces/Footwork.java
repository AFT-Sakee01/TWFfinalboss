package dev.twf.finalboss.boss.armor.pieces;

import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.world.phys.Vec3;

/** Uses server positions for geometry and corroborates them against vanilla movement counters. */
final class Footwork {
    private static final double EPS = 1e-6;
    private static final double MAX_STEP = 1.25;
    private static final int TURN_TICKS = 8;

    record Heading(long tick, Vec3 corner, Vec3 direction) {}

    static Vec3 horizontal(Vec3 delta) {
        return new Vec3(delta.x, 0, delta.z).normalize();
    }

    static final class Sprint {
        private final Deque<Heading> headings = new ArrayDeque<>();
        private double distance;
        private Vec3 last;
        private long tick, travelledCm;

        void reset() {
            headings.clear();
            distance = 0;
            last = null;
        }

        Heading step(Vec3 pos, long now, long walkedCm) {
            Vec3 from = last;
            long movedCm = walkedCm - travelledCm;
            travelledCm = walkedCm;
            long gap = now - tick;
            tick = now;
            if (from == null || gap != 1 || Math.abs(pos.y - from.y) > .625
                    || pos.subtract(from).horizontalDistanceSqr() > MAX_STEP * MAX_STEP) {
                reset();
                last = pos;
                return null;
            }

            Vec3 delta = pos.subtract(from);
            double length = delta.horizontalDistance();
            // Direct arena corrections may move only half a block and post no teleport event.
            // Require matching vanilla locomotion, allowing centimetre rounding across packets.
            if (length < .01 || movedCm <= 0 || length * 100 > movedCm + 2) {
                reset();
                last = pos;
                return null;
            }
            last = pos;
            Vec3 direction = horizontal(delta);
            while (!headings.isEmpty() && now - headings.getLast().tick() > TURN_TICKS)
                headings.removeLast();
            // Compare only to headings reached *after* five blocks. Walk backwards from the
            // turn so that a straight run leaves its image at the corner, not eight ticks behind.
            for (Heading previous : headings) {
                if (previous.direction().dot(direction) <= .5 + EPS) {
                    reset();
                    return previous;
                }
            }
            distance += length;
            if (distance + EPS >= 5) headings.addFirst(new Heading(now, pos, direction));
            return null;
        }
    }

    static final class Drop {
        private Vec3 last;
        private long tick;
        private double top;
        private int descending;
        private Vec3 direction = Vec3.ZERO;

        void reset() {
            last = null;
            descending = 0;
            direction = Vec3.ZERO;
        }

        private boolean continuous(Vec3 pos, long now) {
            if (last == null || now < tick || now > tick + 1) return false;
            Vec3 step = pos.subtract(last);
            return step.horizontalDistanceSqr() <= MAX_STEP * MAX_STEP
                    && step.y <= .625 && step.y >= -4.1;
        }

        void sample(Vec3 pos, long now, boolean grounded) {
            if (grounded) {
                reset();
                top = pos.y;
            } else {
                if (!continuous(pos, now)) {
                    reset();
                    return;
                }
                if (pos.y > top) top = pos.y;
                if (pos.y < last.y - EPS) descending++;
                if (pos.y > last.y + EPS) descending = 0;
                direction = horizontal(pos.subtract(last));
            }
            last = pos;
            tick = now;
        }

        Vec3 land(Vec3 pos, long now, float distance) {
            if (!continuous(pos, now) || descending < 2 || pos.y > last.y + EPS
                    || top - pos.y + EPS < 3 || !(distance > 0)) return null;
            // Vanilla excludes the final contact step from fallDistance. Require the rest of
            // the observed drop to be backed by the engine's own uninterrupted free fall.
            if (distance + .03 < top - last.y || distance > top - pos.y + .1) return null;
            Vec3 step = horizontal(pos.subtract(last));
            return step.lengthSqr() > 0 ? step : direction;
        }
    }
}
