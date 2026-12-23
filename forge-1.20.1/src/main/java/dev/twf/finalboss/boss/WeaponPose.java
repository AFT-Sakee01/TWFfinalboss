package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Common kinematics. All sockets use the same local +X forward axes as the saddle and rider. */
final class WeaponPose {
    private WeaponPose() {}

    static final double PIVOT=1.29;
    private static final double LANCE_LENGTH=4.12;
    private static final Vec3 SHIELD_HAND=new Vec3(.426,.643,.546);

    // Positive X-axis bank dips the horse's right side and carries the rider toward local +Z.
    record Rig(double gait, double seat, float bank, float pitch, float sweep, float body, float helmet,
               Vec3 hand, float yaw, float tilt, double wind, double drive, double kick,
               double flight, double fold, double rear, double step) {
        Vec3 rider(Vec3 p) {
            return p.zRot(-body).yRot(sweep).add(-.20,1.66,0);
        }
        Vec3 world(Vec3 p,Vec3 pos,float yaw) {
            Vec3 local=p.add(0,-PIVOT,0).zRot(-pitch).xRot(-bank).add(0,PIVOT+seat,0);
            return pos.add(local.yRot((float)toRadians(-yaw-90)));
        }
        Vec3 point() {
            Vec3 blade=new Vec3(LANCE_LENGTH*cos(tilt),LANCE_LENGTH*sin(tilt),0).yRot(yaw);
            return rider(hand.add(blade));
        }
        Vec3 leftHand() { return SHIELD_HAND.add(-.092*drive,.08*wind,.055*drive); }
        Vec3 shieldCenter() { return leftHand().add(-.07,.016,.234); }
    }

    private static double ease(double x) {
        x=max(0,min(1,x));
        return x*x*(3-2*x);
    }
    private static double pulse(double t,double start,double apex,double end) {
        return t<apex ? ease((t-start)/(apex-start)) : ease((end-t)/(end-apex));
    }
    // Delta to the nearest discharge in the cast. Use server cast time, not an independent render oscillator.
    private static double beat(int move,double t) {
        return t-switch(move) {
            case 1 -> 40;
            case 101 -> PatternGeometry.CROSS_LAUNCH+(t<PatternGeometry.CROSS_PASS?0:PatternGeometry.CROSS_PASS);
            case 2 -> 30;
            case 4,104 -> PatternGeometry.plungeLaunch(move)-1;
            case 5 -> PatternGeometry.SWEEP_HIT-1;
            case 6 -> PatternGeometry.GUARD_TICKS+PatternGeometry.COUNTER_DELAY;
            case 7,107 -> t<16?0:t<48?32:64;
            case 8 -> 0;
            case 108 -> t<PatternGeometry.MOON_RISE/2?0:PatternGeometry.MOON_RISE;
            case 12 -> PatternGeometry.TREMOR_HIT;
            case 13 -> t<15?0:t<45?30:60;
            case 14 -> 10+20*floor(t/20);
            case 15 -> t<30?0:PatternGeometry.TRACK_TICKS;
            case 17 -> PatternGeometry.EDICT_LOCK;
            case 18 -> t<25?10:t<55?40:t<82?70:PatternGeometry.RIDER_DIVE-1;
            case 301 -> Barrage.Moon.LEAD;
            case 302 -> ArrowBloom.RELEASE;
            case 303 -> PrismCast.beat(t);
            case 304 -> {
                int first=RangedCast.bounceStart(0), second=RangedCast.bounceStart(3);
                yield t<(first+second)*.5?first:second;
            }
            case 305 -> min(RangedCast.LAST_FEED,RangedCast.FEED*round(t/RangedCast.FEED));
            case 306 -> t<27?0:t<80?53:106;
            default -> 0;
        };
    }

