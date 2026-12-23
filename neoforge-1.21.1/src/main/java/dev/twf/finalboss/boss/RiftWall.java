package dev.twf.finalboss.boss;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** The two sweeps shear through the lock from opposite sides. The third
 * whip in phase five hooks back under them, away from the green exit. */
final class RiftWall {
    static final int GOLD=0xffbd54, ROSE=0xff508d, MINT=0x53ffd5;
    static final double HIT=1.31;
    private static final Vec3 UP=new Vec3(0,1,0);
    private final AerialCast cast;
    private final boolean enhanced;
    private final Map<UUID,Whips> gates=new HashMap<>();

    RiftWall(AerialCast cast,boolean enhanced) {
        this.cast=cast;
        this.enhanced=enhanced;
    }
    static int period(boolean enhanced) { return enhanced?52:64; }
    static int warning(boolean enhanced) { return enhanced?18:24; }
    static int crossing(boolean enhanced) { return enhanced?35:44; }

    static final class Plane {
        final Vec3 side,up,normal;
        final double speed;
        final int cross,wind,wave;
        final boolean enhanced;
        Plane(boolean enhanced,int wave) {
            this.enhanced=enhanced;
            this.wave=wave;
            side=switch(wave) {
                case 0 -> new Vec3(1,0,0);
                case 1 -> new Vec3(0,0,1);
                default -> new Vec3(-1,0,-1).normalize();
            };
            double tilt=wave==0?.20:wave==1?-.27:.39;
            normal=side.cross(UP).scale(cos(tilt)).add(UP.scale(sin(tilt)));
            up=normal.cross(side);
            wind=warning(enhanced);
            cross=crossing(enhanced);
            speed=enhanced?3.8:3.3;
        }
        Vec3 lateral(double x,double y) { return side.scale(x).add(up.scale(y)); }
    }

    // Each strand translates along an independent curved path. Within each
    // tick its translation is linear. Subtract it from the pilot's motion
    // to test the entire swept capsule, including between knots and frames.
    static final class Whips {
        final Plane plane;
        final Vec3 lock,hole;
        final Vec3[][] knots;
        final Vec3[] slide;
        static final int HALF=30;
        Whips(Plane plane,Vec3 lock,Vec3 hole) {
            this.plane=plane;
            this.lock=lock;
            this.hole=hole;
            Vec3 toward=hole.subtract(lock);
            toward=toward.subtract(plane.normal.scale(toward.dot(plane.normal)));
            toward=toward.lengthSqr()<.01?plane.up:toward.normalize();
            slide=new Vec3[]{plane.up,plane.side.reverse(),toward};
            knots=new Vec3[plane.enhanced?3:2][2*HALF+1];
            for(int i=0;i<knots.length;i++) {
                Vec3 axis=slide[i].cross(plane.normal);
                double hand=((plane.wave+i)&1)==0?1:-1;
                for(int j=-HALF;j<=HALF;j++) {
                    double s=j*(i==2?1.11:i==0?1.87:1.58);
                    double spread=s*s/(s*s+96);
                    spread*=spread;
                    double bend=i==2?-.58*abs(s)+3.1*spread*sin(.21*s):
                            hand*spread*(8.1*sin(.143*s+i*1.3)+2.4*sin(.254*s));
                    double bow=spread*5.5*sin(s*.09+i*2);
                    knots[i][j+HALF]=axis.scale(s).add(slide[i].scale(bend)).add(plane.normal.scale(bow));
                }
            }
        }

