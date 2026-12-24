package dev.twf.finalboss.boss;

import dev.twf.finalboss.boss.armor.stars.StarCatch;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** The two off-rotation attacks are personal so that two distant pilots never
 * have to reach the same sanctuary. Each leg starts at the new real position. */
final class RareAerial {
    private static final int[] BURSTS={42,82,120,156}, VERDICTS={36,68,99,129,158};
    private static final int MINT=0x56ffce, RED=0xff4d62, VIOLET=0xae76ff;
    private record Lock(Vec3 center,Vec3 goal) {}
    private final Map<UUID,Lock> locks=new HashMap<>();
    private final AerialCast cast;
    private final ApocalypseKnight k;
    private final boolean trial;

    RareAerial(AerialCast cast) {
        this.cast=cast;
        k=cast.boss;
        trial=cast.id==711;
    }

    private Lock aim(ServerPlayer p,int leg) {
        Vec3 center=p.getBoundingBox().getCenter();
        double turn=toRadians(p.getYRot())+PI/2+leg*2.21+(trial?-.75:.65);
        double sign=(leg&1)==0?1:-1;
        for(double distance:new double[]{trial?8.5:7.4,6,4.5,3}) {
            for(double pitch:new double[]{sign*.69,-sign*.69,0,PI/2,-PI/2}) {
                for(int i=0;i<(abs(pitch)>1?1:8);i++) {
                    double angle=turn+i*PI/4;
                    Vec3 delta=new Vec3(cos(angle)*cos(pitch),sin(pitch),sin(angle)*cos(pitch)).scale(distance);
                    if(cast.clearPath(p,delta)) return new Lock(center,center.add(delta));
                }
            }
        }
        return null;
    }
    void tick(int t) {
        int[] ends=trial?VERDICTS:BURSTS;
        int leg=0;
        while(leg<ends.length && t>ends[leg]) leg++;
        if(leg>=ends.length) return;
        int begin=leg==0?0:ends[leg-1]+1;
        int age=t-begin, left=ends[leg]-t;
        if(age==0) {
            locks.clear();
            k.hint("§4✦ §d"+cast.name()+"  "+(leg+1)+"/"+ends.length+(trial?"  §f转向，钻入青球":"  §f穿出双层星幕，远离红球"));
            for(var p:k.team()) k.soundAtEar(p,SoundEvents.BELL_BLOCK,.7f+.15f*leg);
        }
        var targets=k.showing()?List.of(k.targets().get(0)):k.targets();
        for(var p:targets) {
            if(age==0) {
                Lock lock=aim(p,leg);
                if(lock==null) continue;
                locks.put(p.getUUID(),lock);
                k.aim.mark(p,left+1);
                if(k.showing()) k.range.program.flyThrough(p,lock.goal);
            }
            var lock=locks.get(p.getUUID());
            if(lock==null) continue;
            Fx view=k.personalFx(p);
            if(!k.showing()) view.shape(Fx.Kind.SKY_GATE,lock.center,lock.goal,MINT,left);
            if(trial) judge(p,lock,view,leg,age,left);
            else eclipse(p,lock,view,leg,age,left);
            if(left==0) view.burst(trial?lock.goal:lock.center,trial?MINT:RED);
        }
        if(left==5 || left==0) for(var p:k.team())
            k.soundAtEar(p,left==0?SoundEvents.TRIDENT_THUNDER.value():SoundEvents.AMETHYST_BLOCK_CHIME,left==0?1.7f:1.98f);
    }

    // Each new wave starts one step closer. The core still explodes if the
    // player coasts just beyond the spiralling needles and turns back early.
    private void eclipse(ServerPlayer p,Lock lock,Fx view,int leg,int age,int left) {
        int phase=Starfall.end(true,1)-left;
        cast.freeShell(p,lock.center,lock.goal,true,leg,phase,24);
        double radius=min(lock.center.distanceTo(lock.goal)-.65,5.7+leg*.23);
        view.shape(Fx.Kind.SKY_SHELL,lock.center,lock.goal,Starfall.ROSE,64*leg+phase);
        view.shape(Fx.Kind.SKY_SPHERE,lock.center,null,RED,radius);
        Vec3 before=cast.before(p), now=p.getBoundingBox().getCenter();
        if(age>=12 && !cast.struck(p,leg) && Starfall.shell(lock.center,lock.goal,true,leg,phase,
                new Starfall.Pilot(before,now,Starfall.HIT,StarCatch.watch(p,k),cast.group(leg),AerialCast.rate(cast.id))))
            cast.projectile(p,leg,24);
        if(left==0 && now.distanceTo(lock.center)<=radius) cast.hit(p,leg,24);
    }

    // A helix of falling blades surrounds each new route. The radius of the
    // moving crown is always larger than the marked safe zone at impact.
    private void judge(ServerPlayer p,Lock lock,Fx view,int leg,int age,int left) {
        double safe=2.25-leg*.20;
        if(left==0) k.airborne.launch(cast,p,leg,20,age,lock.center,lock.goal);
        Vec3 axis=lock.goal.subtract(lock.center).normalize();
        Vec3 side=Starfall.tangent(axis), up=axis.cross(side);
        double phase=(leg%2==0?1:-1)*.133;
        view.shape(Fx.Kind.SKY_SPHERE,lock.goal,null,MINT,safe);
        view.shape(Fx.Kind.SKY_SPHERE,lock.goal,null,VIOLET,safe+.47*left);
        Vec3 now=p.getBoundingBox().getCenter(), prev=cast.before(p);
        for(int j=0;j<16;j++) {
            double angle=j*PI/8+phase*age;
            Vec3 start=crown(lock.goal,axis,side,up,angle-phase,left+1,j);
            Vec3 end=crown(lock.goal,axis,side,up,angle,left,j);
            view.shape(Fx.Kind.SKY_LANCE,end,end.add(end.subtract(start)),j%2==0?RED:VIOLET,1);
            if(age>=14 && !cast.struck(p,leg)) {
                if(AerialCast.crosses(prev,now,start,end,1.07)) cast.projectile(p,leg,20);
                else {
                    var watch=StarCatch.watch(p,k);
                    if(watch!=null) {
                        watch.sphere(cast.group(leg),j,prev,now,start,end,1.07);
                        watch.line(end,end.subtract(start).scale(AerialCast.rate(cast.id)),now,1.07,left,null);
                    }
                }
            }
        }
        if(left==0 && now.distanceTo(lock.goal)>safe) cast.hit(p,leg,20);
    }
    static Vec3 crown(Vec3 goal,Vec3 axis,Vec3 side,Vec3 up,double angle,int left,int j) {
        double depth=(j%2==0?1:-1)*left*.43;
        return goal.add(axis.scale(depth)).add(Starfall.radial(side,up,angle,3.7+.32*left));
    }
}
