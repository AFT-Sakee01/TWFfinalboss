package dev.twf.finalboss.boss;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** One immutable optical circuit per beat. The last reflection is aimed through the lock. */
final class PrismCast {
    static final int BLUE=0x49ddff, ROSE=0xff75be;
    private final ApocalypseKnight boss;
    private Vec3 lock;
    private Vec3[] path;

    PrismCast(ApocalypseKnight boss) { this.boss=boss; }

    static final int MIRRORS=6, STRIKE=20, FADE=10;
    private static final int SECOND=STRIKE+FADE, FLIGHT=8, FIRE=STRIKE-FLIGHT;
    static int beat(double tick) {
        if(tick<FIRE*.5) return 0;
        if(tick<(FIRE+SECOND)*.5) return FIRE;
        return tick<SECOND+FIRE*.5?SECOND:SECOND+FIRE;
    }
    static double width(boolean second) { return second?1.12:1.0; }

    // Reconstructed from a single shape on the client, also in camera-relative space.
    // An odd mirror count makes each near-diameter chord reach a new crystal.
    static Vec3[] route(Vec3 center,Vec3 lock,int radius,boolean second) {
        int count=(radius>=20?9:radius>=14?7:5)+(second?2:0);
        Vec3[] p=new Vec3[count+2];
        double start=second?.13:-PI*.5;
        if (lock.subtract(center).dot(PatternGeometry.radial(start,1))>1e-5) start+=PI;
        Vec3 axis=center.add(0,1.02,0);
        for (int i=0;i<count;i++)
            p[i]=axis.add(PatternGeometry.radial(start+i*(PI-PI/count)*(second?-1:1),radius-.42));
        p[count]=p[0];
        // Return to the first prism, then transmit toward the far square edge.
        Vec3 dir=PatternGeometry.direction(p[0],lock);
        Vec3 off=p[0].subtract(axis);
        double edge=radius+.5;
        double x=abs(dir.x)<1e-10?Double.POSITIVE_INFINITY:(copySign(edge,dir.x)-off.x)/dir.x;
        double z=abs(dir.z)<1e-10?Double.POSITIVE_INFINITY:(copySign(edge,dir.z)-off.z)/dir.z;
        p[count+1]=p[0].add(dir.scale(min(x,z)));
        return p;
    }

    static boolean intersects(Vec3 feet,Vec3[] path,boolean second) {
        for (int i=1;i<path.length;i++)
            if (PatternGeometry.segment(feet,path[i-1],path[i])<=width(second)) return true;
        return false;
    }

    boolean step(int t) {
        boolean second=t>=SECOND;
        int age=second?t-SECOND:t, hue=second?ROSE:BLUE;
        var fx=boss.fx();
        if (age==0) {
            lock=boss.aim.lock(second?1:0,6,-.5,STRIKE);
            path=route(boss.center(),lock,boss.radius(),second);
            Vec3 tip=boss.origin();
            for (int i=0;i<path.length-2;i++) fx.cue(Fx.Cue.ARC,tip,path[i],hue,MIRRORS);
            boss.sound(tip,SoundEvents.AMETHYST_BLOCK_CHIME,second?1.42f:1.07f);
        }
        if (age>=MIRRORS && age<STRIKE+FADE)
            fx.shape(Fx.Kind.PRISM,boss.center(),lock,(age<<24)|hue,boss.radius());
        if (age==FIRE) {
            fx.cue(Fx.Cue.BOLT,boss.origin(),path[0],hue,FLIGHT);
            boss.sound(boss.origin(),SoundEvents.BEACON_ACTIVATE,1.7f);
        }
        if (age==STRIKE) {
            boss.sound(path[0],SoundEvents.TRIDENT_THUNDER.value(),second?1.21f:1.51f);
            for (var p:boss.targets()) if (intersects(p.position(),path,second))
                boss.hurtPlayer(p,second?22:18);
        }
        return second && age>=STRIKE+FADE;
    }
}
