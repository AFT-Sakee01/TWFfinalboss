package dev.twf.finalboss.boss;

/** Tick windows are relative to completion of the portal countdown, never to world time. */
final class CoopRules {
    static int prep(int id) {
        return switch(id) {
            case 1,6 -> 40;
            case 9,11 -> 20;
            case 108,18 -> 10;
            default -> throw new IllegalArgumentException("Unknown co-op move "+id);
        };
    }

    static boolean in(int tick, int start, int end) {
        return tick >= start && tick < end;
    }

    static double progress(int tick, int start, int end) {
        return Math.min(1, Math.max(0, (tick - start) / (double)(end - start)));
    }

    // Collision against the distance swept during this tick avoids tunnelling on larger roofs.
    static boolean swept(double value, double before, double now) {
        return value >= Math.min(before, now) - .3 && value <= Math.max(before, now) + .3;
    }

    static boolean hooks(double ax, double az, double pillarX, double originZ) {
        // The line has to pass the post. Standing in front of it cannot latch the reins.
        if (az < .45) return false;
        double crossX = ax * -originZ / (az - originZ);
        return Math.abs(crossX - pillarX) <= 1.04;
    }

    static boolean coreOpen(int tick, boolean charged, int cracks) {
        return charged && in(tick, 0, 80) && (cracks == 0 || cracks == 1 && tick > 33);
    }

    static boolean canReflect(int elapsed) { return in(elapsed, 20, 36); }

    static boolean mayAttack(int tick, int opened, int length) {
        return opened >= 0 && in(tick, opened, opened + length);
    }

    static int shock(boolean center, boolean sealed, boolean hitByRain) {
        if (center) return 36;
        if (sealed) return 0;
        return hitByRain ? 4 : 28;
    }

    static final class Locks {
        private int mask;
        private boolean repaired;
        private boolean braced;
        private boolean crouched;
        private boolean sealed;

        int count() { return Integer.bitCount(mask); }
        boolean has(int slot) { return slot >= 1 && slot <= 3 && (mask & (1 << slot)) != 0; }
        boolean canRepair() { return !repaired && count() < 3; }
        boolean sealed() { return sealed; }

        boolean turn(int tick, int slot) {
            if (slot < 1 || slot > 3 || has(slot)) return false;
            int start = (slot - 1) * 40;
            if (!in(tick, start, start + 30)) return false;
            mask |= 1 << slot;
            return true;
        }

        boolean repair(int tick) {
            if (!canRepair() || !in(tick, 120, 150)) return false;
            repaired = true;
            for (int slot = 1; slot <= 3; slot++) {
                if (!has(slot)) { mask |= 1 << slot; break; }
            }
            return true;
        }

        // Each contribution is latched for this volley. Players can move again
        // immediately without losing the other player's input to server latency.
        void brace(int tick) {
            if (in(tick, 150, 170)) braced = true;
        }

        void crouch(int tick) {
            if (in(tick, 150, 170)) crouched = true;
        }

        boolean braced() { return braced; }
        boolean crouched() { return crouched; }
        boolean shield() { return braced && crouched; }

        boolean toll(int tick) {
            if (sealed || !braced || count() != 3 || !in(tick, 170, 200)) return false;
            return sealed = true;
        }
    }
}
