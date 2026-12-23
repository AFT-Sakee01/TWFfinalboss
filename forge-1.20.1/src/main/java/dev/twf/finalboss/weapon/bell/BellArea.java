package dev.twf.finalboss.weapon.bell;

import dev.twf.finalboss.combat.WeaponCombat;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class BellArea {
    static final double RANGE = 16;
    static final double HALF_LENGTH = 5;
    static final double HALF_WIDTH = 0.75;
    static final double RADIUS = 3;
    private static final double DIAGONAL = Math.sqrt(0.5);
    static final Vec3[] DIRECTIONS = {
            new Vec3(1, 0, 0), new Vec3(0, 0, 1), new Vec3(DIAGONAL, 0, DIAGONAL)
    };

    private BellArea() {}

    static LivingEntity aim(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(RANGE));
        LivingEntity best = null;
        double closest = RANGE * RANGE;
        for (LivingEntity mob : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, end).inflate(0.5))) {
            if (!mob.isPickable() || mob.isInvisibleTo(player) || !WeaponCombat.canHit(player, mob)) continue;
            AABB box = mob.getBoundingBox().inflate(mob.getPickRadius());
            Vec3 hit = box.contains(eye) ? eye : box.clip(eye, end).orElse(null);
            if (hit != null && eye.distanceToSqr(hit) <= closest && clear(player, eye, hit)) {
                closest = eye.distanceToSqr(hit);
                best = mob;
            }
        }
        return best;
    }

    static boolean loaded(ServerLevel level, Vec3 point) {
        return level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(point.x),
                SectionPos.blockToSectionCoord(point.z));
    }

    static boolean clear(ServerPlayer owner, Vec3 from, Vec3 to) {
        HitResult trace = clip(owner, from, to);
        return trace != null && trace.getType() == HitResult.Type.MISS;
    }

    /** A null trace denotes an unloaded edge, never a clear path. */
    static HitResult clip(ServerPlayer owner, Vec3 from, Vec3 to) {
        ServerLevel level = owner.serverLevel();
        // Check the small bounding rectangle before clip: a missing chunk is a wall.
        int minX = SectionPos.blockToSectionCoord(Math.min(from.x, to.x) - 0.001);
        int minZ = SectionPos.blockToSectionCoord(Math.min(from.z, to.z) - 0.001);
        int maxX = SectionPos.blockToSectionCoord(Math.max(from.x, to.x) + 0.001);
        int maxZ = SectionPos.blockToSectionCoord(Math.max(from.z, to.z) + 0.001);
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (!level.getChunkSource().hasChunk(x, z)) return null;
            }
        }
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
    }

    /** Separating axes of the horizontal 10 x 1.5 rectangle and the mob's hit box. */
    static boolean crosses(Vec3 center, Vec3 axis, AABB box) {
        if (box.maxY <= center.y || box.minY >= center.y + 2) return false;
        double dx = (box.minX + box.maxX) * 0.5 - center.x;
        double dz = (box.minZ + box.maxZ) * 0.5 - center.z;
        double x = box.getXsize() * 0.5, z = box.getZsize() * 0.5;
        // All three direction vectors have nonnegative components.
        return Math.abs(dx) <= HALF_LENGTH * axis.x + HALF_WIDTH * axis.z + x
                && Math.abs(dz) <= HALF_LENGTH * axis.z + HALF_WIDTH * axis.x + z
                && Math.abs(dx * axis.x + dz * axis.z) <= HALF_LENGTH + x * axis.x + z * axis.z
                && Math.abs(dx * axis.z - dz * axis.x) <= HALF_WIDTH + x * axis.z + z * axis.x;
    }

    static boolean inBlast(Vec3 feet, AABB box) {
        return box.distanceToSqr(feet) <= RADIUS * RADIUS;
    }

    static Set<UUID> hit(ServerPlayer owner, Vec3 center, int rider) {
        boolean lance = rider < 0;
        double reach = lance ? RADIUS : HALF_LENGTH;
        AABB area = new AABB(center, center).inflate(reach + 0.01);
        Set<UUID> seen = new HashSet<>();
        for (LivingEntity mob : owner.serverLevel().getEntitiesOfClass(LivingEntity.class, area)) {
            AABB box = mob.getBoundingBox();
            if (!(lance ? inBlast(center, box) : crosses(center, DIRECTIONS[rider], box))) continue;
            if (!WeaponCombat.canHit(owner, mob) || !clear(owner, center.add(0, 0.65, 0), box.getCenter())) continue;
            if (seen.add(WeaponCombat.hitId(mob))) {
                WeaponCombat.hurt(owner, mob, lance ? BellSequence.LANCE_DAMAGE : BellSequence.RIDER_DAMAGE);
            }
        }
        return seen;
    }
}
