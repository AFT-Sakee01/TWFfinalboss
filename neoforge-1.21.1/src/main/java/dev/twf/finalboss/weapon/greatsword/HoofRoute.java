package dev.twf.finalboss.weapon.greatsword;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Arc length on the ground plane. Keep Y for step heights, never award mileage for jumping. */
final class HoofRoute {
    static final double LIMIT = 14;
    static final double SPEED = 10.0 / 20;
    private static final double EPS = 1e-7;

    private final List<Vec3> points = new ArrayList<>();
    private final List<Double> distances = new ArrayList<>();

    HoofRoute(Vec3 start) {
        points.add(start);
        distances.add(0.0);
    }

    List<Vec3> snapshot() {
        return List.copyOf(points);
    }

    Vec3 last() {
        return points.get(points.size() - 1);
    }

    double length() {
        return distances.get(distances.size() - 1);
    }

    static int marks(double distance) {
        return Math.min(3, (int) ((distance + EPS) / 4));
    }

    int damage() {
        return switch (marks(length())) {
            case 1 -> 16;
            case 2 -> 22;
            case 3 -> 28;
            default -> 0;
        };
    }

    // Forge teleport events cover even short /tp and pearls. Also reject discontinuities
    // from unannounced position changes (one normal sprint tick is ~0.28 blocks).
    boolean continuous(Vec3 point) {
        Vec3 step = point.subtract(last());
        return Math.abs(step.y) <= 0.625 && step.horizontalDistanceSqr() <= 1.25 * 1.25;
    }

    boolean append(Vec3 point) {
        double step = point.subtract(last()).horizontalDistance();
        double distance = length();
        if (step < EPS || distance >= LIMIT) return false;
        if (distance + step > LIMIT) point = last().lerp(point, (LIMIT - distance) / step);
        points.add(point);
        distances.add(distance + step >= LIMIT - EPS ? LIMIT : distance + step);
        return true;
    }

    // Footprints and cloak samples repeatedly query the same ordered arc lengths every frame.
    private int firstAtOrAfter(double distance) {
        int low = 0, high = distances.size() - 1;
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (distances.get(mid) < distance) low = mid + 1;
            else high = mid;
        }
        return low;
    }

    Vec3 at(double distance) {
        if (distance >= length()) return last();
        if (distance <= 0) return points.get(0);
        int i = firstAtOrAfter(distance);
        double start = distances.get(i - 1);
        return points.get(i - 1).lerp(points.get(i), (distance - start) / (distances.get(i) - start));
    }

    /** At a corner take the outgoing reverse segment, never the chord across the bend. */
    Vec3 homeward(double distance) {
        for (int i = firstAtOrAfter(distance - EPS); i >= 1; i--) {
            Vec3 delta = points.get(i - 1).subtract(points.get(i));
            double length = delta.horizontalDistance();
            if (length > EPS) return new Vec3(delta.x / length, 0, delta.z / length);
        }
        return Vec3.ZERO;
    }

    // Reserve all turns and folds for the stronger direct strike, even before the rider gets there.
    boolean inLane(Vec3 position, AABB body) {
        for (int i = 1; i < points.size(); i++) {
            Vec3 nearest = closest(points.get(i - 1), points.get(i), position);
            if (HoofCollision.inReach(nearest, position, body)) return true;
        }
        return false;
    }

    /** Visit every corner passed this tick. A blocked segment stops the whole return immediately. */
    boolean reverse(double from, double to, BiPredicate<Vec3, Vec3> visit) {
        Vec3 tip = at(from);
        for (int i = firstAtOrAfter(from) - 1; i > 0 && distances.get(i) > to; i--) {
            Vec3 corner = points.get(i);
            if (!visit.test(tip, corner)) return false;
            tip = corner;
        }
        return visit.test(tip, at(to));
    }

    /** Closest point on this swept segment, including both endpoints at launch and arrival. */
    static Vec3 closest(Vec3 a, Vec3 b, Vec3 target) {
        Vec3 delta = b.subtract(a);
        double size = delta.horizontalDistanceSqr();
        if (size == 0) return a;
        double t = ((target.x - a.x) * delta.x + (target.z - a.z) * delta.z) / size;
        return a.lerp(b, Math.max(0, Math.min(t, 1)));
    }
}