    // Both sides of a transition use the same cast clock and socket transform as a live shot.
    private static Rig transit(float time,int move,float age) {
        int kind=KnightTransit.kind(move), from=KnightTransit.from(move), to=KnightTransit.to(move);
        boolean rise=kind==KnightTransit.RISE, land=kind==KnightTransit.LAND;
        boolean ground=kind==KnightTransit.SHIFT, bank=kind==KnightTransit.BANK;
        boolean startAir=!rise && !ground, endAir=!land && !ground;
        boolean recover=ground && from==0 && KnightTransit.broken(move);
        double duration=max(1,KnightTransit.duration(move));
        double u=min(1,max(0,age/duration));
        float start=time-age;
        Rig a=pose(startAir,recover,start,from,KnightTransit.startAge(move));
        Rig b=pose(endAir,!recover && KnightTransit.broken(move),(float)(start+duration),to,0);
        // The feet touch the roof at 80% of the landing. Spend the remainder taking the weight.
        double contact=.8;
        double pass=land?ease(u/contact):u;
        double mix=ease(land?u/(contact+.12):u);
        double flight=rise?ease((u-.13)/.48):land?1-ease((u/contact-.38)/.62):endAir?1:0;
        double fold=recover?1-ease(u/.73):b.fold()*ease((u-.61)/.39);
        double brace=land?pulse(u,contact*.72,contact+.24*(1-contact),1)
                :rise?pulse(u,0,.115,.32):ground?.47*pulse(u,.24,.63,1):0;
        double rear=rise?pulse(u,.04,.32,.68):land?.48*pulse(u,.11*contact,.55*contact,contact)
                :ground?(recover?.48:.32)*pulse(u,0,.33,.72):0;
        double draw=land?pulse(u,0,.54*contact,.94):pulse(u,0,.34,.88);
        double push=land?brace:pulse(u,.37,.72,1);
        double step=ground?sin(2*PI*u)*sin(PI*u)*(1-fold):0;
        int incoming=KnightOrbit.direction(from), outgoing=KnightOrbit.direction(to);
        double bend=bank?incoming*pulse(u,0,.245,.6)+outgoing*pulse(u,.4,.736,1)
                :land?incoming*pulse(u,0,contact*.36,contact)
                :outgoing*pulse(u,.18,.68,1);
        // Unwrap the target phase in the forward direction. A reversed bank must not reverse a stride.
        double delta=b.gait()-a.gait(), stride=ground?.096:bank?.54:.438;
        double turns=max(ceil(-delta/(2*PI)),round((stride*duration-delta)/(2*PI)));
        double gait=a.gait()+u*(delta+turns*2*PI);
        double roll=lerp(a.bank(),b.bank(),land?pass:ease(u))+.158*bend+.064*step;
        double pitch=lerp(a.pitch(),b.pitch(),land?pass:mix)+.353*rear
                +(bank?.094:ground?.025:.138)*draw-(land?.093:ground?.031:.174)*push;
        double seat=lerp(a.seat(),b.seat(),land?pass:mix)+.195*rear-(.158-.113*fold)*brace
                +.068*abs(step)+.057*flight*sin(PI*u)*cos(gait);
        double torso=lerp(a.body(),b.body(),mix)+.213*draw-.235*push-.082*rear;
        double look=lerp(a.helmet(),b.helmet(),mix)-.15*draw+.16*push;
        double sweep=lerp(a.sweep(),b.sweep(),mix)-.173*bend+.184*step;
        double wind=lerp(a.wind(),b.wind(),mix)+.76*draw;
        double drive=lerp(a.drive(),b.drive(),mix)+.66*push;
        double kick=lerp(a.kick(),b.kick(),mix)+.54*brace;
        // Catch the butt behind the elbow, then roll the point forward as weight moves onto the reins.
        Vec3 grip=a.hand().lerp(b.hand(),mix).add(-.245*draw-.09*brace,.105*draw+.086*rear,-.028*draw);
        double yaw=lerp(a.yaw(),b.yaw(),mix)-.117*draw;
        double tilt=lerp(a.tilt(),b.tilt(),mix)+.42*draw-.087*push;
        return new Rig(gait,seat,(float)roll,(float)pitch,(float)sweep,(float)torso,(float)look,
                grip,(float)yaw,(float)tilt,wind,drive,kick,flight,fold,rear,step);
    }

    static double lerp(double a,double b,double u) { return a+(b-a)*u; }

