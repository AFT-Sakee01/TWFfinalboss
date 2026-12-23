package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class KnightNavigationTests {
    private static void sweep(GameTestHelper h,ApocalypseKnight k,Vec3 start) {
        Vec3 end=k.position();
        int n=Math.max(1,(int)Math.ceil(start.distanceTo(end)*16));
        for(int i=1;i<=n;i++) {
            Vec3 feet=start.lerp(end,i/(double)n);
            var body=k.getBoundingBox().move(feet.subtract(end)).deflate(1e-6);
            h.assertFalse(k.level().getBlockCollisions(k,body).iterator().hasNext(),
                    "Rider clipped a block at "+feet+" on route "+start+" to "+end);
        }
    }

    private static void wall(GameTestHelper h,Map<BlockPos,BlockState> saved,BlockPos a,BlockPos b) {
        for(var p:BlockPos.betweenClosed(a,b)) {
            saved.putIfAbsent(p.immutable(),h.getLevel().getBlockState(p));
            h.getLevel().setBlock(p,Blocks.GLASS.defaultBlockState(),2);
        }
    }

    @GameTest(template="arena",batch="castle_air")
    public static void pursuitRequiresProgress(GameTestHelper h) {
        var saved=new HashMap<BlockPos,BlockState>();
        var k=KnightRegistry.KNIGHT.get().create(h.getLevel());
        var p=new EncounterTests.Pilot(h);
        Vec3 center=h.absoluteVec(new Vec3(12.5,90,12.5));
        k.prepare(new TowerArena(h.getLevel(),center,10,false),601);
        BlockPos root=k.blockPosition();
        k.arena.flight.include(BoundingBox.fromCorners(root.offset(-8,-10,-8),root.offset(550,20,8)));
        try {
            h.assertTrue(k.join(p),"No pilot admitted");
            p.setPos(k.position().add(540,0,0));
            for(var b:BlockPos.betweenClosed(root.offset(-2,-1,-2),root.offset(2,4,2))) {
                if(Math.abs(b.getX()-root.getX())==2 || Math.abs(b.getZ()-root.getZ())==2 ||
                        b.getY()==root.getY()-1 || b.getY()==root.getY()+4) wall(h,saved,b,b);
            }
            for(int i=0;i<80;i++,k.tickCount++) {
                h.assertTrue(k.needsApproach(),"Gave up on a fresh route at tick "+i);
                k.closeIn();
            }
            h.assertFalse(k.needsApproach(),"Sealed room stalled the entire rotation");
            h.assertTrue(k.blockPosition().equals(root),"Rider escaped a sealed room");
            saved.forEach((pos,state)->h.getLevel().setBlock(pos,state,2));
            saved.clear();
            k.tickCount+=2;
            int ticks=0;
            while(k.needsApproach() && ticks++<160) {
                k.closeIn();
                k.tickCount++;
            }
            h.assertTrue(ticks>110 && ticks<160 && k.distanceTo(p)<=36,"Long route timed out at "+ticks);
            com.mojang.logging.LogUtils.getLogger().info("Knight sealed pursuit released at 80, 540-block pursuit closed in {} ticks",ticks);
        } finally {
            saved.forEach((pos,state)->h.getLevel().setBlock(pos,state,2));
            k.discard();
            Fx.take(p);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_air")
    public static void mountedWallAndCeiling(GameTestHelper h) {
        var saved=new HashMap<BlockPos,BlockState>();
        var k=KnightRegistry.KNIGHT.get().create(h.getLevel());
        Vec3 center=h.absoluteVec(new Vec3(12.5,90,12.5));
        BlockPos root=BlockPos.containing(center);
        k.prepare(new TowerArena(h.getLevel(),center,10,false),601);
        try {
            Vec3 goal=center.add(0,0,7), start=k.position();
            // A centre ray would miss this block, but the rider's shoulder strikes it.
            wall(h,saved,root.offset(1,3,1),root.offset(1,3,1));
            k.travel(goal,0,false,false);
            sweep(h,k,start);
            h.assertTrue(k.getZ()<center.z,"Ground transition teleported through a high side block");

            k.travel(start,0,false,false);
            wall(h,saved,root.offset(-5,-2,1),root.offset(5,4,1));
            k.pose(goal,goal.add(0,0,1),true);
            sweep(h,k,start);
            h.assertTrue(k.getZ()<center.z,"Fast dive skipped a single-block wall");
            var pursuit=new CastlePursuit();
            for(int i=0;i<15 && k.position().distanceToSqr(goal)>.001;i++) {
                start=k.position();
                pursuit.closeIn(k,goal);
                sweep(h,k,start);
                h.assertTrue(k.position().distanceTo(start)<=4.201,"Unbounded pursuit step");
            }
            h.assertTrue(k.position().distanceToSqr(goal)<.001,"Did not bank around the wall at "+k.position());

            wall(h,saved,root.offset(-4,5,3),root.offset(4,5,11));
            Vec3 high=goal.add(0,12,0);
            for(var target:new Vec3[]{high,goal}) {
                for(int i=0;i<18 && k.position().distanceToSqr(target)>.001;i++) {
                    start=k.position();
                    pursuit.closeIn(k,target);
                    sweep(h,k,start);
                }
                h.assertTrue(k.position().distanceToSqr(target)<.001,"Stuck above or below the roof at "+k.position());
            }
            for(var p:saved.keySet()) h.assertTrue(h.getLevel().getBlockState(p).is(Blocks.GLASS),"Rider broke a wall");
        } finally {
            saved.forEach((p,state)->h.getLevel().setBlock(p,state,2));
            k.discard();
        }
        h.succeed();
    }
}
