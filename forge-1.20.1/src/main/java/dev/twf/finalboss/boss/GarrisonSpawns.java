package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Castle-only encounters. No biome spawn table, block edits or chunk tickets. */
@Mod.EventBusSubscriber(modid=TwfFinalBoss.ID)
final class GarrisonSpawns {
    private static ResourceLocation tf(String path) { return ResourceLocation.fromNamespaceAndPath("twilightforest",path); }
    private static final ResourceLocation DIMENSION=tf("twilight_forest"), PROGRESS=tf("progress_troll");
    static final ResourceKey<Structure> CASTLE=ResourceKey.create(Registries.STRUCTURE,tf("final_castle"));
    private GarrisonSpawns() {}

    // Resolve the registered key after mod construction, without a classpath
    // dependency on Twilight Forest or recreating the rules NBT for each mob.
    private static final class Progression implements GameRules.GameRuleTypeVisitor {
        static final Progression INSTANCE=new Progression();
        GameRules.Key<GameRules.BooleanValue> rule;
        Progression() { GameRules.visitGameRuleTypes(this); }
        @Override public void visitBoolean(GameRules.Key<GameRules.BooleanValue> key,GameRules.Type<GameRules.BooleanValue> type) {
            if(key.getId().equals("tfEnforcedProgression")) rule=key;
        }
    }
    static boolean twilight(ServerLevel level) { return level.dimension().location().equals(DIMENSION); }

    static int brokenSeals(ServerLevel level,BlockPos castle) {
        return twilight(level) && castle!=null ? GarrisonData.get(level).seals.getOrDefault(castle,0) : 0;
    }
    static boolean wake(GarrisonMob mob) { return GarrisonSeals.wake(mob); }

    static boolean allowed(ServerPlayer p) {
        ServerLevel level=p.serverLevel();
        if(!p.isAlive() || p.isRemoved() || p.isCreative() || p.isSpectator() || TowerEvents.inFight(p)
                || level.getDifficulty()==Difficulty.PEACEFUL) return false;
        if(!twilight(level)) return true;
        var rule=Progression.INSTANCE.rule;
        if(rule==null || !level.getGameRules().getBoolean(rule)) return true;
        var progress=level.getServer().getAdvancements().getAdvancement(PROGRESS);
        return progress!=null && p.getAdvancements()!=null && p.getAdvancements().getOrStartProgress(progress).isDone();
    }

    static boolean inRoom(GarrisonMob mob,ServerPlayer player) {
        if(mob.castle()==null) return true;
        if(mob.suspended() || mob.sealed() || player.level()!=mob.level()) return false;
        var data=GarrisonData.get(player.serverLevel());
        var post=data.posts.get(mob.site());
        if(post==null || post.waiting || !post.site.contains(player.blockPosition())) return false;
        if(mob.kind().elite()) return true;
        long first=0;
        boolean one=false;
        for(var other:data.loaded.values()) {
            if(other.site()==mob.site() || other.getTarget()==null || other.suspended() || !other.isAlive()
                    || !mob.castle().equals(other.castle()) || other.distanceToSqr(player)>24*24) continue;
            if(other.kind().elite()) {
                var elite=data.posts.get(other.site());
                if(elite!=null && elite.site.room().inflatedBy(3).isInside(player.blockPosition())) return false;
            } else if(one && other.site()!=first) return false;
            else { first=other.site(); one=true; }
        }
        return true;
    }

    static List<GarrisonSite> sites(ServerLevel level,StructureStart start) {
        if(!twilight(level) || !start.isValid() ||
                start.getStructure()!=level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(CASTLE))
            return List.of();
        return new GarrisonSites(level,start,null).survey();
    }
    static boolean clear(ServerLevel level,BlockPos feet,int radius,int height) {
        return GarrisonSites.clear(level,feet,radius,radius,height);
    }