        Vec3 offset(int strand,int age) {
            double elapsed=max(plane.wind,age)-plane.cross-(strand==2?3:0);
            double flay=12*sin(max(-PI/2,min(PI/2,elapsed*.081)));
            return lock.add(plane.normal.scale(plane.speed*elapsed)).add(slide[strand].scale(flay));
        }
        Vec3 offset(int strand,double age) {
            int n=(int)floor(age);
            return offset(strand,n).lerp(offset(strand,n+1),age-n);
        }
        boolean struck(int age,Vec3 previous,Vec3 now) {
            if(age<=plane.wind) return false;
            for(int i=0;i<knots.length;i++) {
                Vec3 a=previous.subtract(offset(i,age-1)),b=now.subtract(offset(i,age));
                double oldDepth=a.dot(plane.normal),newDepth=b.dot(plane.normal);
                if(min(oldDepth,newDepth)>5.5+HIT || max(oldDepth,newDepth)<-5.5-HIT) continue;
                Vec3[] points=knots[i];
                for(int j=1;j<points.length;j++)
                    if(ThunderFeathers.crosses(a,b,points[j-1],points[j],HIT)) return true;
            }
            return false;
        }
        // Release retains the full moving curves. Keep the effect until the
        // trailing knot has cleared the far support plane of the flight box.
        int remaining(AABB box,int release) {
            Vec3 n=plane.normal;
            Vec3 far=new Vec3(n.x>0?box.maxX:box.minX,n.y>0?box.maxY:box.minY,n.z>0?box.maxZ:box.minZ);
            double left=0;
            for(int i=0;i<knots.length;i++) {
                double depth=far.subtract(offset(i,release)).dot(n);
                for(Vec3 knot:knots[i]) left=max(left,depth-knot.dot(n)+HIT);
            }
            return (int)ceil(left/plane.speed);
        }
    }

    private static Whips choose(ApocalypseKnight boss,ServerPlayer p,Plane plane) {
        Vec3 center=p.getBoundingBox().getCenter();
        for(double span:new double[]{4.35,3.15}) for(int i=0;i<4;i++) {
            double x=((i&1)==0?span:-span), y=((i&2)==0?span:-span);
            Vec3 off=plane.lateral(x,plane.wave==1?-y:y);
            if(AerialCast.clearPath(boss,p,off)) return new Whips(plane,center,center.add(off));
        }
        return null;
    }

    void tick(int t) {
        int wave=t/period(enhanced), age=t%period(enhanced);
        var boss=cast.boss;
        var pilots=boss.targets();
        if(pilots.isEmpty()) return;
        if(boss.showing()) pilots=List.of(pilots.get(0));
        Plane plane=new Plane(enhanced,wave);
        if(age==0) {
            gates.clear();
            boss.hint((enhanced?"§d裂空鞭 · 错轴":"§6裂空鞭")+
                    "  §f"+(wave==0?"斜飞入青环，绕过交剪":wave==1?"换向  ·  避开回鞭":"换层斜切  ·  当心第三道钩索"));
            for(var p:pilots) {
                var gate=choose(boss,p,plane);
                if(gate==null) continue;
                gates.put(p.getUUID(),gate);
                boss.aim.mark(p,plane.cross);
                if(boss.showing()) boss.range.program.flyThrough(p,gate.hole);
                for(int i=0;i<gate.knots.length;i++)
                    boss.personalFx(p).cue(Fx.Cue.BOLT,boss.origin(),gate.offset(i,0),enhanced?ROSE:GOLD,6);
            }
            for(var p:boss.team()) boss.soundAtEar(p,SoundEvents.AMETHYST_BLOCK_CHIME,1.1f+wave*.13f);
        }
        if(age==plane.wind) for(var p:boss.team()) boss.soundAtEar(p,SoundEvents.TRIDENT_RIPTIDE_3.value(),1.32f);
        for(var p:pilots) {
            Whips gate=gates.get(p.getUUID());
            if(gate==null) continue;
            var fx=boss.personalFx(p);
            fx.shape(Fx.Kind.RIFT_WALL,gate.lock,gate.hole,enhanced?ROSE:GOLD,wave*64+age);
            if(age==period(enhanced)-1)
                boss.airborne.launch(cast,p,wave,enhanced?22:20,0,gate.lock,gate.hole);
            if(!boss.showing() && age<plane.cross)
                fx.shape(Fx.Kind.SKY_GATE,gate.lock,gate.hole,MINT,plane.cross-age);
            if(gate.struck(age,cast.before(p),p.getBoundingBox().getCenter()))
                cast.hit(p,wave,enhanced?22:20);
        }
    }
}