    static Rig rig(boolean air,boolean broken,float time,int move,float age) {
        return KnightTransit.active(move)?transit(time,move,age):pose(air,broken,time,move,age);
    }
    static boolean winged(int move) {
        return move==600 || move==605 || move==700 || move==705 || AerialCast.isAir(move);
    }
    static Rig rig(ApocalypseKnight k,float time) {
        int move=k.motion();
        // The exposed bridle folds the horse's neck. Actual stagger is earned by striking it.
        if(move==16 && k.getXRot()>20) return rig(k.flying(),true,time,move,k.motionTime(time));
        if(move==0 && k.rest()>0 && !k.broken()) return restPose(time,k.restAge(time),k.rest());
        if(!winged(move)) return rig(k.flying(),k.broken(),time,move,k.motionTime(time));
        float pitch=k.level().isClientSide?k.getViewXRot(time-k.tickCount):k.getXRot();
        return wingedPose(time,move,k.motionTime(time),k.broken(),pitch);
    }

    private static Rig restPose(float time,double t,double duration) {
        Rig base=pose(false,false,time,0,0);
        if(t<=0 || t>=duration) return base;
        // Take the weight on the lance. The visor rises before the hand pulls it free.
        double down=min(9,.28*duration), up=min(14,.38*duration), end=duration-up;
        double brace=ease(t/down)*ease((duration-t)/up);
        double draw=pulse(t,0,.3*down,.74*down);
        double sink=pulse(t,.5*down,down,min(down+7,end));
        double wake=pulse(t,max(down,end-4),end+.36*up,duration);
        double pull=pulse(t,end+.15*up,end+.69*up,duration);
        double breath=.5-.5*cos((t-down)*.28);
        double fold=brace*(.64-.18*breath+.17*sink-.22*wake);
        double step=.58*draw-.74*pull;
        float bank=(float)(brace*(-.082+.03*breath-.042*sink)-.04*pull);
        float pitch=(float)(-.104*fold+.043*draw+.087*pull);
        double seat=-.259*fold+.044*pull;
        float sweep=(float)(.162*brace-.09*draw-.21*pull);
        float body=(float)(base.body()+.087*draw+brace*(-.33-.089*sink+.1*breath+.118*wake)+.114*pull);
        float helmet=(float)(base.helmet()+brace*(-.13-.031*sink+.085*breath)+.246*wake);

        // Invert the saddle and torso transforms so breathing never slides the point along the roof.
        Vec3 tip=new Vec3(3.8,.02-PIVOT-seat,-1.7).xRot(bank).zRot(pitch)
                .add(.20,PIVOT-1.66,0).yRot(-sweep).zRot(body);
        Vec3 axis=tip.subtract(.48,.66,-.74).normalize();
        Vec3 grip=base.hand().lerp(tip.subtract(axis.scale(LANCE_LENGTH)),brace)
                .add(-.22*draw-.25*pull,.213*draw+.19*pull,-.056*draw-.077*pull);
        double yaw=lerp(base.yaw(),atan2(-axis.z,axis.x),brace)-.067*draw+.154*pull;
        double tilt=lerp(base.tilt(),atan2(axis.y,axis.horizontalDistance()),brace)+.23*draw+.247*pull;
        return new Rig(base.gait(),seat,bank,pitch,sweep,body,helmet,grip,(float)yaw,(float)tilt,
                draw+.55*pull,.34*sink,.32*pull,0,fold,.22*pull,step);
    }

