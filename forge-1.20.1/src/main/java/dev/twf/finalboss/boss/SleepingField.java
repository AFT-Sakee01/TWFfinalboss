package dev.twf.finalboss.boss;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.registries.ForgeRegistries;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/**
 * The open gazebo is still saved in the chunk. Each invisible block records its exact
 * original connections, so an interrupted encounter can be restored by block ticks.
 */
final class SleepingField extends Block {
    private record Tile(ServerLevel level,BlockPos pos) {}
    private static final Set<Tile> ACTIVE=new HashSet<>();
    private static final ResourceLocation VIOLET=ResourceLocation.fromNamespaceAndPath("twilightforest","violet_force_field");
    static final BooleanProperty[] FACES={NORTH,SOUTH,EAST,WEST,UP,DOWN};
    // Do not let the field recalculate its neighbours while a wall is only partially restored.
    private static final int SWAP=Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    SleepingField() {
        super(Properties.of().strength(-1,3600000).noLootTable().noCollission().noOcclusion()
                .pushReaction(PushReaction.BLOCK));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(FACES);
    }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    @Override public VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) {
        return Shapes.empty();
    }
    @Override public void onPlace(BlockState state,Level level,BlockPos pos,BlockState old,boolean moving) {
        if (!level.isClientSide) level.scheduleTick(pos,this,80+level.random.nextInt(40));
    }
    @Override public void tick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random) {
        if(CastleRuin.spent(level,pos)) {
            release(level,pos,null);
            return;
        }
        if (ACTIVE.contains(new Tile(level,pos))) level.scheduleTick(pos,this,100);
        else {
            // This chunk outlived a previous session. Never close the cage on a player.
            var base=TowerArena.gazebo(level,pos);
            var roof=base==null?null:base.below(TowerArena.HEIGHT);
            if (roof!=null && level.hasNearbyAlivePlayer(pos.getX(),pos.getY(),pos.getZ(),32))
                TowerArena.clearGazebo(level,roof);
            restore(level,pos,state,roof!=null && TowerCheckpoints.get(level).contains(roof)?roof:null);
        }
    }
    private static BlockState copy(BlockState from,BlockState to) {
        for (var face:FACES) to=to.setValue(face,from.getValue(face));
        return to;
    }
    static boolean compatible(BlockState state) {
        if(state.is(KnightRegistry.YELLOW_FIELD.get())) return true;
        if (!VIOLET.equals(ForgeRegistries.BLOCKS.getKey(state.getBlock())) || state.hasBlockEntity() ||
                !state.hasProperty(WATERLOGGED) || state.getValue(WATERLOGGED) ||
                state.getProperties().size()!=FACES.length+1) return false;
        for (var face:FACES) if (!state.hasProperty(face)) return false;
        return true;
    }
    static boolean open(ServerLevel level,BlockPos pos) {
        var state=level.getBlockState(pos);
        if (!compatible(state)) return false;
        var open=copy(state,KnightRegistry.SLEEPING_FIELD.get().defaultBlockState());
        if (!level.setBlock(pos,open,SWAP)) return false;
        ACTIVE.add(new Tile(level,pos));
        return true;
    }
    static void release(ServerLevel level,BlockPos pos,BlockPos yellowRoof) {
        ACTIVE.remove(new Tile(level,pos));
        if (!level.hasChunkAt(pos)) return; // Scheduled restoration on next load.
        var state=level.getBlockState(pos);
        if (state.is(KnightRegistry.SLEEPING_FIELD.get())) restore(level,pos,state,yellowRoof);
    }
    private static void restore(ServerLevel level,BlockPos pos,BlockState state,BlockPos yellowRoof) {
        if(CastleRuin.spent(level,pos)) {
            level.setBlock(pos,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),SWAP);
            return;
        }
        if(yellowRoof!=null) {
            if(!level.setBlock(pos,copy(state,YellowField.at(pos,yellowRoof)),SWAP))
                level.scheduleTick(pos,state.getBlock(),100);
            return;
        }
        var field=ForgeRegistries.BLOCKS.getValue(VIOLET);
        if (field!=null && compatible(field.defaultBlockState())
                && level.setBlock(pos,copy(state,field.defaultBlockState()),SWAP)) return;
        level.scheduleTick(pos,state.getBlock(),100);
    }
}
