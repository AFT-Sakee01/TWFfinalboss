package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.twf.finalboss.TwfFinalBoss;
import java.util.*;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class GarrisonSealTests {
    private static ResourceLocation tf(String key){return ResourceLocation.fromNamespaceAndPath("twilightforest",key);}
    private static final class Visitor extends FakePlayer {
        private final PlayerAdvancements progress;
        Visitor(ServerLevel level) {
            super(level,new GameProfile(UUID.randomUUID(),"SealVisitor"));
            var server=level.getServer();
            // NeoForge's dummy tracker returns empty progress on every read. Keep
            // the visitor's earned criteria in memory, without saving a player.
            progress=new FakePlayerAdvancements(server.getFixerUpper(),server.getPlayerList(),
                    server.getAdvancements(),java.nio.file.Path.of("_seal_fixture.json"),this) {
                private final Map<AdvancementHolder,AdvancementProgress> earned=new HashMap<>();
                @Override public AdvancementProgress getOrStartProgress(AdvancementHolder holder) {
                    return earned.computeIfAbsent(holder,key->{
                        var result=new AdvancementProgress();
                        result.update(key.value().requirements());
                        return result;
                    });
                }
            };
            var adv=server.getAdvancements().get(tf("progress_troll"));
            if(adv!=null) {
                var entry=progress.getOrStartProgress(adv);
                for(var id:adv.value().criteria().keySet()) entry.grantProgress(id);
            }
        }
        @Override public PlayerAdvancements getAdvancements() {
            return progress==null ? super.getAdvancements() : progress;
        }
        @Override public void teleportTo(double x,double y,double z) { setPos(x,y,z); }
        void stand(BlockPos pos) { setPos(Vec3.atBottomCenterOf(pos)); setOnGround(true); }
        boolean use(BlockPos pos,Direction face) {
            var hit=new BlockHitResult(Vec3.atCenterOf(pos),face,pos,false);
            var e=new PlayerInteractEvent.RightClickBlock(this,InteractionHand.MAIN_HAND,pos,hit);
            NeoForge.EVENT_BUS.post(e);
            return e.isCanceled();
        }
    }
    @GameTest(template="arena",batch="garrison_seals",timeoutTicks=600)
    public static void naturalFieldPassage(GameTestHelper h) {
        if(!Boolean.getBoolean("twffinalboss.knightCastle")){h.succeed();return;}
        var level=h.getLevel().getServer().getLevel(ResourceKey.create(Registries.DIMENSION,tf("twilight_forest")));
        h.assertTrue(level!=null,"Twilight dimension missing");
        var castle=level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(GarrisonSpawns.CASTLE);
        // Use a different structure from CastleGameTests, whose full fight must
        // keep its own seal state and original roof admission.
        var result=level.getChunkSource().getGenerator().findNearestMapStructure(level,HolderSet.direct(castle),
                new BlockPos(3072,0,3072),100,false);
        h.assertTrue(result!=null,"No separate castle");
        var start=level.getChunkAt(result.getFirst()).getStartForStructure(castle.value());
        h.assertTrue(start!=null && start.isValid(),"Missing seal test start");
        BlockPos roof=null;
        for(var part:start.getPieces()) {
            var id=BuiltInRegistries.STRUCTURE_PIECE.getKey(part.getType());
            var b=part.getBoundingBox();
            if(tf("tffcbogaz").equals(id)) roof=b.getCenter().atY(b.minY());
            if(!tf("tffcmain").equals(id) && !id.getPath().startsWith("tffcdun")) continue;
            // Limit the fixture to the structures players can visit. Broken
            // lower stair blueprints are sometimes thousands of blocks away.
            if(id.getPath().startsWith("tffcdun") && b.minY()<48) continue;
            for(int x=b.minX()>>4;x<=(b.maxX()>>4);x++)for(int z=b.minZ()>>4;z<=(b.maxZ()>>4);z++)
                level.getChunk(x,z).postProcessGeneration();
        }
        var sites=GarrisonSpawns.sites(level,start).stream().filter(s->s.seal()!=0).toList();
        h.assertTrue(roof!=null && GarrisonSpawns.brokenSeals(level,roof)==0,"Nonempty starting seal set");
        LogUtils.getLogger().info("Seal room survey, seed {}, roof {}, cells {}",level.getSeed(),roof,sites);
        var data=GarrisonData.get(level);
        int mask=0;
        for(var s:sites) {
            h.assertTrue((mask&s.seal())==0 && s.castle().equals(roof),"Duplicate seal");
            GarrisonMob old=null;
            if(s.seal()==4 && s.radius()>=3) {
                // Simulate a patrol created by the previous version, before
                // any of the three seal entities existed in the registry.
                var at=s.center().east(2);
                var patrol=new GarrisonSite(roof,at.asLong(),at,1,1,3,s.room(),
                        List.of(GarrisonKind.BEETLE),List.of(at));
                h.assertTrue(GarrisonSpawns.spawn(level,patrol)==1,"Old patrol setup");
                old=data.loaded.get(data.posts.get(patrol.id()).occupants[0]);
            }
            if(s.seal()==2) checkProjection(h,s);
            h.assertTrue(GarrisonSpawns.spawn(level,s)==1 && GarrisonSpawns.spawn(level,s)==0,"Unstable reservation");
            if(old!=null) h.assertTrue(old.suspended(),"Seal fought beside a legacy patrol");
            var post=data.posts.get(s.id());
            var mob=data.loaded.get(post.occupants[0]);
            h.assertTrue(mob!=null && mob.sealed() && !mob.suspended() && mob.isInvulnerable(),"Not dormant");
            h.assertTrue(!mob.hurt(level.damageSources().generic(),40),"Damaged dormant seal");
            var copy=new GarrisonData(data.save(new CompoundTag(),h.getLevel().registryAccess())).posts.get(s.id());
            h.assertTrue(copy.slot(mob.getUUID())==0 && copy.site.projected()==s.projected(),"Lost reservation");
            if(s.seal()==2) {
                var guest=new Visitor(level);
                guest.stand(s.center().east());
                level.addNewPlayer(guest);
                try {
                    h.assertTrue(GarrisonSpawns.wake(mob),"Walk-in did not wake guard");
                    mob.sealed(false);
                } finally {
                    level.removePlayerImmediately(guest,Entity.RemovalReason.DISCARDED);
                }
            }
            passage(h,level,s,mob);
            h.assertTrue(post.awakened && !mob.sealed() && !mob.isInvulnerable(),"Still sealed after entry");
            mob.hurt(level.damageSources().genericKill(),10000);
            mask|=s.seal();
            h.assertTrue(GarrisonSpawns.brokenSeals(level,roof)==mask,"Wrong castle bit after "+s.kinds());
            h.assertTrue(GarrisonSpawns.brokenSeals(level,roof.offset(256,0,0))==0,"Seal leaked to another castle");
            h.assertTrue(new GarrisonData(data.save(new CompoundTag(),h.getLevel().registryAccess())).seals.getOrDefault(roof,0)==mask,
                    "Seal lost during save/load");
            h.assertTrue(GarrisonSpawns.spawn(level,s)==0,"Resurrected a defeated seal");
            if(old!=null) {
                GarrisonSpawns.updatePending(level,data);
                h.assertTrue(!old.suspended() && old.isAlive(),"Original patrol lost");
                old.discard();
            }
            mob.discard();
        }
        h.assertTrue(mask==7,"Missing seal(s), mask="+mask);
        checkOath(h,level,roof);
        LogUtils.getLogger().info("All three seals passed real wall entry/exit, dormant immunity, unique kills, save/load");
        h.succeed();
    }

    private static void checkOath(GameTestHelper h,ServerLevel level,BlockPos roof) {
        for(int x=-2;x<=2;x++) for(int z=-2;z<=2;z++)
            level.getChunk((roof.getX()>>4)+x,(roof.getZ()>>4)+z).postProcessGeneration();
        var lid=roof.above(TowerArena.HEIGHT-1);
        var original=level.getBlockState(lid);
        var arena=TowerArena.onCastle(level,lid.above(),KnightConfig.CASTLE_RADIUS.get());
        h.assertTrue(arena!=null && arena.natural,"Seals blocked the actual roof");
        var k=KnightRegistry.KNIGHT.get().create(level);
        var visitor=new Visitor(level);
        visitor.stand(roof.south(3));
        try {
            k.prepare(arena,0);
            h.assertTrue(k.seals.mask()==7 && k.seals.ready(),"Natural knight missed this castle's three kills");
            h.assertTrue(level.addFreshEntity(k) && k.join(visitor),"Natural battle admission failed");
            k.countdown=0;
            k.rotation.enter(3);
            k.setHealth(k.getMaxHealth()*Rotation.threshold(2));
            k.tickCount++;
            k.tick();
            h.assertTrue(k.cast instanceof OathCast && !k.seals.ready(),"Natural knight skipped oath");
            h.assertTrue(Fx.take(visitor).shapes().stream().filter(s->s.kind()==Fx.Kind.OATH).count()==3,
                    "Natural oath did not summon three riders");
        } finally {
            k.discard();
            Fx.take(visitor);
        }
        h.assertTrue(level.getBlockState(lid)==original && GarrisonSpawns.brokenSeals(level,roof)==7,
                "Cancelling erased seals or changed the field");
        LogUtils.getLogger().info("Natural roof accepted three confirmed seal kills and opened phase 3 with OathCast");
    }

    private static void checkProjection(GameTestHelper h,GarrisonSite s) {
        // Simulate a single-colour blueprint without editing a real wall.
        var room=new GarrisonSeals.Cell(GarrisonKind.BEAST,s.room(),s.center(),s.radius(),0);
        int upper=s.room().minY();
        h.assertTrue(GarrisonSeals.select(List.of(room),List.of(),GarrisonKind.JAILER,false,upper)==null,
                "Wrong native colour");
        var backup=GarrisonSeals.select(List.of(room),List.of(),GarrisonKind.JAILER,true,upper);
        h.assertTrue(backup!=null && GarrisonSite.read(backup.site(s.castle(),s.id(),GarrisonKind.JAILER,true)
                .save()).projected(),"Projection lost on reload");
        h.assertTrue(GarrisonSeals.select(List.of(room),List.of(s),GarrisonKind.JAILER,true,upper)==null,
                "Projection stole an occupied cell");
    }
    private static void passage(GameTestHelper h,ServerLevel level,GarrisonSite site,GarrisonMob mob) {
        var enter=new Visitor(level);
        var leave=new Visitor(level);
        leave.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.IRON_SWORD));
        var b=site.room();
        for(var p:BlockPos.betweenClosed(b.minX()-1,b.minY(),b.minZ()-1,b.maxX()+1,b.minY()+1,b.maxZ()+1)) {
            var d=GarrisonSeals.inward(b,p);
            var color=GarrisonSeals.field(level,p);
            if(d==null || color==null || !site.projected() && site.seal()!=color.seal()) continue;
            BlockPos outside=p.atY(b.minY()).relative(d.getOpposite());
            if(!GarrisonSpawns.clear(level,outside,0,2)) continue;
            enter.stand(outside);
            var target=GarrisonSeals.crossing(level,site,p,enter,mob);
            if(target==null) continue;
            var before=level.getBlockState(p);
            h.assertTrue(GarrisonSpawns.allowed(enter),"Test visitor progression blocked");
            h.assertTrue(enter.use(p.immutable(),d.getOpposite()) && site.contains(enter.blockPosition()),"Entry refused");
            leave.stand(enter.blockPosition());
            h.assertTrue(leave.use(p.immutable(),d) && !site.contains(leave.blockPosition()),"Exit refused");
            h.assertTrue(level.getBlockState(p)==before,"Passage replaced the existing field");
            return;
        }
        h.fail("No passable wall at "+site);
    }
}
