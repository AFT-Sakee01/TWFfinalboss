package dev.twf.finalboss.boss;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;

/** A sealed checkpoint keeps the six connections needed to put the original violet field back. */
final class YellowField extends Block {
    static final int COLOR=0xffdc36;
    private static final VoxelShape X=box(7,0,0,9,16,16), Y=box(0,7,0,16,9,16), Z=box(0,0,7,16,16,9);

    YellowField() {
        super(Properties.of().strength(-1,3600000).noLootTable().noOcclusion()
                .lightLevel(state->10).pushReaction(PushReaction.BLOCK));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(SleepingField.FACES).add(AXIS);
    }
    static BlockState at(BlockPos pos,BlockPos roof) {
        Direction.Axis axis=pos.getY()==roof.getY()+TowerArena.HEIGHT-1 ? Direction.Axis.Y :
                Math.abs(pos.getX()-roof.getX())==TowerArena.WALL ? Direction.Axis.X : Direction.Axis.Z;
        return KnightRegistry.YELLOW_FIELD.get().defaultBlockState().setValue(AXIS,axis);
    }
    @Override public VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) {
        return switch(state.getValue(AXIS)) { case X -> X; case Y -> Y; case Z -> Z; };
    }
}
