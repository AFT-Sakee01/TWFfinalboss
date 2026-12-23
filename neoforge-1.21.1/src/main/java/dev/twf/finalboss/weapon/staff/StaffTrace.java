package dev.twf.finalboss.weapon.staff;

import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Shared clipping for the local preview and the server's independent shot calculation. */
class StaffTrace {
    record Focus(Vec3 anchor, Vec3 point, boolean valid) {}
    record Stop(Vec3 point, boolean ground, boolean blocked) {}

    final Level level;
    final Vec3 eye;
    final Vec3 look;
    private final Player player;
    private final CollisionContext context;

    StaffTrace(Player player) {
        this.player = player;
        level = player.level();
        eye = player.getEyePosition();
        look = player.getLookAngle().normalize();
        context = CollisionContext.of(player);
    }

    // Never load a chunk for a preview or allow a shot through an unavailable chunk.
    Stop trace(Vec3 from, Vec3 to) {
        return BlockGetter.traverseBlocks(from, to, context, (collision, pos) -> {
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null || !level.getWorldBorder().isWithinBounds(pos)) {
                return new Stop(new AABB(pos).clip(from, to).orElse(from), false, true);
            }
            BlockHitResult hit = chunk.getBlockState(pos).getCollisionShape(level, pos, collision)
                    .clip(from, to, pos);
            if (hit == null) return null;
            if (hit.isInside()) return new Stop(from, false, true);
            return new Stop(hit.getLocation(), hit.getDirection() == Direction.UP, true);
        }, ignored -> new Stop(to, false, false));
    }

    StaffBeam clip(Vec3 from, Vec3 to) {
        Stop stop = trace(from, to);
        return new StaffBeam(from, stop.point, stop.blocked);
    }

    StaffBeam.Sight resolve(Focus focus, InteractionHand hand) {
        boolean right = (player.getMainArm() == HumanoidArm.RIGHT) == (hand == InteractionHand.MAIN_HAND);
        Vec3 tip = StaffBeam.tip(eye, look, player.getYRot(), right);
        if (trace(eye, tip).blocked) tip = eye;
        StaffBeam sun = StaffBeam.through(tip, focus.point, look, this::clip);
        StaffBeam moon = StaffBeam.through(focus.anchor, focus.point, look, this::clip);
        return new StaffBeam.Sight(sun, moon, focus.point, focus.valid);
    }
}
