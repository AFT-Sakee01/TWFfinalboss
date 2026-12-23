package dev.twf.finalboss.boss;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;

/** A temporary surface. The scheduled tick also cleans orphaned tiles after a server restart. */
final class TowerFloor extends Block {
    private record Tile(ServerLevel level, BlockPos pos) {}
    private static final Set<Tile> ACTIVE = new HashSet<>();

    TowerFloor() {
        super(Properties.of().strength(-1,3600000).noLootTable().lightLevel(s -> 9)
                .pushReaction(PushReaction.BLOCK).sound(SoundType.AMETHYST));
    }
    @Override public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        if (!level.isClientSide) level.scheduleTick(pos,this,100+level.random.nextInt(40));
    }
    @Override public void tick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random) {
        if (ACTIVE.contains(new Tile(level,pos))) level.scheduleTick(pos,this,100);
        else level.removeBlock(pos,false);
    }
    static boolean place(ServerLevel level,BlockPos pos) {
        if (!level.isEmptyBlock(pos) || !level.setBlock(pos,KnightRegistry.FLOOR.get().defaultBlockState(),Block.UPDATE_CLIENTS)) return false;
        ACTIVE.add(new Tile(level,pos));
        return true;
    }
    static void release(ServerLevel level,BlockPos pos) {
        ACTIVE.remove(new Tile(level,pos));
        if (level.hasChunkAt(pos) && level.getBlockState(pos).is(KnightRegistry.FLOOR.get()))
            level.removeBlock(pos,false);
    }
}