    // The first survey fixes the site. Reopening the same castle from a
    // different chunk must not move a survivor or change the troop composition.
    static int spawn(ServerLevel level,GarrisonSite candidate) {
        if(!twilight(level) || level.getDifficulty()==Difficulty.PEACEFUL || TowerEvents.castleClosed(level,candidate.castle())) return 0;
        var data=GarrisonData.get(level);
        if(data.knights.containsValue(candidate.castle())) return 0;
        var post=data.posts.get(candidate.id());
        if(post==null) {
            for(var existing:data.posts.values())
                if(existing.site.castle().equals(candidate.castle()) && existing.site.room().intersects(candidate.room())
                        && !(candidate.seal()!=0 && !existing.site.elite()))
                    return 0;
            post=new GarrisonData.Post(candidate);
        }
        var site=post.site;
        if(post.waiting || post.cleared>=0 && (!post.vacated || site.elite())) return 0;
        if(post.cleared>=0) {
            if(level.players().stream().noneMatch(p->site.contains(p.blockPosition()) && allowed(p))) return 0;
        } else if(!post.available(0) && (post.occupants.length==1 || !post.available(1))) return 0;
        if(!GarrisonSites.clear(level,site.center(),site.rx(),site.rz(),site.height())) return 0;
        for(var pos:site.homes()) {
            for(var player:level.players()) {
                if(!player.isSpectator() && pos.closerToCenterThan(player.position(),2.5)) return 0;
                BlockPos respawn=player.getRespawnPosition();
                if(respawn!=null && player.getRespawnDimension().equals(level.dimension()) && respawn.closerThan(pos,4))
                    return 0;
            }
        }
        if(post.cleared>=0) {
            post.dead=0;
            post.cleared=-1;
            post.vacated=false;
            data.setDirty();
        }
        data.posts.put(site.id(),post);
        int added=0;
        for(int i=0;i<post.occupants.length;i++) {
            if(!post.available(i)) continue;
            BlockPos home=site.homes().get(i);
            var mob=site.kinds().get(i).type().create(level);
            if(mob==null) continue;
            mob.moveTo(home.getX()+.5,home.getY(),home.getZ()+.5,level.random.nextFloat()*360,0);
            if(!level.noCollision(mob)) continue;
            mob.bind(site.castle(),home,site.id());
            mob.projected(site.projected());
            if(site.seal()!=0) mob.sealed(!post.awakened);
            post.occupants[i]=mob.getUUID();
            if(level.addFreshEntity(mob)) {
                data.setDirty();
                added++;
            } else {
                post.occupants[i]=null;
                data.loaded.remove(mob.getUUID());
            }
        }
        if(added>0 && site.seal()!=0) {
            // Old worlds can already contain an ordinary patrol in the sole
            // eligible cell. Keep its UUIDs and health while the seal is intact.
            for(var old:data.posts.values()) {
                if(old.site.elite() || !old.site.castle().equals(site.castle())
                        || !old.site.room().intersects(site.room())) continue;
                old.waiting=true;
                data.pending.add(old.site.id());
                for(UUID id:old.occupants) {
                    var other=data.loaded.get(id);
                    if(other!=null) other.suspend(true);
                }
            }
        }
        return added;
    }

    static void killed(GarrisonMob mob) {
        if(mob.castle()==null || mob.suspended() || mob.sealed() || !(mob.level() instanceof ServerLevel level)) return;
        var data=GarrisonData.get(level);
        var post=data.posts.get(mob.site());
        if(post==null || post.waiting) return;
        int slot=post.slot(mob.getUUID());
        if(slot<0) return;
        post.occupants[slot]=null;
        post.dead|=1<<slot;
        if(post.dead==(1<<post.occupants.length)-1) {
            post.cleared=level.getGameTime();
            if(!post.site.elite()) data.pending.add(mob.site());
            if(post.site.seal()!=0) {
                data.seals.merge(post.site.castle(),post.site.seal(),(a,b)->a|b);
                SealRewards.broken(mob);
            }
        }
        data.setDirty();
    }

    private static boolean hostile(Mob mob) {
        if(mob instanceof ApocalypseKnight || mob instanceof OwnableEntity pet && pet.getOwnerUUID()!=null) return false;
        return mob instanceof Enemy || mob.getType().getCategory()==MobCategory.MONSTER;
    }

    // Only at the beginning and end of the collapse. Section queries never load chunks.
    // Discard releases a living guard's slot on a wipe without counting a kill or a seal.
    static void clearEnemies(ServerLevel level,CastleRuin.Site site) {
        int guards=0,others=0;
        for(var guard:List.copyOf(GarrisonData.get(level).loaded.values())) {
            if(!site.roof.equals(guard.castle()) || guard.isRemoved()) continue;
            guard.discard();
            guards++;
        }
        var area=new AABB(site.minX,level.getMinBuildHeight(),site.minZ,
                site.maxX+1,level.getMaxBuildHeight(),site.maxZ+1);
        for(var mob:level.getEntitiesOfClass(Mob.class,area,GarrisonSpawns::hostile)) {
            if(mob instanceof GarrisonMob guard && guard.castle()!=null && !site.roof.equals(guard.castle())) continue;
            if(!site.inStructure(mob.blockPosition())) continue;
            mob.discard();
            others++;
        }
        if(guards+others>0) com.mojang.logging.LogUtils.getLogger().info(
                "Castle clearance at {}: {} guards and {} other hostiles discarded",site.roof,guards,others);
    }