    // Ground and winged pursuits share both contact frames. Only the approach follows dive pitch.
    private static Rig pursuit(boolean air,float time,double t,float pitchDegrees) {
        Rig base=air?wingedPose(time,600,0,false,0):pose(false,false,time,0,0);
        double end=air?45:KnightRush.END;
        if(t<=0 || t>=end) return base;
        double swing=KnightRush.SWING, release=KnightRush.RELEASE;
        double load=pulse(t,0,5,8), run=ease((t-5)/3)*ease((swing-3-t)/3);
        // Cut through the centre at full angular speed, then return above the mane.
        double open=pulse(t,swing-6,swing-3,swing+3), slash=pulse(t,swing-3,swing,swing+3);
        double cross=pulse(t,swing-3,swing+3,release-4), clear=pulse(t,swing+3,release-6.3,release-4.4);
        // Gather low, then sweep the point through the wave origin on the rising stroke.
        double rise=ease((t-release+1.2)/5), coil=ease((t-swing-3)/5)*(1-rise);
        double lift=rise*ease((end-t)/(end-release-3.8)), flick=pulse(t,release-3,release,release+3);
        double idle=1-load-run-open-cross-coil-lift;

        double wind=load+.63*open+.69*coil, drive=run+.92*slash+.96*flick, kick=.38*cross+.73*lift;
        double rear=.32*open+.48*lift;
        // Two complete ground strides. Airborne legs and wing strokes keep their existing phase.
        double gait=base.gait()+(air?0:4*PI*ease((t-4)/16));
        double step=air?0:.58*load+.86*run*sin(gait)-.65*open+.68*cross-.54*coil+.51*lift;
        double bank=base.bank()*idle+.071*load+(air?.34:.132)*(open-cross)-.068*coil+.103*lift;
        double pitch=base.pitch()*idle-.084*load+(air?-toRadians(pitchDegrees):-.056)*run
                +.113*open-.072*cross-.088*coil+.187*lift;
        double seat=base.seat()*idle-.104*load+(air?.187+.094*cos(gait):.13+.026*cos(gait+.26))*run
                +.084*open-.082*cross-.123*coil+.142*lift;
        double sweep=.173*load+.84*open-.96*cross+.124*coil-.13*lift;
        double body=base.body()*idle-.23*load-.391*run-.093*open-.162*cross-.31*coil+.078*lift-.047*slash;
        double helmet=base.helmet()*idle-.84*(body-base.body()*idle)-.09*(1-idle);
        Vec3 grip=base.hand().scale(idle).add(
                .225*load+.659*run+.29*open+.418*cross+.312*coil+.44*lift+.191*slash+.217*flick,
                .736*load+.703*run+.89*open+1.082*cross+.656*coil+.987*lift+.186*slash+.286*clear,
                -.75*load-.737*run-.818*open-.732*cross-.764*coil-.762*lift);
        double yaw=base.yaw()*idle+.104*load+.216*open-.423*cross-.13*coil+.047*lift;
        double tilt=base.tilt()*idle+.076*load+.307*run+.118*open+.196*cross-.008*coil+.393*lift
                -.269*slash+.218*clear;
        return new Rig(gait,seat,(float)bank,(float)pitch,(float)sweep,(float)body,(float)helmet,
                grip,(float)yaw,(float)tilt,wind,drive,kick,air?1:.76*run,0,rear,step);
    }

