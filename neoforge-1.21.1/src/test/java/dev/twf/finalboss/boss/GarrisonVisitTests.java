package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public final class GarrisonVisitTests {
    private static final TicketType<BlockPos> TEST=TicketType.create("garrison_test_room",Comparator.comparingLong(BlockPos::asLong),600);
    private static ResourceLocation id(String path){return ResourceLocation.fromNamespaceAndPath("twilightforest",path);}

    @GameTest(template="arena",batch="garrison_visit",timeoutTicks=600)
    public static void visitorTriggersCastleAmbush(GameTestHelper h){
        if(!Boolean.getBoolean("twffinalboss.knightCastle")){h.succeed();return;}
        var level=h.getLevel().getServer().getLevel(ResourceKey.create(Registries.DIMENSION,id("twilight_forest")));
        var castle=level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE,id("final_castle")));
        var location=level.getChunkSource().getGenerator().findNearestMapStructure(level,HolderSet.direct(castle),
                new BlockPos(4096,0,0),100,false);
        h.assertTrue(location!=null,"No second castle");
        var structure=level.getChunkAt(location.getFirst()).getStartForStructure(castle.value());
        var box=structure.getPieces().stream().filter(piece->id("tffclato").equals(BuiltInRegistries.STRUCTURE_PIECE.getKey(piece.getType())))
                .findFirst().orElseThrow().getBoundingBox();
        BlockPos pad=box.getCenter().atY(box.minY()+1);
        var chunk=new ChunkPos(pad);
        var source=level.getChunkSource();
        source.addRegionTicket(TEST,chunk,4,pad);
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)level.getChunk(chunk.x+x,chunk.z+z).postProcessGeneration();
        h.startSequence().thenWaitUntil(()->h.assertTrue(level.isPositionEntityTicking(pad)
                &&level.areEntitiesLoaded(chunk.toLong()),"Waiting for authored tower room to tick"))
                .thenExecute(()->{
                    try{visit(h,level,pad);}
                    finally {source.removeRegionTicket(TEST,chunk,4,pad);}
                }).thenSucceed();
    }

    private static void visit(GameTestHelper h,ServerLevel level,BlockPos pad){
        var p=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"GateTester"));
        p.setPos(Vec3.atBottomCenterOf(pad.west(2)));p.setOnGround(true);
        p.tickCount=Math.floorMod(-p.getId(),20);
        var rules=level.getGameRules();
        var spawning=rules.getRule(GameRules.RULE_DOMOBSPAWNING);
        var before=spawning.get();
        var tf=new ArrayList<GameRules.BooleanValue>();
        GameRules.visitGameRuleTypes(new GameRules.GameRuleTypeVisitor(){
            @Override public void visitBoolean(GameRules.Key<GameRules.BooleanValue> key,GameRules.Type<GameRules.BooleanValue> type){
                if(key.getId().equals("tfEnforcedProgression"))tf.add(rules.getRule(key));
            }
        });
        h.assertTrue(tf.size()==1,"Progression game rule not registered");
        boolean was=tf.get(0).get();
        var region=new AABB(pad).inflate(8,3,8);
        var mobs=GarrisonKind.SPIDER.type();
        level.addNewPlayer(p);
        try{
            tf.get(0).set(true,level.getServer());
            spawning.set(true,level.getServer());
            h.assertTrue(!GarrisonSpawns.allowed(p),"Troll progress gate allowed unqualified visitor");
            GarrisonSpawns.tick(level);
            h.assertTrue(level.getEntities(mobs,region,m->true).isEmpty(),"Patrol ignored progression");
            tf.get(0).set(false,level.getServer());
            h.assertTrue(GarrisonSpawns.allowed(p),"Survival visitor rejected with progression disabled");
            spawning.set(false,level.getServer());
            GarrisonSpawns.tick(level);
            h.assertTrue(level.getEntities(mobs,region,m->true).isEmpty(),"Patrol ignored doMobSpawning");
            spawning.set(true,level.getServer());
            GarrisonSpawns.tick(level);
            GarrisonSpawns.tick(level);
            var live=level.getEntities(mobs,region,m->m.isAlive()&&!m.suspended());
            h.assertTrue(live.size()==1,"Expected exactly one spider after two real surveys at "+pad+", got "+live.size());
            var spider=live.get(0);
            for(int i=0;i<18;i++)spider.tick();
            h.assertTrue(spider.action()==0,"Ambush skipped entry grace");
            for(int i=0;i<12&&spider.action()==0;i++)spider.tick();
            h.assertTrue(spider.getTarget()==p&&spider.action()==1,"Natural spawn failed to acquire or to cast");
            var site=GarrisonData.get(level).posts.get(spider.site()).site;
            spider.hurt(level.damageSources().playerAttack(p),1000);
            h.assertTrue(!spider.isAlive()&&GarrisonSpawns.spawn(level,site)==0,"Elite respawned immediately");
            var post=GarrisonData.get(level).posts.get(spider.site());
            h.assertTrue(post.dead==1&&post.cleared>=0,"Elite defeat was not recorded");
            LogUtils.getLogger().info("Garrison live visit passed at {}: progression, mobSpawning, automatic spawn, AI lock, first cast, permanent kill",pad);
        }finally{
            spawning.set(before,level.getServer());
            tf.get(0).set(was,level.getServer());
            level.removePlayerImmediately(p,Entity.RemovalReason.DISCARDED);
        }
    }
}
