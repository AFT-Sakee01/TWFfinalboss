package dev.twf.finalboss.weapon.greatsword;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

final class HoofCollision {
    private HoofCollision() {}

    static boolean grounded(ServerPlayer player) {
        // onGround can be false for a stationary server tick with zero vertical motion.
        // Require actual collision support under the feet, independent of the client's flag.
        if (player.isPassenger() || player.isFallFlying() || player.isSwimming()
                || player.getAbilities().flying || player.isSleeping()) return false;
        AABB feet = player.getBoundingBox();
        AABB floor = new AABB(feet.minX, feet.minY - 0.015, feet.minZ, feet.maxX, feet.minY, feet.maxZ);
        return loaded(player.serverLevel(), floor)
                && player.level().getBlockCollisions(player, floor).iterator().hasNext();
    }

    // A swept vertical band, high enough to pass the steps a walking player can climb.
    // Query block shapes only. Even a stationary launch point inside a closed door is blocked.
    static boolean passable(ServerLevel level, Vec3 a, Vec3 b) {
        return clear(level, a.add(0, 1.05, 0), b.add(0, 1.05, 0), 0.42);
    }

    static boolean inReach(Vec3 point, Vec3 target, AABB box) {
        return target.subtract(point).horizontalDistanceSqr() <= 1.0
                && box.minY < point.y + 1.8 && box.maxY > point.y;
    }

    static boolean visible(ServerLevel level, Vec3 point, Vec3 target, AABB box) {
        // Ray from the passing horse, never from the player who may already be around a corner.
        double y = Mth.clamp(point.y + 0.95, box.minY + box.getYsize() * 0.2, box.maxY - box.getYsize() * 0.2);
        return clear(level, point.add(0, 0.95, 0), new Vec3(target.x, y, target.z), 0.001);
    }

    static boolean bladeVisible(ServerLevel level, Vec3 contact, AABB body) {
        Vec3 center = body.getCenter();
        double y = Mth.clamp(contact.y, body.minY, body.maxY);
        return clear(level, contact, new Vec3(center.x, y, center.z), 0.001);
    }

    static Vec3 bladeLimit(ServerLevel level, Vec3 from, Vec3 to) {
        AABB sweep = new AABB(from, to).inflate(HoofBlade.RADIUS, HoofBlade.HALF_HEIGHT, HoofBlade.RADIUS);
        if (!loaded(level, sweep)) return from;
        Vec3 end = to;
        for (VoxelShape shape : level.getBlockCollisions(null, sweep)) {
            for (AABB bounds : shape.toAabbs()) {
                Vec3 contact = HoofBlade.contact(bounds, from, end);
                if (contact != null) end = contact;
            }
        }
        return end;
    }

    private static boolean clear(ServerLevel level, Vec3 a, Vec3 b, double halfHeight) {
        AABB sweep = new AABB(a, b).inflate(0.001, halfHeight, 0.001);
        if (!loaded(level, sweep)) return false;
        for (VoxelShape shape : level.getBlockCollisions(null, sweep)) {
            for (AABB box : shape.toAabbs()) {
                if (intersects(box, a, b, halfHeight)) return false;
            }
        }
        return true;
    }

    static boolean intersects(AABB box, Vec3 a, Vec3 b, double halfHeight) {
        AABB expanded = box.inflate(0.001, halfHeight, 0.001);
        return expanded.contains(a) || expanded.contains(b) || expanded.clip(a, b).isPresent();
    }

    private static boolean loaded(ServerLevel level, AABB box) {
        for (int x = Mth.floor(box.minX) >> 4; x <= Mth.floor(box.maxX) >> 4; x++) {
            for (int z = Mth.floor(box.minZ) >> 4; z <= Mth.floor(box.maxZ) >> 4; z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        return true;
    }
}
