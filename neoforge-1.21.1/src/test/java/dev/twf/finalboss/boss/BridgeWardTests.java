package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import java.util.HashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class BridgeWardTests {
    @GameTest(template="arena",batch="castle_air")
    public static void towerWallRequiresExposedStone(GameTestHelper h) {
        if(!Boolean.getBoolean("twffinalboss.knightCastle")) { h.succeed(); return; }
        var brick=BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("twilightforest","blue_castle_rune_brick"));
        h.assertTrue(brick!=null && brick!=Blocks.AIR,"Missing Twilight rune brick");
        var pilot=new EncounterTests.Pilot(h);
        Vec3 start=h.absoluteVec(new Vec3(12.5,118,12.5));
        pilot.setPos(start);
        var arena=new TowerArena(h.getLevel(),start,10,false);
        arena.natural=true;
        BlockPos face=BlockPos.containing(pilot.getEyePosition()).east(7), screen=face.west(2);
        arena.landmarks.include("tffcbelto",BoundingBox.fromCorners(face.offset(0,-10,-6),face.offset(12,10,6)));
        var k=KnightRegistry.KNIGHT.get().create(h.getLevel());
        k.prepare(arena,606);
        var stoneWas=h.getLevel().getBlockState(face);
        var screenWas=h.getLevel().getBlockState(screen);
        try {
            h.assertTrue(k.join(pilot),"Tower pilot admission");
            var cast=new AerialCast(k,606);
            k.cast=cast;
            var ward=new BridgeWard(cast);
            h.getLevel().setBlock(face,brick.defaultBlockState(),2);
            h.getLevel().setBlock(screen,Blocks.GLASS.defaultBlockState(),2);
            h.assertFalse(ward.light(0,pilot),"Lit a buried tower rune");
            h.getLevel().setBlock(screen,Blocks.AIR.defaultBlockState(),2);
            pilot.setPos(start.add(0,32,0));
            h.assertFalse(ward.light(0,pilot),"High flight lit a remote tower");
            pilot.setPos(start);
            h.assertTrue(ward.light(1,pilot),"Visible rune face stayed dark");
            var hit=HunterSalvo.collision(k,pilot.getEyePosition(),Vec3.atCenterOf(face));
            h.assertTrue(hit!=null && hit.getBlockPos().equals(face),"Missed physical rune face");
            ward.catchBolt(0,hit,pilot);
            h.assertFalse(ward.charged(),"Different wave discharged the rune");
            ward.catchBolt(1,hit,pilot);
            h.assertTrue(ward.charged(),"No tower counter");
            var late=new BridgeWard(cast);
            h.assertTrue(late.light(2,pilot),"Tower did not relight");
            cast.t=AerialCast.duration(606);
            late.catchBolt(2,hit,pilot);
            h.assertFalse(late.charged(),"Outbound missile interrupted the return");
        } finally {
            h.getLevel().setBlock(screen,screenWas,2);
            h.getLevel().setBlock(face,stoneWas,2);
            k.discard();
            Fx.take(pilot);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_air")
    public static void lockedMissilesOnTheBridge(GameTestHelper h) {
        if(!Boolean.getBoolean("twffinalboss.knightCastle")) { h.succeed(); return; }
        var brick=BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("twilightforest","castle_brick"));
        h.assertTrue(brick!=null && brick!=Blocks.AIR,"Missing Twilight castle brick");
        BlockPos center=h.absolutePos(new BlockPos(12,120,12));
        var backup=new HashMap<BlockPos,BlockState>();
        try {
            // Same seven-wide section and two masonry layers as Twilight's bridges.
            for(int x=-12;x<=12;x++) for(int z=-3;z<=3;z++) for(int y=-2;y<=(Math.abs(z)==3?0:-1);y++) {
                BlockPos pos=center.offset(x,y,z);
                backup.put(pos,h.getLevel().getBlockState(pos));
                h.getLevel().setBlock(pos,brick.defaultBlockState(),2);
            }
            for(int id:new int[]{606,706}) {
                route(h,id,center,true);
                route(h,id,center,false);
            }
            for(var pos:backup.keySet()) h.assertTrue(h.getLevel().getBlockState(pos).is(brick),"Damaged bridge");
        } finally { backup.forEach((p,state)->h.getLevel().setBlock(p,state,2)); }
        h.succeed();
    }

    private static void route(GameTestHelper h,int id,BlockPos center,boolean marked) {
        var pilot=new EncounterTests.Pilot(h);
        Vec3 deck=Vec3.atBottomCenterOf(center);
        var arena=new TowerArena(h.getLevel(),deck.add(0,3,0),10,false);
        arena.natural=true;
        if(marked) arena.landmarks.include("tffcbri",BoundingBox.fromCorners(center.offset(-12,-2,-3),center.offset(12,3,3)));
        var k=KnightRegistry.KNIGHT.get().create(h.getLevel());
        k.prepare(arena,id);
        pilot.setPos(arena.sites[0]);
        int cold=0,red=0,launched=0,caught=0,breaks=0;
        try {
            h.assertTrue(k.join(pilot),"Bridge pilot admission");
            k.countdown=0;
            for(int i=0;i<320;i++) {
                if(i==2) pilot.setPos(deck.add(0,-4.5,0));
                k.tickCount++;
                k.tick();
                var frame=Fx.take(pilot);
                int previousCold=cold, previousCaught=caught;
                for(var s:frame.shapes()) if(s.kind()==Fx.Kind.HUNTER) {
                    if(s.width()==1) launched++;
                    int bit=1<<(s.color()>>>24);
                    if(s.width()<0) red|=bit;
                    if((s.color()&0xffffff)==HunterSalvo.SPENT) cold|=bit;
                } else if(s.kind()==Fx.Kind.BURST && s.color()==0xbef4ff) {
                    caught++;
                }
                if(caught!=previousCaught)
                    h.assertTrue((cold&~previousCold&red)!=0,"Counter without a locked impact");
                h.assertTrue(frame.shapes().size()<Fx.MAX_SHAPES,"Overflow on bridge");
                if(k.broken()) { breaks++; break; }
                if(k.recovery>0) break;
            }
            String label="Hunter "+id+" bridge "+marked+" red "+red+" spent "+cold+" catches "+caught;
            com.mojang.logging.LogUtils.getLogger().info("{} launched {} recovery {} landing {}",label,launched,k.recovery,k.position());
            h.assertTrue(launched==(id==606?6:12) && k.cast==null && (cold&red)!=0,label+" skipped a wave");
            h.assertTrue(caught==(marked?1:0) && breaks==caught && k.recovery==(marked?80:60),label+" break count or timer");
            if(marked) h.assertTrue(Math.abs(k.getY()-deck.y)<.02 && k.position().distanceToSqr(deck)<12 &&
                    KnightNavigation.clear(k,k.position(),k.position(),false),label+" unsafe landing "+k.position());
        } finally { k.discard(); Fx.take(pilot); }
    }
}
