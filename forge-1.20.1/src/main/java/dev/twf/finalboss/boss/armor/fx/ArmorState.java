package dev.twf.finalboss.boss.armor.fx;

import dev.twf.finalboss.boss.armor.guard.StarSpears;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** One observer's presentation of one server entity. All times are client ticks.
 * Persistent values come from signals, never from local collision or key input. */
final class ArmorState {
    record Pulse(long start, int life, Vec3 at, Vec3 dir) {
        double age(double now) { return now - start; }
        boolean live(double now) { return life > 0 && age(now) < life; }
        double fade(double now, double span) { return min(1, max(0, (life - age(now)) / span)); }
    }

    static final Pulse OFF = new Pulse(0, 0, Vec3.ZERO, Vec3.ZERO);
    Pulse warn = OFF, bell = OFF, echo = OFF, roots = OFF, pick = OFF;
    Pulse open = OFF, ward = OFF, fracture = OFF;
    boolean toll, shattered, openingSound;
    int eta, stars, guard, strength;
    Flight flight;

    /** True only for a new audible transition. Tracking snapshots are silent. */
    boolean receive(long now, String cue, Vec3 at, Vec3 dir, int a, int b) {
        switch (cue) {
            case "warn" -> {
                warn = new Pulse(now, b, at, dir);
                eta = a;
                return false; // Actual visibility and the alert sound belong to the HUD.
            }
            case "crack", "toll" -> {
                toll = cue.equals("toll");
                bell = new Pulse(now, a, at, dir);
                return a > 0;
            }
            case "echo" -> { echo = new Pulse(now, a, at, dir); return a > 0; }
            case "roots" -> { roots = new Pulse(now, a, at, dir); return a > 0; }
            case "stars" -> {
                stars = min(3, max(0, a));
                pick = b == 1 && stars > 0 ? new Pulse(now, 10, at, dir) : OFF;
                return pick != OFF;
            }
            case "ward" -> {
                boolean struck = ward.live(now) && a < strength;
                strength = min(600, max(0, a));
                ward = strength > 0 ? new Pulse(now, b, at, dir) : OFF;
                fracture = OFF;
                return struck && b > 0;
            }
            case "break" -> {
                // A release must not end a caster's wings or a different player's shield.
                ward = OFF;
                strength = 0;
                shattered = b == 1;
                fracture = new Pulse(now, shattered ? 10 : 5, at, dir);
                return shattered;
            }
            case "open" -> {
                if (b <= 0 || flight != null && flight.id == a) return false;
                boolean fresh = guard != a || !open.live(now);
                guard = a;
                open = new Pulse(now - (60 - min(60, b)), 60, at, dir);
                stars = 0;
                pick = OFF;
                openingSound = fresh && b == 60;
                return openingSound;
            }
            case "cancel" -> {
                if (guard == a) open = OFF;
                if (flight != null && flight.id == a) flight = null;
            }
            case "salvo" -> {
                if (b <= 0 || dir.horizontalDistanceSqr() < 1e-8 || flight != null && flight.id == a)
                    return false;
                if (guard == a) open = OFF;
                flight = new Flight(a, now, b, at, dir);
                return true;
            }
            case "impact" -> {
                if (flight != null && flight.id == b && flight.stop(a, at, dir, now))
                    return flight.sound(now);
            }
        }
        return false;
    }

    boolean active(long now) {
        if (flight != null && flight.expired(now)) flight = null;
        return warn.live(now) || worldVisible(now, false);
    }

    boolean worldVisible(double now, boolean first) {
        return !first && (stars > 0 || bell.live(now)) || roots.live(now) || echo.live(now)
                || open.live(now) || ward.live(now) || fracture.live(now) || flight != null;
    }

    /** Flight is world-locked at release. Present the last completed movement step
     * (like entity interpolation) so contact packets can cut even fractional steps. */
    static final class Flight {
        static final int COUNT = 12;
        static final double RANGE = 8;
        final int id, duration;
        final long start;
        final Vec3 origin;
        final Vec3[] axis = new Vec3[COUNT], hit = new Vec3[COUNT], normal = new Vec3[COUNT];
        final double[] contact = new double[COUNT];
        private long lastHitSound = -100, end;

        Flight(int id, long now, int duration, Vec3 origin, Vec3 first) {
            this.id = id;
            this.start = now;
            this.duration = duration;
            this.origin = origin;
            end = now + duration + 9;
            for (int i = 0; i < COUNT; i++) {
                axis[i] = StarSpears.direction(first, i);
                contact[i] = duration;
            }
        }

        boolean stop(int i, Vec3 at, Vec3 dir, long now) {
            if (i < 0 || i >= COUNT || hit[i] != null) return false;
            hit[i] = at;
            normal[i] = dir.lengthSqr() < 1e-8 ? axis[i] : dir.normalize();
            double exact = duration * max(0, min(1, at.subtract(origin).dot(axis[i]) / RANGE));
            // If latency exceeds the interpolation window, burst here immediately.
            contact[i] = max(exact, elapsed(now));
            end = max(end, now + 9);
            return true;
        }

        double elapsed(double now) { return max(0, now - start - 1); }
        boolean expired(long now) { return now >= end; }
        Vec3 tip(int i, double age) {
            if (hit[i] != null && age >= contact[i]) return hit[i];
            Vec3 p = origin.add(axis[i].scale(RANGE * min(1, max(0, age / duration))));
            if (hit[i] != null && p.distanceToSqr(origin) >= hit[i].distanceToSqr(origin)) return hit[i];
            return p;
        }

        boolean sound(long now) {
            if (lastHitSound == now) return false;
            lastHitSound = now;
            return true;
        }
    }
}
