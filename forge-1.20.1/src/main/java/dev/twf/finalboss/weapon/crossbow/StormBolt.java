package dev.twf.finalboss.weapon.crossbow;

import dev.twf.finalboss.combat.WeaponCombat;
import java.util.function.Predicate;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Server-side swept bolt. It has no physical entity, pickup, block contact or chunk ticket. */
final class StormBolt {
    static final int RANGE = 32;
    private static final double EPS = 0.0001;
    final StormPattern.Flight path;
    final Vec3 muzzle;
    private int age;
    private Vec3 anchor;
    Vec3 stop;
    boolean struck;

    StormBolt(ServerPlayer shooter, InteractionHand hand) {
        Vec3 origin = shooter.getEyePosition();
        path = StormPattern.Flight.bolt(origin, origin.add(shooter.getLookAngle().scale(RANGE)));
        // Start only the visible trail at the raised crossbow. Collision still follows the eye ray.
        Vec3 right = Vec3.directionFromRotation(0, shooter.getYRot() + 90);
        double side = (shooter.getMainArm() == HumanoidArm.RIGHT) == (hand == InteractionHand.MAIN_HAND) ? .31 : -.31;
        muzzle = origin.add(shooter.getLookAngle().scale(.82)).add(right.scale(side))
                .add(shooter.getUpVector(1).scale(-.24));
    }

    Vec3 anchor() {
        return anchor;
    }

    record Contact(Vec3 point, LivingEntity victim, BlockHitResult block) {}

    /** Sweep only the current chord, with a solid face winning a tie against an entity. */
    static Contact sweep(ServerLevel level, ServerPlayer owner, Vec3 position, Vec3 end,
                         Predicate<LivingEntity> eligible) {
        if (!loaded(level, position, end)) return new Contact(position, null, null);
        BlockHitResult block = ray(level, owner, position, end);
        Vec3 stop = block.getLocation();
        double nearest = position.distanceToSqr(stop);
        LivingEntity victim = null;
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class,
                new AABB(position, stop).inflate(0.1),
                e -> e.isPickable() && eligible.test(e) && WeaponCombat.canHit(owner, e))) {
            AABB box = entity.getBoundingBox();
            Vec3 contact = box.contains(position) ? position : box.clip(position, end).orElse(null);
            if (contact != null && position.distanceToSqr(contact) < nearest) {
                nearest = position.distanceToSqr(contact);
                victim = entity;
                stop = contact;
            }
        }
        if (victim != null) return new Contact(stop, victim, null);
        return block.getType() == HitResult.Type.BLOCK ? new Contact(stop, null, block) : null;
    }

    boolean advance(ServerLevel level, ServerPlayer owner) {
        Vec3 start = path.at(age), end = path.at(++age);
        Contact hit = sweep(level, owner, start, end, e -> true);
        stop = hit == null ? end : hit.point();
        if (hit == null) return age >= path.end();
        LivingEntity victim = hit.victim();
        BlockHitResult block = hit.block();
        struck = victim != null || block != null;
        if (victim != null) {
            // Capture the feet before knockback, death or a reaction moves the victim.
            Vec3 feet = victim.position();
            WeaponCombat.hurt(owner, victim, 12);
            anchor = ground(level, owner, feet);
            return true;
        }
        if (block != null) {
            // On a vertical face search on the exposed side, never inside the wall.
            Direction face = block.getDirection();
            Vec3 contact = stop.add(face.getStepX() * 0.02, face.getStepY() < 0 ? -0.02 : 0,
                    face.getStepZ() * 0.02);
            if (!block.isInside()) anchor = ground(level, owner, contact);
            return true;
        }
        return true;
    }

    static Vec3 ground(ServerLevel level, ServerPlayer owner, Vec3 feet) {
        // VoxelShape.clip samples 0.1% into the ray before its boundary test. Start above
        // that sample or an exact floor contact is reported as starting inside the block.
        Vec3 start = feet.add(0, 0.01, 0), end = feet.add(0, -3 - EPS, 0);
        if (!loaded(level, start, end)) return null;
        BlockHitResult hit = ray(level, owner, start, end);
        return hit.getType() == HitResult.Type.BLOCK && !hit.isInside() && hit.getDirection() == Direction.UP
                && hit.getLocation().y <= feet.y + EPS && feet.y - hit.getLocation().y <= 3.000001
                ? hit.getLocation() : null;
    }

    static boolean clear(ServerLevel level, ServerPlayer owner, Vec3 a, Vec3 b) {
        return loaded(level, a, b) && ray(level, owner, a, b).getType() == HitResult.Type.MISS;
    }

    private static BlockHitResult ray(ServerLevel level, ServerPlayer owner, Vec3 a, Vec3 b) {
        return level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
    }

    // clip nudges ray endpoints across voxel boundaries. Include that margin before reading blocks.
    private static boolean loaded(ServerLevel level, Vec3 a, Vec3 b) {
        AABB bounds = new AABB(a, b).inflate(EPS);
        for (int x = Mth.floor(bounds.minX) >> 4; x <= Mth.floor(bounds.maxX) >> 4; x++) {
            for (int z = Mth.floor(bounds.minZ) >> 4; z <= Mth.floor(bounds.maxZ) >> 4; z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        return true;
    }
}
