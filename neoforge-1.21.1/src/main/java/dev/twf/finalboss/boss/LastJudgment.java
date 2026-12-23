package dev.twf.finalboss.boss;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;

import static java.lang.Math.*;

/** The lethal blow has landed. Survival starts only when the shield reaches the roof. */
final class LastJudgment {
    static final int RETURN=40, DURATION=LastSky.END;
    static final int COOLDOWN=14;
    static int protection(int tick) { return tick>=400?9:COOLDOWN; }
    private static final int[] TINT={0x79ecff,0xbf87ff,0xffbc53};
    private final ApocalypseKnight k;
    private final Vec3 launch, roof, crown, low, high;
    private final AABB field;
    private final Map<UUID,LastPatrol> patrols=new HashMap<>();
    private final Map<UUID,Vec3> previous=new HashMap<>();
    private final Map<UUID,Integer> safeUntil=new HashMap<>();
    private final Map<UUID,LastPursuit> pursuit=new HashMap<>();
    private final Map<UUID,LastChorus> voices=new HashMap<>();
    int age=-RETURN;

    LastJudgment(ApocalypseKnight knight) {
        k=knight;
        launch=k.position();
        roof=k.center();
        crown=roof.add(0,2,0);
        AABB bounds=k.arena.flight.bounds();
        low=new Vec3(bounds.minX,bounds.minY,bounds.minZ);
        high=new Vec3(bounds.maxX,bounds.maxY,bounds.maxZ);
        field=bounds.move(crown.reverse());
    }
    private static double ease(double t) { return t*t*(3-2*t); }
    private static Vec3 body(ServerPlayer p) { return p.getBoundingBox().getCenter(); }
    void depart(ServerPlayer p) {
        UUID id=p.getUUID();
        previous.remove(id);
        safeUntil.remove(id);
        voices.remove(id);
        patrols.remove(id);
        pursuit.remove(id);
    }
    private void recall() {
        double u=(age+RETURN+1.)/RETURN;
        Vec3 destination=launch.lerp(roof,ease(u));
        double arc=sin(u*PI);
        Vec3 feet=age==-1?roof:k.arena.flight.clamp(destination.add(arc*4,arc*18,0),0);
        if(launch.subtract(roof).horizontalDistanceSqr()>36*36) {
            // Remote riders rise clear of the outer towers before crossing
            // back. Spend the last six ticks descending over the open roof.
            double height=max(launch.y,min(k.arena.flight.maxY()-4,roof.y+54));
            Vec3 high=new Vec3(launch.x,height,launch.z), over=new Vec3(roof.x,height,roof.z);
            int t=age+RETURN+1;
            feet=t<=10?launch.lerp(high,ease(t/10.)):t<=34?high.lerp(over,ease((t-10)/24.)):
                    over.lerp(roof,ease((t-34)/6.));
        }
        Vec3 before=k.position().add(0,2,0);
        k.pose(feet,roof.add(0,0,4),age< -1);
        Vec3 chest=k.position().add(0,2,0);
        k.fx().shape(Fx.Kind.LAST_STAND,chest,null,0,age);
        if(age==-RETURN) k.fx().cue(Fx.Cue.RIFT,before,crown,TINT[1],RETURN);
        if(age%3==0) k.fx().cue(Fx.Cue.BOLT,before,chest,TINT[0],4);
        if(age==-1) {
            k.fx().crash(before,roof,TINT[0],36);
            k.sound(roof,SoundEvents.GENERIC_EXPLODE.value(),.64f);
        }
    }

    void step() {
        if(age<0) { recall(); age++; return; }
        var team=k.team();
        boolean hard=age>=400;
        int color=hard?0xff713a:TINT[age/200];
        k.fx().shape(Fx.Kind.LAST_STAND,crown,null,color,age);
        k.fx().shape(Fx.Kind.LAST_FIELD,low,high,0,0);
        LastChorus.Beat beat=LastChorus.at(age);
        int t=age-beat.start();
        if(t==0) {
            voices.clear();
            if(age==400) {
                k.fx().crash(crown.add(0,32,0),crown,0xff7925,42);
                k.fx().cue(Fx.Cue.SOLAR,crown,crown.add(0,48,0),0xffab36,28);
            }
            for(var p:team) {
                Vec3 lock=body(p);
                if(p.getY()>=roof.y) k.hint(p,lock.subtract(crown).horizontalDistanceSqr()<42*42?
                        "§c星流外射  ·  远离骑士，沿外圈切向飞行！":beat.hint());
                Vec3 motion=lock.subtract(previous.getOrDefault(p.getUUID(),lock));
                voices.put(p.getUUID(),new LastChorus(k,p,crown,beat,motion));
                if(age<=400) k.soundAtEar(p,hard?SoundEvents.END_PORTAL_SPAWN:
                        SoundEvents.RESPAWN_ANCHOR_CHARGE,hard?.59f:.75f+age*.002f);
            }
        }
        if(age%(hard?21:32)==3) k.sound(crown,SoundEvents.TRIDENT_THROW.value(),hard?1.51f:1.14f);
        if(LastLoom.fire(0,age)) k.sound(crown.add(LastLoom.node(0,age)),SoundEvents.AMETHYST_BLOCK_CHIME,hard?1.62f:1.15f);
        double charge=LastPatrol.arming(age);
        if(abs(charge)==1) for(var p:team)
            k.soundAtEar(p,charge>0?SoundEvents.TRIDENT_THROW.value():SoundEvents.FIREWORK_ROCKET_LAUNCH,
                    charge>0?1.77f:.77f);
        if(hard && age%20==0)
            for(var p:team) CastleToll.chime(k,p,(age-400)/180.,1.72f-(DURATION-age)*.004f);

        for(var p:team) {
            if(!p.isAlive()) continue;
            Vec3 to=body(p), from=previous.put(p.getUUID(),to);
            if(from==null || from.distanceToSqr(to)>144) from=to;
            // Every attack advances even while this player is immune. Only the
            // strongest simultaneous contact may be charged for a single tick.
            var chorus=voices.get(p.getUUID());
            int damage=chorus==null?0:chorus.step(t,from,to);
            var arrows=pursuit.computeIfAbsent(p.getUUID(),id->new LastPursuit(crown));
            damage=max(damage,arrows.step(k.personalFx(p),from,to,age));
            var patrol=patrols.computeIfAbsent(p.getUUID(),id->new LastPatrol(crown));
            damage=max(damage,patrol.step(k.personalFx(p),from,to,age));
            if(safeUntil.getOrDefault(p.getUUID(),0)>age) continue;
            // Neither the optional opening nor the background's brief grace
            // period blocks physical crystals. No proximity or speed checks deal damage.
            Vec3 a=from.subtract(crown), b=to.subtract(crown);
            if(LastSalvo.hit(a,b,age,field) || LastLoom.hit(a,b,age))
                damage=max(damage,hard?20:16);
            if(damage==0 && (chorus==null || !chorus.sheltered(to,t)) && LastSky.hit(from,to,crown,age))
                damage=hard?10:6;
            if(damage==0) continue;
            safeUntil.put(p.getUUID(),age+protection(age));
            k.hurtPlayer(p,damage);
            k.personalFx(p).burst(to,color);
        }
        age++;
    }
}
