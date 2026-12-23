package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Shared by the renderer and the server. Time zero is the release of the rack.
 *  The weapons accelerate past the far edge
 *  and only break up once even the longest wake has cleared the outer battlements. */
final class SpearFlight {
    private SpearFlight() {}
    static final int CROSS=15, BREAK=CROSS+13, END=BREAK+6, WINGS=14;
    static double wingDelay(int i) { return i*.23; }
    static final double LIFT=.079;
    static int count(double width) { return max(1,(int)ceil(width/1.06)); }
    static double height(int i,double crest) { return 1.08+.31*crest+.28*cos(PI*i); }
    static final int OPENING=PatternGeometry.wallDuration(false,0);
    // Gate spears fire immediately. The main wall includes the formation time.
    static int crossing(Fx.Path shot) {
        int n=shot.duration();
        return n==OPENING || n==OPENING+PatternGeometry.wallLaunch(false)-PatternGeometry.WALL_FORM ? OPENING : CROSS;
    }
    static int release(Fx.Path shot) { return shot.duration()-crossing(shot); }
    // Slow only the on-deck crossing. Keep the original exterior acceleration and fade.
    static double clock(int crossing,double elapsed) {
        if(elapsed<=0) return elapsed;
        return elapsed<=crossing ? elapsed*CROSS/crossing : CROSS+(elapsed-crossing);
    }
    static boolean south(Fx.Path shot) {
        var span=shot.to().subtract(shot.from());
        return abs(span.x)>abs(span.z);
    }
    static Vec3 front(Fx.Path shot) { return south(shot)?new Vec3(0,0,1):new Vec3(-1,0,0); }
    static double advance(int r,double t) {
        double extra=max(0,t-CROSS);
        return 2.*r*max(0,t)/CROSS+.184*extra*extra;
    }
    static double fade(double t) { return 1-smooth((t-BREAK)/(END-BREAK)); }
    private static double smooth(double t) { t=min(1,max(0,t)); return t*t*(3-2*t); }

    // Only the two outer ends carry flanks. Inner ends border a safe corridor.
    record Wing(Vec3 edge,Vec3 front,Vec3 side,int radius) {
        Vec3 tip(int i,double t) {
            double f=i/(WINGS-1.), start=wingDelay(i);
            double spread=smooth((2*t+7-2*start)/6.);
            double lateral=(1.56+1.27*i+.106*i*i)*spread;
            double u=max(0,t-start);
            double run=advance(radius,t)*smooth(u/3.5)+f*9*smooth(u/CROSS);
            double lift=1.47+.27*cos(i*2.5)+f*(6.1+2.9*sin(PI*min(1,u/CROSS)));
            // Lift the flanks over the corner parapets without bending the main lanes.
            lift+=7*smooth((lateral-4)/8)*smooth(u/10);
            return edge.add(side.scale(lateral)).add(front.scale(run)).add(0,lift,0);
        }
    }
    static Wing wing(Fx.Scene stage,Fx.Path path,int sign) {
        Vec3 side=south(path)?new Vec3(sign,0,0):new Vec3(0,0,sign);
        Vec3 edge=sign<0?path.from():path.to();
        if(abs(edge.subtract(stage.sites().get(0)).dot(side)-stage.radius())>.035) return null;
        return new Wing(edge,front(path),side,stage.radius());
    }
}
