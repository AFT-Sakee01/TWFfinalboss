package dev.twf.finalboss.weapon.greatsword;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One low, moving crest. Both sides use its launch tick and the same clipped endpoints. */
record HoofBlade(int id, long launch, Vec3 origin, Vec3 tip) {
    static final double RANGE = 3.0;
    static final double SPEED = 0.5;
    static final double HEIGHT = 0.27;
    static final double RADIUS = 0.18;
    static final double HALF_HEIGHT = 0.21;
    static final float DAMAGE = 6;

    static Vec3 branch(Vec3 homeward, int sign) {
        // Rotate the *local return* heading by +/-45 degrees in the ground plane.
        return new Vec3(homeward.x - sign * homeward.z, 0, homeward.z + sign * homeward.x).normalize();
    }

    double duration() {
        return Math.min(RANGE, origin.distanceTo(tip)) / SPEED;
    }

    Vec3 at(double age) {
        double duration = duration();
        if (age <= 0) return origin;
        return age >= duration ? tip : origin.lerp(tip, age / duration);
    }

    /** Minkowski sweep, including a start inside a newly closed door. No wake damage. */
    static Vec3 contact(AABB bounds, Vec3 from, Vec3 to) {
        AABB box = bounds.inflate(RADIUS, HALF_HEIGHT, RADIUS);
        if (box.distanceToSqr(from) < 1e-14) return from;
        return box.clip(from, to).orElse(box.contains(to) ? to : null);
    }
}
