package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;
import static dev.twf.finalboss.boss.WeaponPose.lerp;

/** Non-attacking poses. The rider, the two reins and the effect emitters use
 * one clock and one set of grip positions, even during the shield salute. */
record RitualPose(WeaponPose.Rig rig, Vec3 reins, double guard, double wings, double split) {
    private static double ramp(double t,double a,double b) {
        double u=max(0,min(1,(t-a)/(b-a)));
        return u*u*(3-2*u);
    }
    private static double beat(double t,double a,double apex,double end) {
        return t<apex?ramp(t,a,apex):1-ramp(t,apex,end);
    }
    static Vec3 socket(int ritual,float age,Vec3 feet,float entityYaw,boolean shield) {
        RitualPose motion=at(ritual,age);
        WeaponPose.Rig rig=motion.rig;
        Vec3 local;
        if(ritual==6) {
            // At the last toll the shaft is planted, the shield has gone,
            // and each arm carries its own part of the disintegrating armour.
            int side=shield?1:-1;
            Vec3 hand=shield?motion.reins:rig.hand().add(new Vec3(-.625,1,-.65).scale(2.82));
            double split=motion.split;
            local=rig.rider(hand.yRot((float)(side*.38*split)).add(.35*split,.19*split,.95*side*split));
        } else local=shield?rig.rider(motion.shieldCenter()):rig.point();
        return rig.world(local,feet,entityYaw);
    }
    Vec3 shieldCenter() {
        return reins.add(-.07+.17*guard,.016+.15*guard,.234-.14*guard);
    }
    static RitualPose at(int ritual,float age) {
        return switch(ritual) {
            case 1 -> arrival(age);
            case 2,3 -> invocation(age,ritual==2);
            case 4,5 -> ascension(age,ritual==5);
            case 6 -> collapse(age);
            default -> standard(WeaponPose.rig(false,false,age,0,0),0);
        };
    }
    private static RitualPose standard(WeaponPose.Rig rig,double wings) {
        return new RitualPose(rig,rig.leftHand(),0,wings,0);
    }

    // Tuck through the rift, extend into a dive, reach for the ground and
    // absorb the landing. The second lift comes off the planted hind legs.
    private static RitualPose arrival(double t) {
        double stride=.50*t;
        double flight=1-ramp(t,39,48), leap=beat(t,-9,8,21);
        double dive=beat(t,9,31,47), flare=beat(t,32,42,48);
        double shock=beat(t,46,50,57), rear=beat(t,52,61,72);
        double land=beat(t,68,72,76), lift=beat(t,52,63,76);
        double bank=-.34*leap+.29*dive-.08*flare;
        double pitch=.48*leap-.36*dive+.28*flare-.09*shock+.55*rear;
        double seat=flight*(.20+.10*cos(stride))+.15*flare-.21*shock+.47*rear-.08*land;
        double fold=.71*shock+.28*land;
        Vec3 grip=new Vec3(.541-.27*leap+.09*dive-.29*lift,
                .626+.35*leap+.13*dive+.52*lift,-.69-.08*flight);
        var rig=new WeaponPose.Rig(stride,seat,(float)bank,(float)pitch,(float)(-.31*dive+.18*lift),
                (float)(-.085-.30*dive-.42*shock-.19*rear+.14*flare),
                (float)(-.064+.39*dive-.21*flare+.22*shock-.21*rear),
                grip,(float)(.23-.32*dive),(float)(.49+.46*leap-.33*dive+.72*lift),
                leap+.6*lift,dive,shock,flight,fold,leap+.67*flare+rear,0);
        return standard(rig,0);
    }

