package dev.twf.finalboss.boss;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The landing is the players' feet. Keep a clear approach to the chest two blocks north. */
final class RuinLanding {
    private RuinLanding() {}

    private static boolean stable(ServerLevel level,BlockPos pos,boolean courtyard) {
        var state=level.getBlockState(pos);
        return !state.isAir() && state.getFluidState().isEmpty() && !state.hasBlockEntity()
                && !state.is(Blocks.MAGMA_BLOCK) && !state.is(Blocks.POWDER_SNOW)
                && !state.is(BlockTags.LEAVES) && !(state.getBlock() instanceof FallingBlock)
                && !state.is(KnightRegistry.FLOOR.get()) && (courtyard || !CastleRuin.material(state))
                && state.isCollisionShapeFullBlock(level,pos) && state.isFaceSturdy(level,pos,Direction.UP);
    }

    // A three-by-five footprint leaves space for a party around the chest.
    // Validate the entire site before making any change, including the border.
    private static boolean room(ServerLevel level,BlockPos feet,boolean build,boolean courtyard) {
        var a=feet.offset(-1,-1,-3);
        var b=feet.offset(1,1,1);
        if(level.isOutsideBuildHeight(a) || level.isOutsideBuildHeight(b)
                || !level.getWorldBorder().isWithinBounds(a) || !level.getWorldBorder().isWithinBounds(b)
                || !level.hasChunksAt(a,b)) return false;
        for(var p:BlockPos.betweenClosed(a,b)) {
            if(!build && p.getY()<feet.getY()) {
                if(!stable(level,p,courtyard)) return false;
            } else if(!level.isEmptyBlock(p)) return false;
        }
        if(build && !level.getEntities(null,new AABB(a,b.below()).expandTowards(1,0,1)).isEmpty()) return false;
        return level.getEntities(null,new AABB(feet.north(2))).isEmpty();
    }

    private static BlockPos platform(ServerLevel level,BlockPos feet) {
        var tile=Blocks.POLISHED_ANDESITE.defaultBlockState();
        for(var p:BlockPos.betweenClosed(feet.offset(-1,-1,-3),feet.offset(1,-1,1))) {
            if(!level.isEmptyBlock(p) || !level.setBlock(p,tile,CastleRuin.FLAGS)) return null;
        }
        return feet;
    }

    static BlockPos find(ServerLevel level,BlockPos roof) {
        // This storey is below every cut in the central court, even during a deferred sweep.
        var court=roof.atY(CastleFracture.floor(roof)+1).offset(6,0,6);
        for(var middle:BlockPos.spiralAround(court,10,Direction.EAST,Direction.SOUTH)) {
            var feet=middle.south();
            if(room(level,feet,false,true)) return feet;
        }
        BlockPos pad=null;
        for(var middle:BlockPos.spiralAround(roof,12,Direction.EAST,Direction.SOUTH)) {
            if(!level.hasChunkAt(middle)) continue;
            int y=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,middle.getX(),middle.getZ());
            if(y<=level.getMinBuildHeight() || y>=roof.getY()) continue;
            var feet=middle.atY(y).south();
            if(!stable(level,feet.north().below(),false)) continue;
            if(room(level,feet,false,false)) return feet;
            if(pad==null && room(level,feet.above(),true,false)) pad=feet.above();
        }
        if(pad!=null) return platform(level,pad);
        // A flooded or excavated foundation can have no usable terrain at all.
        // Only fill empty space in the former roof, never cut into a build.
        for(var middle:BlockPos.spiralAround(roof,12,Direction.EAST,Direction.SOUTH)) {
            var feet=middle.south();
            if(room(level,feet,true,false)) return platform(level,feet);
        }
        return null;
    }

    static void rescue(ServerLevel level,BlockPos roof,BlockPos landing) {
        if(landing==null || !level.hasChunkAt(roof)) return;
        var start=level.structureManager().getStructureWithPieceAt(roof,GarrisonSpawns.CASTLE);
        if(!start.isValid()) return;
        for(var p:level.players()) {
            if(!p.isAlive() || p.isRemoved() || p.isCreative() || p.isSpectator() || TowerEvents.inFight(p)
                    || p.getAbilities().mayfly || p.getAbilities().flying || p.isFallFlying() || p.isPassenger()
                    || p.isSleeping() || p.isInWater() || p.onClimbable() || p.getDeltaMovement().y>0
                    || p.hasEffect(MobEffects.SLOW_FALLING) || p.hasEffect(MobEffects.LEVITATION)) continue;
            var feet=p.blockPosition();
            if(start.getPieces().stream().noneMatch(piece->piece.getBoundingBox().isInside(feet)
                    || piece.getBoundingBox().isInside(feet.below()))) continue;
            // onGround may still describe a floor removed earlier this same tick.
            var drop=p.getBoundingBox().expandTowards(0,-3,0);
            if(level.getBlockCollisions(p,drop).iterator().hasNext() || level.containsAnyLiquid(drop)) continue;
            TowerArena.relocate(p,Vec3.atBottomCenterOf(landing));
        }
    }
}
