package dev.twf.finalboss.weapon.shield;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One server-side throw. Age counts completed movement ticks. */
final class BucklerFlight {
    static final int COOLDOWN = 120;
    static final int REFUND = 60;
    static final int WINDOW = 7;
    static final double RADIUS = 0.5;
    static final int RETURN = 16;
    private static final int OUT = 16;
    private static final int PAUSE = 4;
    static final int AFTER_TURN = PAUSE + RETURN;
    private final Vec3 velocity;
    private final Set<UUID> hits = new HashSet<>();
    private int turn = OUT;
    private int age;
    private Vec3 position;
    private boolean caught;

    BucklerFlight(Vec3 start, Vec3 look) {
        position = start;
        velocity = look.normalize().scale(10.0 / OUT);
    }

    Vec3 position() {
        return position;
    }

    int remaining() {
        return turn + AFTER_TURN - age;
    }

    Vec3 motion(Vec3 owner) {
        if (age < turn) return velocity;
        if (age < turn + PAUSE || remaining() == 0) return Vec3.ZERO;
        return owner.subtract(position).scale(1.0 / remaining());
    }

    static boolean syncAt(int left) {
        return left % 4 == 0 || left == WINDOW;
    }

    boolean inWindow() {
        return remaining() > 0 && remaining() <= WINDOW;
    }

    void press(boolean sneaking, boolean originalInHand) {
        if (!sneaking && originalInHand && inWindow()) caught = true;
    }

    boolean perfect() {
        return caught && remaining() == 0;
    }

    boolean firstContact(UUID target) {
        return hits.add(target);
    }

    record Sweep(Vec3 start, Vec3 end, boolean returning, boolean wall) {
        float damage() {
            return returning ? 18.0F : 12.0F;
        }

        // The expanded box detects grazing cuts. A second ray to the real box
        // prevents this extra reach from striking through thin side walls.
        Vec3 contact(AABB box) {
            return contact(box, RADIUS);
        }

        Vec3 contact(AABB box, double radius) {
            AABB reach = box.inflate(radius);
            return reach.contains(start) ? start : reach.clip(start, end).orElse(null);
        }

        static Vec3 nearest(Vec3 from, AABB box) {
            return new Vec3(Math.max(box.minX, Math.min(box.maxX, from.x)),
                    Math.max(box.minY, Math.min(box.maxY, from.y)),
                    Math.max(box.minZ, Math.min(box.maxZ, from.z)));
        }
    }

    /** The clipper returns the first obstacle, or null for a clear segment. No hits during the pause. */
    Sweep advance(Vec3 owner, BiFunction<Vec3, Vec3, Vec3> clip) {
        if (remaining() == 0) return null;
        boolean returning = age >= turn + PAUSE;
        if (!returning && age >= turn) {
            age++;
            return null;
        }
        if (returning && remaining() == RETURN) hits.clear();
        Vec3 start = position;
        // Re-aim every tick, keeping the arrival time fixed even during a strafe.
        Vec3 end = start.add(motion(owner));
        Vec3 obstacle = clip.apply(start, end);
        age++;
        if (obstacle == null) {
            position = end;
        } else {
            // Stay just outside the struck face so the return ray can leave it.
            Vec3 path = obstacle.subtract(start);
            position = obstacle.subtract(path.normalize().scale(Math.min(0.001, path.length())));
            if (returning) age += remaining();
            else turn = age;
        }
        return new Sweep(start, position, returning, obstacle != null);
    }
}
