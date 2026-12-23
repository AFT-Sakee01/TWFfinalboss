package dev.twf.finalboss.weapon.crossbow;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.world.phys.Vec3;

/** A snapshot of the conductive edges. Project onto the floor for area and edge distance. */
final class StormCage {
    static final double RAIL = 0.48;
    private static final double EPS = 1.0e-7;
    private static final double EDGE_RADIUS = 0.5;
    private static final double VERTICAL_REACH = 1.0;

    record Edge(Vec3 from, Vec3 to) {
        Vec3 closest(Vec3 p) {
            Vec3 d = to.subtract(from);
            double t = ((p.x - from.x) * d.x + (p.z - from.z) * d.z) / d.horizontalDistanceSqr();
            return from.lerp(to, Math.max(0, Math.min(1, t)));
        }
    }

    final List<Edge> edges = new ArrayList<>(3);
    final boolean triangle;
    final StormPattern pattern;
    private final List<Vec3> pins;
    private final BiPredicate<Vec3, Vec3> visible;

    StormCage(List<Vec3> pins, BiPredicate<Vec3, Vec3> visible) {
        this.pins = List.copyOf(pins);
        this.visible = visible;
        int mask = 0;
        for (int i = 0; i < pins.size(); i++) {
            for (int j = i + 1; j < pins.size(); j++) {
                Vec3 a = pins.get(i), b = pins.get(j);
                if (a.subtract(b).horizontalDistanceSqr() > EPS && a.distanceToSqr(b) <= 144 + EPS
                        && Math.abs(a.y - b.y) <= 2 + EPS && clear(a, b)) {
                    edges.add(new Edge(a, b));
                    mask |= 1 << (j == i + 1 ? i : 2);
                }
            }
        }
        triangle = edges.size() == 3 && Math.abs(cross(pins.get(0), pins.get(1), pins.get(2))) >= 4 - EPS;
        pattern = new StormPattern(this.pins, mask | (triangle ? StormPattern.INTERIOR : 0));
    }

    /** A point on the mathematical boundary gets 16. Strictly inside, even in the edge band, gets 24. */
    int damage(Vec3 feet) {
        if (triangle) {
            Vec3 a = pins.get(0), b = pins.get(1), c = pins.get(2);
            double area2 = cross(a, b, c);
            double wa = cross(b, c, feet) / area2;
            double wb = cross(c, a, feet) / area2;
            double wc = 1 - wa - wb;
            if (wa > EPS && wb > EPS && wc > EPS
                    && Math.abs(feet.y - (a.y * wa + b.y * wb + c.y * wc)) <= VERTICAL_REACH
                    && (clear(a, feet) || clear(b, feet) || clear(c, feet))) {
                return 24;
            }
        }
        for (Edge edge : edges) {
            Vec3 nearest = edge.closest(feet);
            if (nearest.subtract(feet).horizontalDistanceSqr() <= EDGE_RADIUS * EDGE_RADIUS + EPS
                    && Math.abs(nearest.y - feet.y) <= VERTICAL_REACH && clear(nearest, feet)) {
                return 16;
            }
        }
        return 0;
    }

    private boolean clear(Vec3 a, Vec3 b) {
        return visible.test(a.add(0, RAIL, 0), b.add(0, RAIL, 0));
    }

    private static double cross(Vec3 a, Vec3 b, Vec3 p) {
        return (b.x - a.x) * (p.z - a.z) - (p.x - a.x) * (b.z - a.z);
    }
}
