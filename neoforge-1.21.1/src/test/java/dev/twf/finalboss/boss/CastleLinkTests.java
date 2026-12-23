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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class CastleLinkTests {
    @GameTest(template="arena",batch="castle_mirror")
    public static void wallReflectsOnlyDuringCounter(GameTestHelper h) {
        if(!Boolean.getBoolean("twffinalboss.knightCastle")) { h.succeed(); return; }
        var force=BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("twilightforest","green_force_field"));
        var world=h.getLevel();
        var p=new EncounterTests.Pilot(h);
        var k=KnightRegistry.KNIGHT.get().create(world);
        var deck=h.absolutePos(new BlockPos(10,125,10));
        var feet=Vec3.atBottomCenterOf(deck);
        var room=deck.below(25);
        var arena=new TowerArena(world,feet,10,false);
        arena.landmarks.include("tffcdunr31",BoundingBox.fromCorners(room.offset(-6,-2,-6),room.offset(6,4,6)));
        arena.natural=true;
        var original=new HashMap<BlockPos,BlockState>();
        k.prepare(arena,601);
        p.setPos(feet);
        try {
            h.assertTrue(k.join(p),"Mirror admission");
            k.countdown=0;
            for(int i=0;i<210 && k.recovery==0;i++) { k.tickCount++; k.tick(); Fx.take(p); }
            h.assertTrue(k.recovery==60,"No aerial recovery");
            var glass=room.north(3);
            var cover=room.north().above();
            for(var q:new BlockPos[]{glass,glass.above(),cover}) original.put(q,world.getBlockState(q));
            p.setPos(Vec3.atBottomCenterOf(room));
            k.mirror.tick();
            var box=new AABB(room).inflate(5);
            h.assertTrue(world.getEntitiesOfClass(Sigil.class,box).isEmpty(),"Reflected on air");
            world.setBlock(glass,force.defaultBlockState(),2);
            world.setBlock(glass.above(),force.defaultBlockState(),2);
            k.mirror.tick();
            var targets=world.getEntitiesOfClass(Sigil.class,box);
            h.assertTrue(targets.size()==1 && targets.get(0).facing()>=0,"Missing force-field armour");
            var target=targets.get(0);
            var melee=p.damageSources().playerAttack(p);
            float hp=k.getHealth();
            world.setBlock(cover,Blocks.STONE.defaultBlockState(),2);
            h.assertTrue(!target.hurt(melee,10),"Could strike a hidden mirror");
            world.setBlock(cover,Blocks.AIR.defaultBlockState(),2);
            h.assertTrue(target.hurt(melee,10) && Math.abs(k.getHealth()-hp+EncounterTests.armoured(k,10))<.01,"Melee did not reach rider");
            h.assertTrue(!k.hurt(melee,10) && !target.hurt(melee,10) && Math.abs(k.getHealth()-hp+EncounterTests.armoured(k,10))<.01,
                    "The same swing was charged twice");
            k.recovery=1;
            k.tickCount++; k.tick();
            h.assertTrue(target.isRemoved() && !target.hurt(melee,11),"Panel leaked into next cast");
            k.recovery=20;
            k.mirror.tick();
            h.assertTrue(world.getEntitiesOfClass(Sigil.class,box).size()==1,"Failed to reopen in next window");
            k.beginFinale();
            h.assertTrue(world.getEntitiesOfClass(Sigil.class,box).isEmpty(),"Survival event left a mirror alive");
            com.mojang.logging.LogUtils.getLogger().info("Dungeon mirror shared 10 damage once; cover, recovery expiry and finale passed");
        } finally {
            k.discard(); Fx.take(p);
            original.forEach((pos,state)->world.setBlock(pos,state,2));
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_mirror")
    public static void onlySurvivorsReceiveTheClapper(GameTestHelper h) {
        for(boolean win:new boolean[]{true,false}) {
            var world=h.getLevel();
            var p=new EncounterTests.Pilot(h);
            var k=KnightRegistry.KNIGHT.get().create(world);
            var roof=h.absoluteVec(new Vec3(8.5,108,8.5));
            var arena=new TowerArena(world,roof,10,false);
            arena.natural=true;
            arena.landmarks.include("tffcbelto",BoundingBox.fromCorners(new BlockPos(190,32,88),new BlockPos(210,151,108)));
            k.prepare(arena,0);
            p.setPos(roof);
            try {
                h.assertTrue(k.join(p),"Finale admission");
                k.countdown=0;
                k.rotation.enter(5);
                k.beginFinale();
                int pulses=0,clappers=0,moulds=0;
                for(int i=0;i<640;i++) {
                    if(!win && i==639) p.setHealth(0);
                    k.tickCount++; k.tick();
                    var frame=Fx.take(p);
                    for(var shape:frame.shapes()) {
                        if(shape.kind()==Fx.Kind.CASTLE_TOLL) pulses++;
                        if(shape.kind()==Fx.Kind.CLAPPER) {
                            h.assertTrue(i==639,"Early ceremonial drop");
                            clappers++;
                        }
                        if(shape.kind()==Fx.Kind.RELIC_MOULD) moulds++;
                    }
                    if(i==440) h.assertTrue(k.toll()==2,"First notch lost");
                }
                h.assertTrue(pulses>=800 && clappers==(win?1:0) && moulds==(win?6:0),
                        "Incorrect ending "+win+" "+pulses+"/"+clappers+"/"+moulds);
                h.assertTrue(!p.getPersistentData().getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG).getCompound("twffinalboss:victory").getBoolean("tongue"),"Training should not grant a credit");
            } finally { k.discard(); Fx.take(p); }
        }
        h.succeed();
    }
}