    // A destroyed castle no longer owns encounter slots. Discard rather than
    // kill its suspended garrison, which must not award extra seal rewards.
    static void retire(ServerLevel level,BlockPos castle) {
        var data=GarrisonData.get(level);
        for(var mob:List.copyOf(data.loaded.values())) if(castle.equals(mob.castle())) mob.discard();
        data.posts.values().removeIf(post->{
            if(!castle.equals(post.site.castle())) return false;
            data.pending.remove(post.site.id());
            return true;
        });
        data.inspected.remove(castle);
        data.seals.remove(castle);
        data.surveys.values().removeIf(s->s.sites().stream().anyMatch(site->castle.equals(site.castle())));
        data.setDirty();
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void join(EntityJoinLevelEvent event) {
        if(!(event.getLevel() instanceof ServerLevel level) || !twilight(level)) return;
        if(event.getEntity() instanceof ApocalypseKnight k) {
            BlockPos castle=k.arena==null?k.blockPosition():BlockPos.containing(k.arena.sites[0]);
            if(TowerEvents.castleClosed(level,castle)) { event.setCanceled(true); return; }
            if(k.arena==null || !k.arena.natural) return;
            var data=GarrisonData.get(level);
            data.knights.put(k.getUUID(),castle);
            for(var post:data.posts.values()) if(post.site.castle().equals(castle) && post.cleared<0) {
                post.waiting=true;
                data.pending.add(post.site.id());
                data.setDirty();
            }
            for(var mob:data.loaded.values()) if(castle.equals(mob.castle())) mob.suspend(true);
        } else if(event.getEntity() instanceof GarrisonMob mob && mob.castle()!=null) {
            var data=GarrisonData.get(level);
            var post=data.posts.get(mob.site());
            if(CastleRuin.get(level).disbanded(mob.castle())) {
                if(post!=null) releaseSlot(data,mob);
                event.setCanceled(true);
                return;
            }
            // A stale chunk from before a victory cannot resurrect its occupant.
            if(post!=null && post.slot(mob.getUUID())<0) { event.setCanceled(true); return; }
            data.loaded.put(mob.getUUID(),mob);
            mob.suspend(data.knights.containsValue(mob.castle()) || post!=null && post.waiting);
        } else if(event.getEntity() instanceof Mob mob && hostile(mob)
                && CastleRuin.get(level).barred(mob.blockPosition())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event) {
        if(!(event.getLevel() instanceof ServerLevel level) || !twilight(level)) return;
        if(event.getEntity() instanceof ApocalypseKnight k) GarrisonData.get(level).knights.remove(k.getUUID());
        else if(event.getEntity() instanceof GarrisonMob mob && mob.castle()!=null) {
            var data=GarrisonData.get(level);
            data.loaded.remove(mob.getUUID());
            var reason=mob.getRemovalReason();
            if(reason==null || !reason.shouldDestroy()) return;
            // Peaceful despawns and discard() release a slot without rewarding
            // a kill. An unloaded entity still owns its slot in the saved data.
            releaseSlot(data,mob);
        }
    }

    private static void releaseSlot(GarrisonData data,GarrisonMob mob) {
        var post=data.posts.get(mob.site());
        int slot=post==null ? -1 : post.slot(mob.getUUID());
        if(slot>=0) { post.occupants[slot]=null; data.setDirty(); }
    }

    static void updatePending(ServerLevel level,GarrisonData data) {
        var it=data.pending.iterator();
        while(it.hasNext()) {
            var post=data.posts.get(it.next());
            var site=post.site;
            if(data.knights.containsValue(site.castle()) || CastleRuin.repairing(level,site.castle())) continue;
            if(post.waiting) {
                if(!site.elite() && data.posts.values().stream().anyMatch(s->s.site.seal()!=0 && s.cleared<0
                        && s.site.castle().equals(site.castle()) && s.site.room().intersects(site.room()))) continue;
                if(level.players().stream().anyMatch(p->!p.isSpectator() && site.contains(p.blockPosition()))) continue;
                post.waiting=false;
                for(UUID id:post.occupants) {
                    var mob=data.loaded.get(id);
                    if(mob!=null) mob.suspend(false);
                }
                data.setDirty();
            }
            if(post.cleared>=0 && !site.elite()) {
                if(level.getGameTime()-post.cleared<24000 || level.players().stream()
                        .anyMatch(p->site.center().closerToCenterThan(p.position(),32))) continue;
                post.vacated=true;
                data.setDirty();
            }
            it.remove();
        }
    }

    static void tick(ServerLevel level) {
        if(!twilight(level)) return;
        var data=GarrisonData.get(level);
        long now=level.getGameTime();
        if(!data.pending.isEmpty() && now%10==0) updatePending(level,data);
        if(now%100==0) data.surveys.values().removeIf(s->s.expires()<=now);
        if(!level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) return;
        for(var p:level.players()) {
            if((p.tickCount+p.getId())%40==5 && !TowerEvents.inFight(p)) GarrisonSeals.hint(p,data);
            if((p.tickCount+p.getId())%20!=0 || !allowed(p) || !p.onGround() || p.onClimbable()) continue;
            var pos=p.blockPosition();
            if(TowerEvents.castleClosed(level,pos)) continue;
            // Players in the same chunk section share a short-lived survey,
            // never a chunk reference. Spawn revalidates the entire footprint.
            var section=SectionPos.of(pos);
            var survey=data.surveys.get(section.asLong());
            if(survey==null || survey.expires()<=now) {
                var start=level.structureManager().getStructureWithPieceAt(pos,CASTLE);
                if(!start.isValid()) continue;
                survey=new GarrisonData.Survey(now+100,new GarrisonSites(level,start,section.center()).survey());
                data.surveys.put(section.asLong(),survey);
            }
            for(var site:survey.sites()) {
                if(!site.center().closerToCenterThan(p.position(),25) ||
                        !level.isPositionEntityTicking(site.center())) continue;
                spawn(level,site);
            }
        }
    }
}
