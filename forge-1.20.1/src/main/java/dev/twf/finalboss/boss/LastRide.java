package dev.twf.finalboss.boss;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** One body lock, with the same quantized heading on the server and client.
 * A player can be charged once by this whole wedge, even at a crossing. */
final class LastRide {
    static final int HARD=1<<16, REVERSE=1<<17;
    static final double PITCH=4.5, SPEED=2.18;
    private final ApocalypseKnight knight;
    private final ServerPlayer victim;
    private final Vec3 crown,lock;
    private final int bits;
    private boolean spent;

    LastRide(ApocalypseKnight k,ServerPlayer p,Vec3 crown,int wave,boolean hard) {
        knight=k;
        victim=p;
        this.crown=crown;
        lock=p.getBoundingBox().getCenter();
        // Conjure the leading gate in view. Turning after this sample never
        // steers the horses. A vertically looking pilot uses the tower bearing.
        Vec3 gaze=p.getLookAngle();
        if(gaze.horizontalDistanceSqr()<.01) gaze=crown.subtract(lock);
        double angle=atan2(-gaze.z,-gaze.x)+sin(wave*2.4)*.34;
        bits=((int)round(angle*32768/PI)&65535)|(hard?HARD:0)|((wave&1)==0?REVERSE:0);
    }

    Vec3 heading() { return forward(bits,0); }
    static int ranks(int bits) { return (bits&HARD)==0?1:2; }
    static int flankCount(int rank) { return 1-rank; }
    static int launch(int rank) { return 14+4*rank; }
    static Vec3 forward(int bits,int rank) {
        double angle=(bits&65535)*PI/32768+rank*((bits&REVERSE)==0?PI/2:-PI/2);
        return new Vec3(cos(angle),0,sin(angle));
    }
    static Vec3 flank(Vec3 front) { return new Vec3(-front.z,0,front.x); }
    static Vec3 center(Vec3 lock,Vec3 front,int rank,int lane,double age) {
        double travel=(max(0,age-launch(rank))-13-abs(lane)*.92)*SPEED;
        return lock.add(front.scale(travel)).add(flank(front).scale(lane*PITCH));
    }

    void emit(Fx fx,int t) {
        if(t<0 || t>=46) return;
        fx.shape(Fx.Kind.LAST_RIDE,crown,lock,bits,t);
        if(t==0) knight.soundAtEar(victim,SoundEvents.HORSE_ANGRY,.74f);
        if(t==14 || t==18 && ranks(bits)>1 || t==24)
            knight.soundAtEar(victim,SoundEvents.HORSE_GALLOP,t==24?1.4f:.97f);
    }

    boolean struck(Vec3 before,Vec3 to,int t) {
        if(spent || t<=launch(0) || t>42) return false;
        for(int r=0;r<ranks(bits);r++) {
            if(t<=launch(r)) continue;
            Vec3 front=forward(bits,r), side=flank(front);
            for(int lane=-flankCount(r);lane<=flankCount(r);lane++) {
                Vec3 a=local(before.subtract(center(lock,front,r,lane,t-1)),front,side);
                Vec3 b=local(to.subtract(center(lock,front,r,lane,t)),front,side);
                Vec3 d=b.subtract(a);
                double u=max(0,min(1,-a.dot(d)/max(1e-10,d.lengthSqr())));
                if(a.add(d.scale(u)).lengthSqr()<=1) {
                    spent=true;
                    return true;
                }
            }
        }
        return false;
    }

    // Stretch only along the horse's body. The ribbons, mane and rays are harmless.
    private static Vec3 local(Vec3 offset,Vec3 front,Vec3 side) {
        return new Vec3(offset.dot(front)/1.96,offset.y/1.73,offset.dot(side)/.98);
    }
}