    // The moon is borne on the shield. The sun rises on a wide lance sweep.
    // Hold the contact pose briefly to make the chain to the sky readable.
    private static RitualPose invocation(double t,boolean moon) {
        double draw=beat(t,0,12,23);
        double lift=ramp(t,9,23)*(1-ramp(t,28,40));
        double snap=beat(t,19,24,31), kick=beat(t,24,28,36);
        double flight=ramp(t,0,7);
        double stride=.438*(t-40)+6*PI, rear=.48*draw+.61*lift;
        double pitch=-.026+.071*sin(stride-.6)+.34*draw+.21*lift-.29*snap;
        double twist=moon?.55*draw-.47*lift:.89*draw-.96*lift;
        Vec3 grip=moon?new Vec3(.484-.26*lift,.792-.22*draw+.21*lift,-.769-.08*draw)
                :new Vec3(.484-.58*draw-.28*lift,.792+.32*draw+.57*lift,-.769-.15*draw);
        double tilt=moon?.191+.77*draw-.51*lift:.191+.49*draw+1.25*lift-.16*kick;
        var rig=new WeaponPose.Rig(stride,(.193+.107*cos(stride))*flight+.19*draw+.16*kick,
                (float)(moon?-.23*draw+.18*lift:.39*draw-.31*lift),
                (float)(pitch*flight),(float)twist,(float)(lerp(-.085,-.301,flight)+.36*draw+.19*lift-.16*snap),
                (float)(lerp(-.064,.19,flight)+.29*lift-.19*draw),grip,(float)(moon?.43*lift:.47*draw-.56*lift),
                (float)tilt,draw,snap,kick,flight,0,rear,0);
        if(!moon) return standard(rig,0);
        Vec3 hand=rig.leftHand().add(-.23*draw+.024*lift,.72*lift-.11*draw,.13*lift);
        return new RitualPose(rig,hand,lift,0,0);
    }

    // The first flight bursts from folded primaries. The second banks
    // through the existing pair before the lower wings break free.
    private static RitualPose ascension(double t,boolean eclipse) {
        double gather=beat(t,0,11,20), flare=beat(t,11,20,34);
        double push=beat(t,20,24,32), hold=beat(t,21,29,40);
        double stroke=(t-20)*.49+5*PI, flight=eclipse?1:ramp(t,0,6);
        double roll=eclipse?.58*gather-.58*flare+.22*hold:.14*gather-.18*flare;
        double pitch=.04*sin(stroke-.6)+.51*gather+.24*flare-.49*push;
        double spread=eclipse?1-.68*gather+.18*flare:1.16*ramp(t,4,20)-.16*ramp(t,20,29);
        Vec3 grip=new Vec3(.459-.42*gather-.21*flare+.16*push,.78+.15*gather+.44*flare,-.785);
        var rig=new WeaponPose.Rig(stroke,(.21+.083*cos(stroke))*flight+.21*flare,
                (float)roll,(float)(pitch*flight),(float)(eclipse?-.64*gather+.85*flare:.12*gather-.19*flare),
                (float)(-.24-.31*gather+.41*flare-.34*push),(float)(.11+.27*flare-.23*gather),
                grip,(float)(.12+.25*gather-.15*flare),(float)(.34+.27*gather+.80*flare-.49*push),
                gather+.7*flare,push,.66*hold,flight,0,.93*gather+.40*flare,0);
        return standard(rig,spread);
    }

    // The first 24 ticks run on the entity. The remaining ticks run on its
    // detached armour, so none of the joints may depend on entity tickCount.
    private static RitualPose collapse(double t) {
        double recoil=beat(t,0,5,14), stagger=beat(t,9,14,22);
        double kneel=ramp(t,6,21), bow=ramp(t,12,32), release=ramp(t,32,44);
        double split=ramp(t,33,44);
        double body=-.085+.49*recoil-.34*stagger-.70*bow+.71*release;
        Vec3 hand=new Vec3(.49-.22*stagger-.29*bow,.93-.34*bow-.33*release,-.156-.53*bow);
        var rig=new WeaponPose.Rig(t*.096,-.33*kneel+.08*recoil,
                (float)(-.12*stagger+.17*bow),(float)(.22*recoil-.14*kneel),
                (float)(.29*stagger-.25*bow),(float)body,(float)(-.06+.23*recoil-.32*bow+.58*release),
                hand,0,0,recoil,0,stagger,0,kneel,.45*recoil,0);
        Vec3 reins=new Vec3(.64-.25*bow,.69-.60*bow,.43*bow);
        return new RitualPose(rig,reins,0,1-ramp(t,1,21),split);
    }
}
