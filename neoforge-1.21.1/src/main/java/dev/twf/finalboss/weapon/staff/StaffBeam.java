package dev.twf.finalboss.weapon.staff;

import java.util.function.BiFunction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Finite centre line, already clipped to this source's first obstacle. */
record StaffBeam(Vec3 from, Vec3 to, boolean blocked) {
    static final double RANGE = 16.0;
    static final double RADIUS = 0.5;
    private static final double EPS = 1.0e-7;

    static Vec3 tip(Vec3 eye, Vec3 look, float yaw, boolean right) {
        Vec3 side = Vec3.directionFromRotation(0, yaw + 90);
        return eye.add(look.scale(.48)).add(side.scale(right ? .32 : -.32)).add(0, -.21, 0);
    }

    static StaffBeam through(Vec3 from, Vec3 focus, Vec3 fallback,
                             BiFunction<Vec3, Vec3, StaffBeam> clip) {
        Vec3 direction = focus.subtract(from).normalize();
        if (direction.lengthSqr() < EPS) direction = fallback.normalize();
        return clip.apply(from, from.add(direction.scale(RANGE)));
    }

    boolean reaches(Vec3 focus) {
        Vec3 span = to.subtract(from);
        if (span.lengthSqr() < EPS) return false;
        double fraction = focus.subtract(from).dot(span) / span.lengthSqr();
        return from.lerp(to, Math.max(0, Math.min(1, fraction))).distanceToSqr(focus) < 1.0e-10;
    }

    /** Return a point on the actual hitbox for a final visibility check, or null for a miss. */
    Vec3 contact(AABB box) {
        Vec3 axis = to.subtract(from);
        double length2 = axis.lengthSqr();
        if (length2 < EPS || box.distanceToSqr(from) > RANGE * RANGE + EPS) return null;
        if (box.contains(from)) return from;
        Vec3 direct = box.clip(from, to).orElse(null);
        if (direct != null) return direct;

        // Flat end caps. Inflating the AABB alone would extend through doors and past 16 m.
        double along = box.getCenter().subtract(from).dot(axis);
        double extent = (Math.abs(axis.x) * box.getXsize() + Math.abs(axis.y) * box.getYsize()
                + Math.abs(axis.z) * box.getZsize()) * 0.5;
        if (along + extent < -EPS || along - extent > length2 + EPS) return null;
        if (!box.inflate(RADIUS + EPS).intersects(from, to)) return null;

        // Squared distance to a box is convex along a line. Find the closest point
        // for oblique grazes rather than giving diagonal beams a wider square profile.
        double low = 0, high = 1;
        for (int i = 0; i < 25; i++) {
            double t = (low + high) * 0.5;
            Vec3 point = from.add(axis.scale(t));
            if (point.subtract(nearest(box, point)).dot(axis) < 0) low = t;
            else high = t;
        }
        Vec3 point = from.add(axis.scale(high));
        Vec3 hit = nearest(box, point);
        return hit.distanceToSqr(point) <= RADIUS * RADIUS + EPS
                && from.distanceToSqr(hit) <= RANGE * RANGE + EPS ? hit : null;
    }

    static Vec3 nearest(AABB box, Vec3 point) {
        return new Vec3(Math.max(box.minX, Math.min(box.maxX, point.x)),
                Math.max(box.minY, Math.min(box.maxY, point.y)),
                Math.max(box.minZ, Math.min(box.maxZ, point.z)));
    }

    record Sight(StaffBeam sun, StaffBeam moon, Vec3 focus, boolean valid) {
        boolean aligned() {
            return valid && sun.reaches(focus) && moon.reaches(focus);
        }
    }
}
