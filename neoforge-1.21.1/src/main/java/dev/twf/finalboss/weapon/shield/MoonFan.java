package dev.twf.finalboss.weapon.shield;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.world.phys.Vec3;

/** One set of launch parameters drives both collision and the animated blades. */
final class MoonFan {
    static final int COUNT = 5, LIFE = 9, LIMIT = 4;
    static final double RANGE = 6, RADIUS = .4;
    static final float DAMAGE = 6;
    private static final Vec3 Y = new Vec3(0, 1, 0);
    final Vec3 origin, forward, side, up;
    private final Set<UUID> hit = new HashSet<>();
    private int stopped;
    private int age;

    MoonFan(Vec3 origin, Vec3 aim) {
        this.origin = origin;
        forward = aim.normalize();
        side = forward.cross(Math.abs(forward.y) > .9999 ? new Vec3(0, 0, 1) : Y).normalize();
        up = side.cross(forward);
    }

    Vec3 muzzle(int handSign) {
        return origin.add(forward.scale(.44)).add(side.scale(.16 * handSign)).add(up.scale(-.36));
    }

    private Vec3 point(int lane, int tick) {
        double u = tick / (double) LIFE;
        double a = Math.toRadians((lane - 2) * (10 + 9 * u));
        double distance = RANGE * u;
        return origin.add(forward.scale(distance * Math.cos(a))).add(side.scale(distance * Math.sin(a)))
                .add(up.scale(-.12 * Math.sin(Math.PI * u)));
    }

    // Interpolate the same chords swept by the server, even on the outermost curve.
    Vec3 position(int lane, double time) {
        double t = Math.max(0, Math.min(LIFE, time));
        int start = (int) t;
        return t == start ? point(lane, start) : point(lane, start).lerp(point(lane, start + 1), t - start);
    }

    boolean finished() {
        return age >= LIFE || stopped == (1 << COUNT) - 1 || hit.size() >= LIMIT;
    }

    boolean damage(UUID key, BooleanSupplier apply) {
        if (hit.size() >= LIMIT || hit.contains(key) || !apply.getAsBoolean()) return false;
        hit.add(key);
        return true;
    }

    record Stop(int lane, float time) {}

    /** One blade stops on scenery. On exhaustion of the shared hit budget all remaining blades dissipate. */
    List<Stop> advance(BiFunction<Vec3, Vec3, Vec3> clip, Consumer<BucklerFlight.Sweep> strike) {
        if (finished()) return List.of();
        List<Stop> stops = new ArrayList<>();
        age++;
        for (int order = 0; order < COUNT; order++) {
            int lane = 2 + (order % 2 == 0 ? order / 2 : -(order + 1) / 2);
            if ((stopped & 1 << lane) != 0) continue;
            Vec3 from = point(lane, age - 1), to = point(lane, age);
            Vec3 wall = clip.apply(from, to);
            if (wall != null) {
                stopped |= 1 << lane;
                double fraction = Math.min(1, from.distanceTo(wall) / from.distanceTo(to));
                stops.add(new Stop(lane, (float) (age - 1 + fraction)));
                to = wall;
            }
            if (from.distanceToSqr(to) > 1e-8) {
                strike.accept(new BucklerFlight.Sweep(from, to, false, wall != null));
            }
            if (hit.size() >= LIMIT) {
                for (int i = 0; i < COUNT; i++) {
                    if ((stopped & 1 << i) == 0) stops.add(new Stop(i, age));
                }
                break;
            }
        }
        return stops;
    }
}
