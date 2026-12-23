package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import dev.twf.finalboss.TwfFinalBoss;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;

import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class CastleVisitTests {
    private static ResourceLocation tf(String path) { return ResourceLocation.fromNamespaceAndPath("twilightforest",path); }
    @GameTest(template="arena")
    public static void aimAndReprise(GameTestHelper h) {
        Vec3 floor=new Vec3(-402.5,-15,80.5), eye=floor.add(0,1.62,0);
        for(int i=0;i<6;i++) {
            Vec3 target=CastleVisit.mould(floor,i);
            h.assertTrue(CastleVisit.target(eye,target.subtract(eye).normalize(),floor,false)==i,
                    "Could not pick mould "+i);
        }
        h.assertTrue(CastleVisit.target(eye,new Vec3(0,1,0),floor,false)==-1,"Miss triggered a mould");
        h.assertTrue(CastleVisit.target(eye.add(10,0,0),new Vec3(-1,0,0),floor,false)==-1,"Unlimited reach");
        h.assertTrue(CastleVisit.target(eye.add(0,0,4),new Vec3(0,0,-1),floor,true)==0,"Missed hanging rope");
        h.assertTrue(CastleVisit.swing(6)>CastleVisit.swing(30) && CastleVisit.swing(18)<0
                && CastleVisit.swing(30)>0 && CastleVisit.swing(42)<0 && CastleVisit.swing(48)==0,
                "The empty bell must swing twice and come to rest");
        var entry=new BoundingBox(0,0,0,8,8,8);
        var branch=new BoundingBox(-10,0,0,-1,8,8);
        var steps=new BoundingBox(9,-6,0,19,3,8);
        var goal=new BoundingBox(17,-15,0,26,-7,8);
        h.assertTrue(CastleVisit.nextRoom(entry,goal,List.of(branch,entry,steps,goal))==steps,
                "Dungeon markers should lead through the connecting stairwell");
        h.assertTrue(CastleVisit.nextRoom(entry,goal,List.of(branch,entry,goal))==null,
                "Dungeon marked a path through solid rock");
        var p=new FakePlayer(h.getLevel(),new GameProfile(UUID.randomUUID(),"FoundryGuest"));
        CastleVisit.moulds(p,floor);
        var frame=Fx.take(p);
        h.assertTrue(frame.shapes().stream().filter(s->s.kind()==Fx.Kind.RELIC_MOULD)
                .map(Fx.Shape::color).distinct().count()==6,"Victory failed to reprise all six moulds");
        CastleVisit.tick(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(p));
        h.assertTrue(Fx.take(p).shapes().isEmpty(),"Projection followed player to the overworld");
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_visit",timeoutTicks=300)
    public static void visitActualCastle(GameTestHelper h) {
        if(!Boolean.getBoolean("twffinalboss.knightCastle")) { h.succeed(); return; }
        var level=h.getLevel().getServer().getLevel(ResourceKey.create(Registries.DIMENSION,tf("twilight_forest")));
        h.assertTrue(level!=null,"Missing Twilight Forest");
        var castle=level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE,tf("final_castle")));
        var place=level.getChunkSource().getGenerator().findNearestMapStructure(level,HolderSet.direct(castle),
                BlockPos.ZERO,100,false);
        h.assertTrue(place!=null,"Missing castle");
        var start=level.getChunkAt(place.getFirst()).getStartForStructure(castle.value());
        h.assertTrue(start!=null && start.isValid(),"Missing castle start");
        int visited=0;
        var exit=start.getPieces().stream()
                .filter(s->tf("tffcdunex").equals(BuiltInRegistries.STRUCTURE_PIECE.getKey(s.getType())))
                .map(s->s.getBoundingBox()).max(java.util.Comparator.comparingInt(BoundingBox::minY)).orElse(null);
        for(var piece:start.getPieces()) {
            var key=BuiltInRegistries.STRUCTURE_PIECE.getKey(piece.getType());
            boolean bell=tf("tffcbelto").equals(key);
            if(!bell && !tf("tffcdunbor").equals(key)) continue;
            Vec3 center=CastleVisit.floor(piece.getBoundingBox(),bell?9:0);
            var structure=ResourceKey.create(Registries.STRUCTURE,tf("final_castle"));
            if(!level.structureManager().getStructureWithPieceAt(BlockPos.containing(center),holder -> holder.is(structure)).isValid()) {
                if(bell || exit==null) continue;
                center=CastleVisit.floor(exit,0);
                com.mojang.logging.LogUtils.getLogger().info("Checking upper dungeon forge mirror at {}",center);
            }
            var p=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"CastleVisitor"));
            p.setPos(center.add(bell?-3:1,0,0));
            p.setYRot(-90);
            p.setXRot(0);
            p.tickCount=24-Math.floorMod(p.getId(),12);
            level.getChunkAt(p.blockPosition());
            var event=new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(p);
            for(int t=0;t<3;t++,p.tickCount++) CastleVisit.tick(event);
            var frame=Fx.take(p);
            var expected=bell?Fx.Kind.HOLLOW_BELL:Fx.Kind.RELIC_MOULD;
            h.assertTrue(frame.shapes().stream().filter(s->s.kind()==expected).count()==(bell?1:6),
                    "Missing "+expected+" projection at "+center);
            p.swinging=true;
            p.swingingArm=InteractionHand.MAIN_HAND;
            p.swingTime=1;
            CastleVisit.tick(event);
            p.swinging=false;
            for(int i=0;i<5;i++) { p.tickCount++; CastleVisit.tick(event); }
            frame=Fx.take(p);
            h.assertTrue(frame.shapes().stream().anyMatch(s->bell?s.kind()==Fx.Kind.HOLLOW_BELL && s.width()!=0:
                    s.kind()==Fx.Kind.SPEARS),"No response to a real-room swing at "+center);
            visited++;
        }
        com.mojang.logging.LogUtils.getLogger().info("Natural final castle exploration checked {} rooms",visited);
        h.succeed();
    }
}
