package dev.twf.finalboss.boss;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** A single impact owns all of its fronts, even after the attack has handed off to landing. */
final class Aftershock {
    static final int CROSS=4, STAR=6;
    private final ApocalypseKnight boss;
    private final Set<UUID> struck=new HashSet<>();
    private int arms, age, last;
    private Vec3 origin;
    Aftershock(ApocalypseKnight boss) { this.boss=boss; }
    void cross(Vec3 lock) { start(lock,CROSS,3); }
    void star(Vec3 lock) { start(lock,STAR,4); }

    static double speed(int arms) { return arms==CROSS?1.12:.94; }
    static double width(int arms) { return arms==CROSS?.94:1.08; }
    static double distance(int arms,double t) { return speed(arms)*max(0,t); }
    static Vec3 offset(int arms,int i,double time) {
        double radius=distance(arms,time);
        // Three pairs of opposing star crescents wind through a quarter turn as they fly.
        double a=i*(2*PI/arms)+(arms==STAR?PI/6+min(PI*.5,.043*radius):0);
        return new Vec3(cos(a)*radius,0,sin(a)*radius);
    }
    static boolean contact(Vec3 relative,int arms,int lane,int tick) {
        return PatternGeometry.segment(relative,offset(arms,lane,tick-1),offset(arms,lane,tick))<=width(arms);
    }
    private void start(Vec3 lock,int count,double crater) {
        origin=lock;
        arms=count;
        age=0;
        struck.clear();
        // A direct hit consumes the entire impact, including its outgoing waves.
        for(var p:boss.targets()) if(PatternGeometry.distance(lock,p.position())<=crater) struck.add(p.getUUID());
        Vec3 off=lock.subtract(boss.center());
        double reach=count==CROSS?boss.radius()+max(abs(off.x),abs(off.z)):sqrt(2)*boss.radius();
        last=(int)ceil((reach+3)/speed(count));
    }
    boolean active() { return arms!=0; }
    int remaining() { return active()?last-age+1:0; }
    void clear() { arms=0; struck.clear(); origin=null; }
    boolean advance() {
        if(!active()) return false;
        boss.fx().shape(Fx.Kind.AFTERSHOCK,origin,boss.center(),arms<<8|boss.radius(),age);
        if(age==3) boss.sound(origin,SoundEvents.TRIDENT_RIPTIDE_2.value(),arms==CROSS?1.24f:.78f);
        if(age>0) for(var p:boss.targets()) {
            if(struck.contains(p.getUUID()) || boss.siteOf(p)!=0 || !boss.arena.contains(0,p.position())) continue;
            Vec3 rel=p.position().subtract(origin);
            for(int i=0;i<arms;i++) if(contact(rel,arms,i,age)) {
                struck.add(p.getUUID());
                boss.hurtPlayer(p,arms==CROSS?20:24);
                break;
            }
        }
        if(++age<=last) return false;
        clear();
        return true;
    }
}
