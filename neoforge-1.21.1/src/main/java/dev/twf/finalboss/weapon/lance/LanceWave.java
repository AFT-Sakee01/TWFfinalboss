package dev.twf.finalboss.weapon.lance;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One travelling blade, measured from the original mark. No client or boss dependencies. */
final class LanceWave {
    static final int LANES = 4;
    static final int TICKS = 12;
    static final double SPEED = .625;
    static final double RANGE = SPEED * TICKS;
    static final double HALF = .46;
    static final double HEIGHT = .95;
    static final double FLOOR = .04;
    static final double GAP = .25;
    static final int DAMAGE = 8;
    static final int MAX_HITS = 6;
    static final double EPS = 1e-5;

    private LanceWave() {}

    static Vec3 direction(int lane) {
        return switch (lane) {
            case 0 -> new Vec3(1, 0, 0);
            case 1 -> new Vec3(0, 0, 1);
            case 2 -> new Vec3(-1, 0, 0);
            case 3 -> new Vec3(0, 0, -1);
            default -> throw new IllegalArgumentException("Unknown wave " + lane);
        };
    }

    static double distance(double ticks) {
        return Math.min(RANGE, Math.max(0, ticks * SPEED));
    }

    // Axis-aligned lanes make the exact sweep of the vertical leading edge a box.
    static AABB sweep(Vec3 center, int lane, double from, double to) {
        Vec3 dir = direction(lane);
        return new AABB(center.add(dir.scale(from)).add(0, FLOOR, 0),
                center.add(dir.scale(to)).add(0, HEIGHT, 0))
                .inflate(Math.abs(dir.z) * HALF, 0, Math.abs(dir.x) * HALF);
    }

    private record Support(double start, double end) {}

    /**
     * Project the actual block collision boxes onto the lane. Only the connected
     * floor under the blade supports it. A gap is a stop, even between tick samples.
     */
    static double limit(Vec3 center, int lane, double from, double to, Iterable<AABB> boxes) {
        AABB path = sweep(center, lane, from, to);
        boolean xAxis = lane % 2 == 0;
        List<Support> supports = new ArrayList<>();
        double stop = to;
        for (AABB block : boxes) {
            double min = xAxis ? block.minX - center.x : block.minZ - center.z;
            double max = xAxis ? block.maxX - center.x : block.maxZ - center.z;
            double start = lane < 2 ? min : -max;
            double end = lane < 2 ? max : -min;
            if (end <= from || start >= to) continue;
            if (path.intersects(block)) {
                stop = Math.min(stop, Math.max(from, start));
            } else if (block.maxY >= center.y - GAP && block.maxY <= center.y + FLOOR
                    && (xAxis ? block.minZ <= center.z && block.maxZ >= center.z
                              : block.minX <= center.x && block.maxX >= center.x)) {
                supports.add(new Support(start, end));
            }
        }
        supports.sort(Comparator.comparingDouble(Support::start));
        double floorEnd = from;
        for (Support part : supports) {
            if (part.start > floorEnd + EPS) break;
            floorEnd = Math.max(floorEnd, part.end);
        }
        return Math.min(stop, floorEnd);
    }
}