    private static final int[] FUNERAL={42,82,120,156}, JUDGMENT={36,68,99,129,158};
    private static double nearest(double age,int[] beats) {
        int beat=beats[0];
        for(int i=1;i<beats.length && age*2>=beat+beats[i];i++) beat=beats[i];
        return age-beat;
    }
    // Keep the gallop continuous through free flight. Only the grip, torso and
    // wing stroke are keyed to the server's release, so a new cast cannot reset the legs.
    private static Rig wingedPose(float time,int move,float age,boolean broken,float pitchDegrees) {
        if(!broken && KnightRush.skill(move)) return pursuit(true,time,age,pitchDegrees);
        double t=max(0,age);
        double beat=switch(move) {
            case 601 -> t-(t<54?30:84);
            case 602 -> t-(t<70?30:94);
            case 603 -> t-(t<44?24:t<88?68:112);
            case 604 -> t-(t<65?44:88);
            case 605,705 -> t-18;
            case 606,706 -> {
                boolean eclipse=move==706;
                int first=HunterSalvo.launch(eclipse,0), second=HunterSalvo.launch(eclipse,1);
                int third=HunterSalvo.launch(eclipse,2);
                yield t-(2*t<first+second?first:2*t<second+third?second:third);
            }
            case 607 -> t-34-46*min(2,floor(t/46));
            case 608 -> t-28-48*min(2,floor(t/48));
            case 609 -> t-44-64*min(1,floor(t/64));
            case 701 -> t-(t<36?24:t<62?50:t<92?76:112);
            case 702 -> t-(t<69?32:84);
            case 703 -> t-(t<46?26:t<92?72:118);
            case 704 -> t-(t<82?60:106);
            case 707 -> t-24-36*max(0,min(3,round((t-24)/36)));
            case 708 -> t-23-36*min(3,floor(t/36));
            case 709 -> t-35-52*min(2,floor(t/52));
            case 710 -> nearest(t,FUNERAL);
            case 711 -> nearest(t,JUDGMENT);
            default -> -100;
        };
        boolean charge=move==601 || move==701 && t>=92;
        boolean quick=move==701 && !charge || HunterSalvo.skill(move) || move==711;
        double wind=pulse(beat,quick?-14:-18,-6,0);
        double hold=switch(move) {
            case 601 -> 13;
            case 701 -> charge?15:0;
            case 602 -> 28;
            case 702 -> 28;
            case 707 -> 7;
            default -> 0;
        };
        double drive=ease((beat+6)/6)*ease((hold+6-beat)/6);
        double kick=pulse(beat-hold,0,4,10);
        double channel=switch(move) {
            case 604,704,605,705 -> ease((beat+21)/15)*ease((3-beat)/9);
            case 606,706,608,708,711 -> ease((beat+14)/10)*ease((5-beat)/7);
            case 607,707,710 -> ease((beat+18)/12)*ease((7-beat)/9);
            case 703 -> ease((beat+20)/13)*ease((8-beat)/7);
            default -> 0;
        };
        double turn=switch(move) {
            case 603,604,606,607,608,609,702,703,704,706,707,708,709,710,711 -> ease((AerialCast.duration(move)+13-t)/14);
            case 701 -> ease((78-t)/12);
            default -> 0;
        }*ease(t/12);
        if(move==704) turn*=1-2*ease((t-54)/13);
        double cut=move==602 || move==702 ? drive*(move==602?1:t<69?.61:-.61)*cos(PI*beat/hold) : 0;
        if(move==609 || move==709) cut=drive*(t<52 || t>=104 && move==709?.85:-.85);
        double dash=charge?drive:0;
        double gait=time*.49;
        double roll=turn*(.31+.08*sin(t*.14))+.34*cut+.05*sin(gait*.5);
        double rear=.49*wind+.27*channel+.35*kick;
        // Positive Minecraft pitch looks down. Roll the lance level with the
        // actual dive vector, including an upward intercept near the ceiling.
        double pitch=lerp(.04*sin(gait-.6)+.36*rear-.082*drive,-toRadians(pitchDegrees),dash);
        double seat=.21+.083*cos(gait)+.108*rear-.066*drive;
        double body=broken?-.71:-.24+.21*wind-.135*drive+.145*kick+.24*channel;
        double sweep=-.21*turn+.43*cut;
        double yaw=.12-.28*turn+.69*cut;
        double tilt=broken?-.47:.34+.45*wind+.38*kick+.87*channel-.17*drive+.14*turn;
        tilt=lerp(tilt,-body,dash);
        Vec3 hand=new Vec3(.459-.295*wind+.181*drive-.219*kick-.13*channel,
                .78+.24*wind+.13*drive+.115*kick+.21*channel+.28*max(0,-cut),
                -.785-.046*wind-.063*abs(cut));
        return new Rig(gait,seat,(float)roll,(float)pitch,(float)sweep,(float)body,
                (float)(broken?.11:-.84*body-.09),hand,(float)yaw,(float)tilt,wind,drive,kick,1,0,rear,0);
    }
    private static Rig pose(boolean air,boolean broken,float time,int move,float age) {
        if(winged(move)) return wingedPose(time,move,age,broken,0);
        if(move==19 && !broken) return pursuit(false,time,age,0);
        double t=move==0?time:max(0,age);
        int turn=air?KnightOrbit.direction(move):0;
        boolean orbit=turn!=0;
        boolean rapid=move==305;
        double contact=beat(move,t);
        // The block can be triggered on any guard tick. Begin the counter from a planted pose.
        if(move==6) t=max(0,t-PatternGeometry.GUARD_TICKS);
        double force=broken || move==0?0:move==14?.55:move==5?.72:rapid?.6:1;
        double wind=force*pulse(contact,move==14?-10:-16,-5,-.6);
        double drive=force*pulse(contact,-5,0,5);
        double kick=force*pulse(contact,0,3,move==14?10:11);
        if(move==303) {
            // Recoil settles before the next draw, even between the mirror seed and the bolt.
            wind=force*pulse(contact,-6,-3,-.5);
            drive=force*pulse(contact,-3,0,3);
            kick=force*pulse(contact,0,2,6);
        } else if(move==305) {
            wind=0;
            drive=force*(t<3?1:.53)*pulse(contact,-2.9,0,2);
            kick=force*(t<3?1:.52)*pulse(contact,0,1,2.97);
        }
        double dive=air?switch(move) {
            case 4,104 -> ease((t-PatternGeometry.plungeLaunch(move)+3)/5);
            case 18 -> ease((t-PatternGeometry.RIDER_DIVE+3)/6);
            default -> 0;
        }:0;
        double gait=t*(air?(orbit?.54:.438):.096);
        double lift=cos(gait);
        float bank=(float)(turn*(.424+.084*sin(t*.157)+.048*sin(gait)-.112*kick+.056*wind));
        float pitch=air?(float)(-.026+.071*sin(gait-.6)+.204*wind-.116*drive+.095*kick-.738*dive):0;
        double seat=broken?-.24:air?.193+.107*lift+.11*wind-.072*drive:-.09*wind-.044*drive;
        float body=broken?-.72f:(float)((air?(orbit?-.414:-.301):-.085)
                +.019*sin(t*.17)+.17*wind-.157*drive+.164*kick+.23*dive);
        float helmet=broken?.04f:air?(float)(-.063-body*.84):-.064f;
        float sweep=move==5?(float)(.988*ease(t/14)-2.20*ease((t-PatternGeometry.SWEEP_START)
                /(double)(PatternGeometry.SWEEP_HIT-PatternGeometry.SWEEP_START)))
                :(float)(-turn*(.55+.13*drive-.125*wind-.072*kick));
        // The shaft passes above the mane when reaching across the horse, not through its head.
        double high=turn>0?1:0, liftGrip=move==5?ease((t-9)/7):0;
        Vec3 hand=air?new Vec3(.484-.342*wind+.156*drive-.295*kick-.095*high,
                .792+.444*high+.16*wind+.054*drive+.126*kick,
                -.769-.035*wind-(turn<0?.06:.063*high)):new Vec3(.541-.258*wind+.127*drive-.141*kick,
                .626+.154*wind+.071*kick+.25*liftGrip,-.69-.046*wind);
        // Carry the back spike outside the rider's right hip. Turn the waist for the slash.
        float yaw=air?(float)(-turn*(.318+.075*drive-.081*wind)):move==6?-.107f:.23f;
        float tilt=broken?-.32f:air?(float)(.191+.212*high+.306*wind-.108*drive+.228*kick-.196*dive)
                :(float)((move==5 || move==6?.107+.085*liftGrip:.49+.028*sin(t*.104))+.22*wind-.115*drive+.127*kick);
        return new Rig(gait,seat,bank,pitch,sweep,body,helmet,hand,yaw,tilt,wind,drive,kick,air?1:0,broken?1:0,0,0);
    }

    private static Rig at(ApocalypseKnight k) {
        return rig(k,k.tickCount);
    }
    static Vec3 point(ApocalypseKnight k) {
        Rig r=at(k);
        return r.world(r.point(),k.position(),k.getYRot());
    }
    static Vec3 visor(ApocalypseKnight k) {
        Rig r=at(k);
        Vec3 mask=new Vec3(.31,.18,0).zRot(-r.helmet).add(.061,.95,0);
        return r.world(r.rider(mask),k.position(),k.getYRot());
    }
    static Vec3 shield(ApocalypseKnight k) {
        Rig r=at(k);
        return r.world(r.rider(r.shieldCenter()),k.position(),k.getYRot());
    }
    static Vec3 point(Vec3 pos,float yaw,float time,boolean air,int move,float age) {
        Rig r=rig(air,false,time,move,age);
        return r.world(r.point(),pos,yaw);
    }
}
