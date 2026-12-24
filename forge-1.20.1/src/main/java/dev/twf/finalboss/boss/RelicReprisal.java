package dev.twf.finalboss.boss;

import dev.twf.finalboss.boss.armor.stars.StarCatch;
import dev.twf.finalboss.boss.armor.stars.StarVolley;

import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.combat.WeaponCombat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.phys.Vec3;

/** A reflected fan belongs to the attacker. Only its five launch paths go over the wire. */
final class RelicReprisal {
    private static final int WINDUP=6, INTERVAL=16;
    private static final int VIOLET=0xcf6bff, WHITE=0xa9f7ff;
    private static final double SPEED=1.6;
    private final Map<UUID,Integer> ready=new HashMap<>();
    private final List<Fan> fans=new ArrayList<>();

    static boolean relic(ServerPlayer player,DamageSource source) {
        // SkillSource survives swapping hands, including bell and delayed secondary attacks.
        if(WeaponCombat.isSkillDamage(source)) return true;
        return source.is(DamageTypes.PLAYER_ATTACK) && source.getDirectEntity()==player
                && TwfFinalBoss.RELICS.stream().anyMatch(item->player.getMainHandItem().is(item.get()));
    }

    void respond(ApocalypseKnight boss,ServerPlayer player) {
        if(boss.tickCount<ready.getOrDefault(player.getUUID(),0)) return;
        ready.put(player.getUUID(),boss.tickCount+INTERVAL);
        Vec3 from=boss.getBoundingBox().getCenter();
        Vec3 aim=player.getBoundingBox().getCenter();
        Fx.of(player).cue(Fx.Cue.SHIELD,from,from,VIOLET,WINDUP);
        fans.add(new Fan(player,from,aim));
    }

    void tick(ApocalypseKnight boss) {
        // Damage can immediately detach a dead player or destroy the encounter.
        if(fans.isEmpty()) return;
        for(var fan:List.copyOf(fans)) {
            if(fan.step(boss)) {
                fans.remove(fan);
            } else if(fan.hit(boss)) {
                fans.remove(fan);
                Fx.of(fan.player).burst(fan.player.getBoundingBox().getCenter(),WHITE);
                boss.hurtProjectile(fan.player,8);
                if(!boss.isAlive() || fans.isEmpty()) return;
            }
        }
    }

    void leave(ServerPlayer p) {
        ready.remove(p.getUUID());
        fans.removeIf(fan->fan.player==p);
    }
    void clear() { ready.clear(); fans.clear(); }

    private static final class Fan {
        final ServerPlayer player;
        final Vec3 origin;
        final StarVolley group=new StarVolley();
        final Vec3[] steps=new Vec3[5];
        final int duration;
        int age=-WINDUP;
        Fan(ServerPlayer player,Vec3 origin,Vec3 aim) {
            this.player=player;
            this.origin=origin;
            Vec3 delta=aim.subtract(origin);
            double distance=delta.length();
            Vec3 axis=distance<.01?new Vec3(0,0,1):delta.normalize();
            Vec3 side=axis.horizontalDistanceSqr()<.001?new Vec3(1,0,0):new Vec3(-axis.z,0,axis.x).normalize();
            double spread=Math.min(.32,2.35/Math.max(1,distance));
            for(int i=0;i<5;i++) steps[i]=axis.add(side.scale((i-2)*spread)).normalize().scale(SPEED);
            duration=(int)Math.ceil((distance+22)/SPEED);
        }

        boolean step(ApocalypseKnight boss) {
            if(!player.isAlive() || player.isRemoved() || player.isSpectator() || player.level()!=boss.level()
                    || !boss.judgement.inBattle(player)) return true;
            if(++age>duration) return true;
            if(age==0) {
                var fx=Fx.of(player);
                for(int i=0;i<5;i++) fx.cue(i==2?Fx.Cue.HEAVY_DART:Fx.Cue.DART,origin,
                        origin.add(steps[i].scale(duration)),i==2?WHITE:VIOLET,duration);
            }
            return false;
        }

        boolean hit(ApocalypseKnight boss) {
            if(age<=0) return false;
            var watch=StarCatch.watch(player,boss);
            var box=player.getBoundingBox().inflate(.23);
            for(int i=0;i<steps.length;i++) {
                Vec3 step=steps[i], a=origin.add(step.scale(age-1)), b=a.add(step);
                if(box.contains(a) || box.clip(a,b).isPresent()) {
                    if(watch!=null) watch.hit(group);
                    group.finish();
                    return true;
                }
                if(watch!=null) {
                    watch.box(group,i,box,a,b);
                    watch.straightBox(box,b,step,duration-age,null);
                }
            }
            if(age==duration) group.finish();
            return false;
        }
    }
}
