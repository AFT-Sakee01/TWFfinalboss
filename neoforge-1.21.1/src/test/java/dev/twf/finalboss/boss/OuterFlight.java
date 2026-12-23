package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Reproducible air route for the test player only. First climb across the
 * south parapet, then bank with a gentle change of altitude. */
final class OuterFlight {
    static final double SPEED=.88;
    private OuterFlight() {}
    static Vec3 offset(int tick,double radius,double speed) {
        if(tick<10) {
            double u=max(0,(tick+40)/50.);
            return new Vec3(0,32*u,12+(radius-12)*u);
        }
        double t=tick-10, a=t*speed/radius;
        // Bank outwards and back rather than holding a fixed gap
        // between the wing and the tower.
        double width=4.5*sin(.034*t);
        double height=32+6*sin(.044*t);
        // Dive after the feathers lock their prediction, then level out.
        double dive=max(0,min(1,(tick-331)/11.))*max(0,min(1,(372-tick)/20.));
        return new Vec3(sin(a)*(radius+width),height-4.5*dive,cos(a)*(radius+width));
    }
}
