package dev.twf.finalboss.boss;

import dev.twf.finalboss.boss.armor.stars.StarCatch;
import dev.twf.finalboss.boss.armor.stars.StarVolley;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** One draw, up to four separate bearings, one shared damage budget per victim. */
final class ArrowBloom {
    static final double SPEED=1.75;
    static final int ARM=12, LOCK=24, RELEASE=36, LIGHT=0xffc553;
    private final ApocalypseKnight boss;
    private final int r;
    private final List<Fan> fans=new ArrayList<>(4);
    private final StarVolley group=new StarVolley();
    private final Set<UUID> struck=new HashSet<>();

    ArrowBloom(ApocalypseKnight k) { boss=k; r=k.radius(); }
    static int life(int r) { return (int)ceil((2*r+2)*sqrt(2)/SPEED); }
    static int wings(int targets) { return targets==1?4:targets==2?2:1; }
    static Vec3 ray(Vec3 base,int r,int i) {
        double a=i*4.1/max(r,14), u=cos(a),v=sin(a);
        return new Vec3(base.x*u-base.z*v,0,base.x*v+base.z*u);
    }
    private record Fan(ServerPlayer owner,Vec3 at,Vec3 aim) {}

    private Vec3 socket(Vec3 outward) {
        double reach=min(r+.35,16.05/max(.001,min(abs(outward.x),abs(outward.z))));
        return boss.center().add(outward.scale(reach)).add(0,1.1,0);
    }

    private void draw() {
        var order=boss.aim.order();
        int count=min(4,order.size());
        Vec3 origin=boss.origin(), axis=PatternGeometry.direction(boss.center(),origin);
        for(int i=0;i<count;i++) {
            var owner=order.get(i);
            boss.aim.mark(owner,RELEASE-ARM+1);
            double a=(i-(count-1)*.5)*.58;
            Vec3 outward=new Vec3(axis.x*cos(a)-axis.z*sin(a),0,axis.x*sin(a)+axis.z*cos(a));
            Vec3 root=socket(outward);
            // Keep room to sidestep even if a target runs toward the forming crystal.
            if(root.distanceTo(owner.position())<max(8,r*.6)) root=socket(outward.reverse());
            boss.fx().cue(Fx.Cue.BOLT,origin,root,LIGHT,LOCK-ARM);
            fans.add(new Fan(owner,root,null));
        }
    }
    boolean step(int t) {
        if(t==ARM) draw();
        int age=t-RELEASE, life=life(r);
        if(t==LOCK) {
            var present=boss.aim.order();
            fans.removeIf(f->!present.contains(f.owner()));
            fans.replaceAll(f->new Fan(f.owner(),f.at(),boss.aim.predict(f.owner(),8,-.49).add(0,1.1,0)));
        }
        if(t>=LOCK && age<=life && !fans.isEmpty()) {
            if(age==0) boss.sound(boss.origin(),SoundEvents.CROSSBOW_SHOOT,1.06f);
            int wing=wings(fans.size());
            var targets=boss.targets();
            int shot=0;
            for(var fan:fans) {
                Vec3 at=fan.at(), aim=fan.aim(), base=PatternGeometry.direction(at,aim);
                boss.fx().shape(Fx.Kind.FEATHERS,at,aim,(wing<<8)|r,age);
                if(age<0) continue;
                if(age==0) boss.fx().cue(Fx.Cue.DART,at,at.add(base.scale(SPEED*life)),LIGHT,life);
                for(int j=-wing;j<=wing;j++) {
                    Vec3 dir=ray(base,r,j);
                    Vec3 a=at.add(dir.scale(max(0,age-1)*SPEED)), b=at.add(dir.scale(age*SPEED));
                    for(var p:targets) {
                        if(struck.contains(p.getUUID())) continue;
                        var watch=StarCatch.watch(p,boss);
                        if(PatternGeometry.segment(p.position(),a,b)<=.48) {
                            struck.add(p.getUUID());
                            if(watch!=null) watch.hit(group);
                            boss.hurtProjectile(p,12);
                        } else if(watch!=null) watch.flat(group,shot,a,b,.48,life-age);
                    }
                    shot++;
                }
            }
        }
        if(age==life) group.finish();
        return t>=max(KnightOrbit.period(302,r),RELEASE+life+1);
    }
}
