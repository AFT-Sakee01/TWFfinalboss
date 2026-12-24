package dev.twf.finalboss.boss;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.phys.AABB;

import static java.lang.Math.*;

/** Stone piles only settle once a victory is final. Do not add anything to the repair journal. */
final class CastleRubble {
    private CastleRubble() {}
    private static Block bricks(String name) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("twilightforest",name))
                .orElse(Blocks.CRACKED_STONE_BRICKS);
    }
    static int scatter(ServerLevel level,CastleRuin.Site site) {
        if(site.landing==null) return 0;
        var center=site.roof.atY(CastleFracture.floor(site.roof));
        var cracked=bricks("cracked_castle_brick");
        var worn=bricks("worn_castle_brick");
        int count=0;
        // One occupancy query per pile. The whole courtyard adds at most 96 blocks.
        for(int i=0;i<16 && count<96;i++) {
            int h=CastleFracture.hash(center.getX()+19*i,center.getZ()+i);
            int x,z;
            if(i<12) {
                int along=-14+(i%3)*12+(h%5),edge=18+(h>>5)%4;
                x=i<6?along:(i<9?-edge:edge);
                z=i<6?(i<3?-edge:edge):along;
            } else {
                x=(i%2==0?-1:1)*10;
                z=(i<14?-1:1)*11;
            }
            var foot=center.offset(x,1,z);
            if(!level.getEntities(null,new AABB(foot).inflate(1,0,1).expandTowards(0,1,0)).isEmpty()) continue;
            double size=1.55+((h>>14)%6)/10.;
            for(int dx=-1;dx<=1;dx++) for(int dz=-1;dz<=1;dz++) {
                var ground=center.offset(x+dx,0,z+dz);
                int seed=CastleFracture.hash(ground.getX(),ground.getZ());
                double depth=size-hypot(dx,dz)*1.12+(seed%11)*.1-.48;
                if(depth<.34 || !level.hasChunkAt(ground) || site.pending.contains(new ChunkPos(ground).toLong())
                        || (abs(ground.getX()-site.landing.getX())<=4 && abs(ground.getZ()-site.landing.getZ()+1)<=5)
                        || !CastleRuin.material(level.getBlockState(ground))
                        || !level.getBlockState(ground).isFaceSturdy(level,ground,Direction.UP)) continue;
                int layers=min(2,(int)ceil(depth));
                for(int j=1;j<=layers && count<96;j++) {
                    var p=ground.above(j);
                    if(!level.isEmptyBlock(p)) break;
                    var state=(seed%3==j%3?worn:cracked).defaultBlockState();
                    if(j==layers && depth-j<-.55)
                        state=Blocks.STONE_BRICK_SLAB.defaultBlockState();
                    else if(j==layers && seed%3==0)
                        state=Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING,
                                Direction.from2DDataValue(seed%4));
                    if(!level.setBlock(p,state,CastleRuin.FLAGS)) break;
                    count++;
                }
            }
        }
        return count;
    }
}
