package dev.twf.finalboss.boss;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static java.lang.Math.*;

/** All time values are in server ticks. Bone pivots are in sixteenths of a block. */
final class GarrisonModelPose {
    private final GarrisonModels.Frame rig;
    private final PoseStack p;
    private final GarrisonMob mob;
    private final double t, age, duration, walk, phase, look, pitch;
    private final boolean main, alt, broken, rest, fromMain, fromAlt;
    private static final String[] LEGS={"leg0","leg1","leg2","leg3","leg4","leg5","leg6","leg7"};
    private static final String[] SPINES={"spine0","spine1","spine2","spine3","spine4"};
    private static final String[] PINS={"pin0","pin1","pin2"};

    GarrisonModelPose(GarrisonModels.Frame frame,GarrisonMob mob,float yaw,float partial) {
        this.rig=frame;
        this.mob=mob;
        p=frame.pose;
        t=mob.tickCount+partial+(mob.getId()&63)*1.91;
        age=mob.age()+partial;
        duration=max(1,mob.duration());
        main=mob.action()==1;
        alt=mob.action()==2;
        broken=mob.action()==3;
        rest=broken || mob.action()==4;
        fromMain=rest && mob.lastAction()==1;
        fromAlt=rest && mob.lastAction()==2;
        phase=mob.walkAnimation.position(partial)*.77;
        walk=main || alt || rest ? 0 : min(1,mob.walkAnimation.speed(partial)*1.65);
        look=main || alt ? 0 : toRadians(Mth.clamp(Mth.wrapDegrees(yaw-Mth.rotLerp(partial,mob.yHeadRotO,mob.yHeadRot)),-27,27));
        pitch=toRadians(Mth.clamp(mob.getViewXRot(partial),-24,24));
    }

    void draw() {
        switch(mob.kind()) {
            case GUARD -> guard();
            case HOUND -> hound();
            case RAVEN -> raven();
            case MOTH -> moth();
            case BEETLE -> beetle();
            case SPIDER -> spider();
            case BELL -> bell();
            case FORGE -> forge();
            case GOLEM -> golem();
            case JAILER -> jailer();
            case BEAST -> beast();
        }
    }

    private static double ease(double x) {
        x=max(0,min(1,x));
        return x*x*(3-2*x);
    }
    private double ramp(double start,double end) { return ease((age-start)/(end-start)); }
    private double pulse(double start,double peak,double end) { return ramp(start,peak)*(1-ramp(peak,end)); }
    private double recover(double ticks) { return 1-ramp(duration-ticks,duration); }
    private double slope(double x) { return sin(x)*walk; }
    private void push() { p.pushPose(); }
    private void pop() { p.popPose(); }
    private void move(double x,double y,double z) { p.translate(x,y,z); }
    private void turn(double x,double y,double z) {
        if(z!=0) p.mulPose(Axis.ZP.rotation((float)z));
        if(y!=0) p.mulPose(Axis.YP.rotation((float)y));
        if(x!=0) p.mulPose(Axis.XP.rotation((float)x));
    }
    private void pivot(double x,double y,double z,double rx,double ry,double rz) {
        move(x,y,z); turn(rx,ry,rz); move(-x,-y,-z);
    }
    private void size(double x,double y,double z,double scale) {
        float k=(float)scale;
        move(x,y,z); p.scale(k,k,k); move(-x,-y,-z);
    }
    private void legs(boolean heavy) {
        for(int i=0;i<2;i++) {
            double s=2*i-1, swing=sin(phase)*s*walk, up=max(0,s*cos(phase))*walk;
            push();
            move(0,up*(heavy?1.85:1.6),swing*(heavy?1.15:1.55));
            pivot(s*(heavy?5.4:2.4),9,0,-swing*(heavy?.29:.41),0,0);
            rig.draw(LEGS[i]);
            pop();
        }
    }
    private void guard() {
        double brace=main?ramp(0,8):rest?1-ramp(4,17):0;
        double lunge=main?ramp(18,22):rest?1-ramp(2,11):0;
        double low=rest?ramp(0,4)*recover(8):0;
        double knock=main?pulse(4,8,11):0;
        legs(false);
        move(0,.22*sin(t*.11)+.42*abs(slope(phase))-brace*.46-lunge*.68,1.3*lunge);
        pivot(0,10,0,.16*lunge,.075*slope(phase)-.17*brace+.27*lunge,0);
        rig.draw("torso");
        push();
        pivot(0,17,0,pitch*.6+.1*low,look+.16*brace-.24*lunge,0);
        rig.draw("helmet");
        pop();
        for(int i=0;i<2;i++) {
            int side=2*i-1;
            push();
            pivot(side*3,10,-3,.15*sin(t*.15+side)+.18*walk+.44*lunge,0,.06*sin(t*.12));
            rig.draw(i==0?"cloth0":"cloth1");
            pop();
        }
        push();
        move(-1.7*low,.7*brace-4.65*knock-3.1*low,-1.6*lunge);
        pivot(-6,15,0,-.13*brace+.32*low,-.44*low,.07*slope(phase));
        rig.draw("arm0");
        rig.draw("shield",knock*.75);
        pop();
        push();
        pivot(6,16,0,.14*slope(phase)+.24*brace-.89*lunge,0,.12*brace);
        move(-2.6*lunge,0,-1.7*brace+3.3*lunge);
        rig.draw("arm1");
        // Compensate the upper-arm pitch so the cutting edge follows the locked lane.
        move(6.45,12,5.55);
        turn(.81*brace+1.31*lunge+.18*low,-.15*brace+.03*lunge,.13*brace);
        p.scale(1,(float)(1+1.06*lunge),1);
        move(-6.45,-12,-5.55);
        rig.draw("bill",.46*brace+.54*lunge);
        pop();
    }
    private void hound() {
        double ready=main?ramp(0,10)*(1-ramp(19,23)):0;
        double leap=main?pulse(20,24,30):0;
        double plunge=main?ramp(26,30):fromMain?recover(7)*(broken?1:.54):0;
        double rake=alt?pulse(0,11,16):0;
        double swipe=alt?ramp(12,16):fromAlt?1-ramp(0,10):0;
        double bow=ready+plunge;
        // Diagonal pairs stride together. The server owns the actual jump arc.
        for(int i=0;i<4;i++) {
            int side=i%2*2-1;
            boolean front=i<2;
            double angle=phase*1.21+(front?0:PI);
            double step=slope(angle)*side;
            double paw=i==1?rake:0;
            push();
            move(0,max(0,cos(angle)*side)*walk*1.95+leap*.9+paw*1.63,
                    (front?1:-1)*(1.7*bow+2*leap)+step*1.32+swipe*1.95);
            pivot(side*3,8.6,front?3.65:-6,
                    -.38*step+(front?-1:1)*(.19*bow+.63*leap)-1.06*paw-.24*swipe,0,side*.11*bow);
            rig.draw(switch(i){case 0->"fore0";case 1->"fore1";case 2->"hind0";default->"hind1";});
            pop();
        }
        move(0,.2*sin(t*.15)+.61*abs(slope(phase*1.21))-1.67*bow,0);
        pivot(0,9,0,.23*bow-.14*leap-.1*rake,0,.07*slope(phase));
        rig.draw("body");
        for(int i=0;i<5;i++) {
            double rise=main?ramp(5+i,10+i):rest?1-ramp(0,11):0;
            push();
            pivot(0,12.6,5-i*2.62,.57*rise,0,.18*rise*(i%2*2-1));
            rig.draw(SPINES[i],rise*.62);
            pop();
        }
        push();
        pivot(0,10,6,pitch*.31-.11*bow+.19*plunge+.12*leap,look,swipe*.24);
        rig.draw("head");
        pivot(0,8.1,10.8,.04+.035*sin(t*.38)+.48*leap+.21*rake+.23*ready,0,0);
        rig.draw("jaw");
        pop();
        push();
        pivot(0,11,-7.4,.16*sin(t*.12)+.26*ready-.3*leap,.35*sin(t*.16),0);
        rig.draw("tail");
        pivot(1,14.3,-12.7,.23*sin(t*.12-.6),.39*sin(t*.16-.65),0);
        rig.draw("tip");
        pop();
    }
    private void raven() {
        double landing=rest?ramp(0,8)*recover(7):0;
        double pull=main?ramp(0,14):rest?1-ramp(0,4):0;
        double recoil=rest?pulse(0,2,6):0;
        double beat=sin(t*.51)+.24*sin(t*1.02);
        move(0,(3.94+.75*sin(t*.27))*(1-landing)-5.89*landing,-recoil*1.2);
        pivot(0,12,0,.12*walk-.21*recoil,0,.055*sin(t*.19)*(1-landing));
        rig.draw("body",pull*.53);
        rig.draw("claws");
        push();
        pivot(0,13,2,.6*pitch+.13*sin(t*.19)*(1-pull),look,landing*.12);
        rig.draw("head",pull*.35);
        pop();
        push();
        pivot(0,10,-2,.12*sin(t*.24)*(1-landing)+1.06*landing-.14*pull,0,.11*sin(t*.18));
        rig.draw("tail",pull*.85);
        pop();
        for(int i=0;i<2;i++) {
            int side=2*i-1;
            double fan=(.27*beat*(1-pull)-.09*pull)*(1-landing)-.24*landing;
            double fold=.18*(1-pull)+1.14*landing;
            push();
            pivot(2*side,13,0,0,side*fold,side*fan);
            rig.draw(i==0?"wing0":"wing1",.28*pull);
            pop();
            if(pull>0) bowstring(side,fan,fold,pull);
        }
    }
    // Rotate and resize the bind-pose string around its moving midpoint. Both
    // ends stay attached to their respective bow arm and the central nock.
    private void bowstring(int side,double fan,double fold,double pull) {
        var outer=new Vector3f(side*17.82f,16.76f,.02f);
        var inner=new Vector3f(0,10,-3.62f);
        var tip=new Vector3f(outer).sub(side*2,13,0)
                .rotateY((float)(side*fold)).rotateZ((float)(side*fan)).add(side*2,13,0);
        var nock=new Vector3f(0,10,(float)(1-6*pull));
        var start=new Vector3f(outer).sub(inner);
        var now=new Vector3f(tip).sub(nock);
        float ratio=now.length()/start.length();
        push();
        move((tip.x+nock.x)*.5,(tip.y+nock.y)*.5,(tip.z+nock.z)*.5);
        p.mulPose(new Quaternionf().rotationTo(start.normalize(),now.normalize()));
        p.scale(ratio,ratio,ratio);
        move(-(outer.x+inner.x)*.5,-(outer.y+inner.y)*.5,-(outer.z+inner.z)*.5);
        rig.draw(side<0?"string0":"string1",pull);
        pop();
    }
    private void moth() {
        double cast=main?ramp(0,8):alt?ramp(0,15):rest?1-ramp(0,5):0;
        double droop=broken?ramp(0,6)*recover(8):0;
        double hover=sin(t*.24);
        move(0,(4.87+.75*hover)*(1-droop)-.62*droop,0);
        pivot(0,13,1,walk*.11-.15*cast,look*.45,.042*sin(t*.18));
        rig.draw("thorax");
        push();
        pivot(0,14,1.4,-.09*hover-.46*cast,0,.09*sin(t*.16));
        size(0,10,1.4,1+cast*(.18+.036*sin(t*.7)));
        rig.draw("lamp",broken?-.73:.46*cast);
        pop();
        for(int i=0;i<2;i++) {
            int side=2*i-1;
            push();
            pivot(side*.84,18.5,1.9,.12*sin(t*.24+side),0,-side*(.08*sin(t*.32)+.3*droop));
            rig.draw(i==0?"feeler0":"feeler1");
            pop();
            push();
            pivot(side*2.89,12.94,.92,.22*sin(t*.23+side)+walk*.29,0,.15*sin(t*.22-side*.4));
            rig.draw(i==0?"silk0":"silk1");
            pop();
            for(int u=0;u<2;u++) {
                double beat=sin(t*.63+u*.78);
                double sweep=(.29*beat+.16)*(1-.75*cast)*(1-droop)+.55*droop;
                double glow=main?ramp(2+(u*2+i)*8,8+(u*2+i)*8):cast;
                push();
                pivot(1.5*side,14,u==1?.18:-1.32,0,side*sweep,side*(.06*beat-.53*droop*(u==1?1:.46)));
                rig.draw(u==1?(i==0?"upper0":"upper1"):(i==0?"lower0":"lower1"),
                        broken?-.78:main?glow*1.12-.55:glow*.37);
                pop();
            }
        }
    }

    private void beetle() {
        double wind=main?ramp(0,18):0;
        double fall=main?ramp(18,26):broken?1-ramp(0,4):0;
        double tuck=main?ramp(0,12):broken?1-ramp(1,9):0;
        double flip=broken?ramp(0,8)+ramp(duration-8,duration):0;
        double roll=PI*flip;
        // Take the bell around the rim, then balance it on its handle.
        move(0,abs(sin(roll))*4.82+.1*(1-cos(roll))-1.19*fall,0);
        pivot(0,7,0,0,0,roll+.055*sin(t*.42)*sin(roll*.5));
        for(int i=0;i<6;i++) {
            int side=i<3?-1:1;
            double a=phase*1.6+PI*(i%2);
            double kick=broken?sin(t*.74+i*2.8)*.28:0;
            push();
            move(0,walk*max(0,cos(a))*1.2+tuck*1.2,slope(a)*.76);
            pivot(side*3.5,2.94,3.09*(i%3-1)-.25,0,-side*slope(a)*.23,side*(.45*tuck+kick));
            rig.draw(LEGS[i]);
            pop();
        }
        rig.draw("belly",broken?.34+.17*sin(t*.5):0);
        push();
        move(0,.14*sin(t*.14)+wind*2.75*(1-fall)-2.68*fall,0);
        pivot(0,5,-1.48,.04*slope(phase),0,.04*wind*sin(t*1.6));
        rig.draw("bell");
        rig.draw("rim",wind*.75+fall*.29);
        pop();
        push();
        move(0,1.18*tuck,-2.11*tuck);
        pivot(0,3,4,.3*pitch,look*.72,0);
        rig.draw("head");
        for(int i=0;i<2;i++) {
            int side=i*2-1;
            push();
            pivot(side*2.47,2.2,8,.05,side*(.13*sin(t*.27)-.28*tuck),0);
            rig.draw(i==0?"jaw0":"jaw1");
            pop();
        }
        pop();
    }

    private void spider() {
        double prone=broken?ramp(0,6)*recover(9):0;
        double cast=main?ramp(0,12):fromMain?1-ramp(0,6):0;
        double contract=main?ramp(52,72):fromMain?1-ramp(0,6):0;
        double needle=alt?ramp(0,12):fromAlt?1-ramp(0,6):0;
        double recoil=fromAlt?pulse(0,3,8):0;
        // Paired front feet rise to bracket the needle. The support legs spread
        // out when the silk gives way, keeping their toe tips near the floor.
        for(int i=0;i<8;i++) {
            int side=i<4?-1:1, n=i%4;
            double a=phase*1.33+n*2.59+(side==-1?PI:0);
            double reach=n==0?needle:0;
            push();
            move(side*1.13*prone,max(0,cos(a))*walk*1.86-prone,1.44*slope(a));
            pivot(side*4.03,6,5.2-2.92*n,
                    -.72*reach-.14*contract*(n==0?1:0),
                    side*(-.26*slope(a)-.44*reach+.12*cast*(n-1.5)),
                    side*(.055*prone+.06*cast*sin(t*.36+n)));
            rig.draw(LEGS[i]);
            pop();
        }
        move(0,.18*sin(t*.1)+.37*abs(slope(phase))-1.32*prone+.73*needle,-recoil*1.26);
        pivot(0,6,1,.08*cast-.23*needle+.21*recoil,0,.04*slope(phase));
        rig.draw("body");
        push();
        pivot(0,6,-.8,.055*sin(t*.13)+.22*cast-.32*contract-.27*prone,0,0);
        rig.draw("abdomen",prone*.91);
        pop();
        push();
        pivot(0,6,4,.27*pitch-.08*needle,look*.68,0);
        rig.draw("head",needle*.6);
        for(int i=0;i<2;i++) {
            int side=i*2-1;
            push();
            pivot(side*3.31,4.24,8.76,.16*sin(t*.23+side)-.75*needle,0,side*(.12+.39*needle+.28*prone));
            rig.draw(i==0?"fang0":"fang1");
            pop();
        }
        pop();
        for(int i=0;i<3;i++) {
            if(main && age>=4*i) continue;
            boolean lost=(mob.brokenMask()&(1<<i))!=0;
            double emerge=fromMain ? lost?ramp(duration-11,duration-1):ramp(2*i,11+2*i):1;
            if(emerge<.01) continue;
            double x=(i-1)*7.66, z=i==1?-5.74:-4.35;
            push();
            move(0,.32*sin(t*.15+i)-4.75*(1-emerge)+needle*1.02,0);
            pivot(x,13,z,.1*sin(t*.09+i),0,.06*sin(t*.17+i)+(i-1)*.24*prone);
            size(x,13,z,emerge);
            rig.draw(PINS[i],main?.75:needle*.46);
            pop();
        }
    }

    private void bell() {
        double high=main?ramp(0,16)*(1-ramp(25,30)):0;
        double low=main?ramp(32,48):fromMain?1-ramp(0,10):0;
        double together=alt?ramp(0,19)*(1-ramp(51,56)):0;
        double first=main?pulse(22,26,31):alt?pulse(26,30,35):0;
        double last=main||alt?ramp(51,56):rest?1-ramp(0,7):0;
        double drop=broken?ramp(0,9)*recover(10):0;
        double ring=first+last;
        double bob=.65+.56*sin(t*.108)+.42*abs(slope(phase));
        move(0,bob*(1-drop),0);
        push();
        pivot(0,13,0,.19*drop,0,.24*sin(t*.16)*(1+ring)+.39*ring);
        rig.draw("pendulum",drop*.74+ring*.48);
        pop();
        push();
        move(0,5.3*drop+.81*ring,0);
        pivot(0,12,0,.05*walk,.14*sin(t*.1)+.17*ring,0);
        size(0,12,0,1+.091*ring);
        rig.draw("habit",ring*.58);
        pop();
        push();
        // At the opening the whole crescent slips off the shoulders and lands flat.
        move(0,-21.1*drop,-3*drop);
        pivot(1.8,23,-5,-PI*.5*drop,0,.075*sin(t*.12)+.24*first-.31*last);
        rig.draw("moon",drop>0?-.69*drop:.37*ring);
        pop();
        pivot(0,13,0,.19*drop+.068*walk,0,.046*sin(t*.09));
        rig.draw("torso");
        push();
        pivot(0,23,0,.64*pitch+.26*drop+.09*ring,look,0);
        rig.draw("hood");
        pop();
        for(int i=0;i<2;i++) {
            int side=2*i-1;
            double raise=(i==1?high:0)+together;
            double lower=(i==0?low:0);
            double hit=alt||fromAlt?ring:i==1?first:last;
            push();
            pivot(side*4,19,-5,.16*sin(t*.13+side)+.17*walk,0,.08*side*sin(t*.1));
            rig.draw(i==0?"veil0":"veil1");
            pop();
            push();
            move(side*(1.4*drop+.77*raise),raise*3.23-lower*3.6-.9*hit,0);
            pivot(side*7.2,20,0,-.41*raise+.17*lower-.27*hit,0,side*(.14*raise+.39*drop));
            rig.draw(i==0?"arm0":"arm1");
            pivot(side*8.3,15.7,6.4,.34*raise+.42*hit,0,side*(.11*sin(t*.14)-.13*raise+.73*hit));
            rig.draw(i==0?"mallet0":"mallet1",.42*(raise+lower)+hit*.57);
            pop();
        }
    }

    private void forge() {
        double raised=main?ramp(0,20)*(1-ramp(32,38)):0;
        double slam=main?pulse(32,38,49):0;
        double charge=main?ramp(42,52):fromMain?1-ramp(0,9):0;
        double open=broken?ramp(0,8)*recover(10):0;
        double shoulder=alt?ramp(0,12):fromAlt?1-ramp(1,12):0;
        double sweep=alt?ramp(24,32):fromAlt?1-ramp(1,12):0;
        legs(true);
        move(0,.2*sin(t*.1)+.59*abs(slope(phase))+.83*raised-2.85*slam-1.35*open,0);
        pivot(0,11,0,-.13*raised+.23*slam+.11*open,.083*slope(phase)-.5*shoulder+1.09*sweep,0);
        rig.draw("torso");
        rig.draw("back",charge*.33);
        push();
        pivot(0,21,-5,.04*sin(t*.12),0,.063*sin(t*.12)+.24*shoulder-.56*sweep);
        size(0,21,-5,1+.043*raised+.072*charge);
        rig.draw("sun",open>0?-.64*open:raised*.38+charge*.61);
        pop();
        push();
        pivot(0,23,1,.46*pitch+.17*slam+.22*open,look+.29*shoulder-.63*sweep,0);
        rig.draw("helmet");
        pop();
        push();
        double heat=charge*(.77+.21*sin(t*.55))+.4*open;
        size(0,18.8,5,1+.35*heat+.44*open);
        rig.draw("hearth",main && age<42?-.88:heat);
        pop();
        for(int i=0;i<2;i++) {
            int side=2*i-1;
            // From the wearer's perspective the right fist is on local -X.
            double swipe=i==0?shoulder:0;
            push();
            move(side*(2.4*open+.76*charge),0,0);
            pivot(side*8.15,19,5,0,side*(open*.88+charge*.31),side*.21*open);
            rig.draw(i==0?"gate0":"gate1");
            pop();
            push();
            move(side*.68*open,.45*side*sin(t*.107)+2.12*swipe,1.5*slam);
            pivot(side*12,22,0,.24*side*slope(phase)-2.31*raised-.3*slam-1.19*swipe,
                    i==0?sweep*.77:0,side*(.13*raised+.18*open));
            rig.draw(i==0?"arm0":"arm1",swipe*.44);
            move(0,-2.92*slam,1.75*slam);
            pivot(side*14,17,1,.31*raised-.11*slam,0,0);
            rig.draw(i==0?"hammer0":"hammer1",raised*.55+slam*.55+swipe*.39);
            pop();
        }
    }

    private void golem() {
        double asleep=mob.sealed()?1:0;
        double pull=main?ramp(0,8)*(1-ramp(20,31)):0;
        double raise=main?ramp(20,32)*(1-ramp(33,38)):0;
        double impact=main?pulse(33,38,47):0;
        double burst=main?ramp(39,50):fromMain?1-ramp(0,10):0;
        double draw=alt?ramp(0,10)*(1-ramp(19,27)):0;
        double throwChain=alt?ramp(18,28):fromAlt?1-ramp(1,12):0;
        double exhausted=broken?ramp(0,8)*recover(10):0;
        double pulse=sin(t*.095),shift=slope(phase*.78);
        for(int i=0;i<2;i++) {
            int s=2*i-1;
            push();
            move(0,max(0,cos(phase*.78)*s)*walk*2.52,shift*s*2.31);
            pivot(6.4*s,15,0,-.24*shift*s,0,s*.057*exhausted);
            rig.draw(LEGS[i]);
            pop();
        }
        move(0,.26*pulse+.61*abs(shift)-2.4*exhausted-1.95*impact,1.14*impact);
        pivot(0,17,0,.14*impact-.095*raise+.13*exhausted,
                .093*shift-.18*draw+.15*throwChain,.03*shift);
        rig.draw("body");
        push();
        pivot(0,34,1.54,.51*pitch+.29*asleep+.26*exhausted-.11*pull,look*.84,0);
        rig.draw("head",asleep>0?-.61:.34*pull);
        pop();
        push();
        // The broken padlock bows away from the breastplate, exposing its keyway.
        move(0,1.34*pull+.46*burst-2.14*exhausted,.58*pull+2.43*exhausted);
        pivot(0,27,8.15,.18*exhausted,0,.09*pull*sin(t*.46)+.26*exhausted);
        size(0,27,8.15,1+.068*pull+.12*exhausted);
        rig.draw("lock",asleep>0?-.27+.12*pulse:pull*.61+burst*.65+exhausted*.48);
        pop();
        push();
        move(0,1.38*raise-5.06*exhausted,-.77*exhausted);
        pivot(0,34,-5.61,-.47*exhausted+.05*pull,0,.09*burst*sin(t*.43));
        rig.draw("shackle",exhausted>0?-.83*exhausted:.47*raise+.51*burst);
        pop();
        for(int i=0;i<2;i++) {
            int side=2*i-1;
            double thrust=i==0?throwChain:0;
            double spin=side*(.22*pull+.16*raise+.32*burst-.09*asleep);
            push();
            pivot(side*14.9,30.72,.2,.12*shift*side-.27*pull-.78*raise-.24*impact-.34*thrust,
                    -.28*side*pull,spin*.33);
            rig.draw(i==0?"arm0":"arm1",.37*raise+.46*impact);
            // A glowing joint separates the stone gauntlet from the shoulder.
            move(-side*(3.14*pull+7.21*thrust+1.26*asleep),
                    .48*side*sin(t*.14)-2.55*impact+1.83*pull+1.44*raise,2.14*pull+5.71*thrust);
            pivot(side*18.9,23,2,.18*shift*side-.88*raise+.34*impact-.76*thrust+.31*draw,
                    -.19*side*pull,spin);
            rig.draw(i==0?"fist0":"fist1",.33*pull+.69*impact+thrust*.51);
            pivot(side*25.75,20.44,2.6,.19*sin(t*.15+side)+.76*raise+.56*thrust,
                    0,.18*side*sin(t*.19)+side*(.61*burst+.44*impact));
            rig.draw(i==0?"chain0":"chain1",burst*.84+thrust*.59);
            pop();
        }
    }

    private void jailer() {
        double asleep=mob.sealed()?1:0;
        double gather=main?ramp(0,14)*(1-ramp(20,26)):0;
        double blink=main?pulse(18,22,26):0;
        double strike=main?pulse(24,30,38):0;
        double thunder=main?ramp(31,43):fromMain?1-ramp(0,7):0;
        double cross=alt?ramp(0,15)*(1-ramp(31,38)):0;
        double release=alt?ramp(31,38):fromAlt?1-ramp(0,10):0;
        double stun=broken?ramp(0,7)*recover(9):0;
        double bow=.31*stun+.18*asleep;
        double effort=gather+cross, stride=slope(phase*1.1);
        if(blink>0) p.scale((float)(1-.69*blink),(float)(1+.09*blink),(float)(1-.69*blink));
        for(int i=0;i<2;i++) {
            int side=i*2-1;
            push();
            move(side*.57*effort,max(0,side*cos(phase*1.1))*walk*2.11,
                    side*(1.84*stride+1.61*strike));
            pivot(side*3.12,14,side*1.8,-side*(.31*stride+.21*strike),0,side*.11*effort);
            rig.draw(LEGS[i]);
            pop();
        }
        move(0,.23*sin(t*.15)+.43*abs(stride)-1.66*effort-2.18*strike-1.7*stun,2.31*strike);
        pivot(0,15,0,.27*strike-.12*cross+.38*bow,.18*stride-.48*gather+.31*strike,.14*thunder);
        rig.draw("body");
        rig.draw("heart",.33*effort+.41*strike+stun*.78);
        push();
        pivot(0,27,0,.75*pitch+bow-.12*strike,look+.26*gather-.18*strike,0);
        rig.draw("head",asleep>0?-.74:.59*blink+.27*effort);
        pop();
        push();
        pivot(0,27,-3,.12*sin(t*.12)+.32*strike,0,.23*gather);
        rig.draw("mantle");
        pop();
        for(int i=0;i<2;i++) {
            int s=i*2-1;
            double jab=i==0?strike:0;
            double lift=i==1?thunder:0;
            push();
            pivot(3.4*s,16,-3,.12*sin(t*.16+s)+.41*walk+.77*strike,0,
                    s*(.1*sin(t*.12+s)+.28*release+.21*effort));
            rig.draw(i==0?"tail0":"tail1");
            pop();
            push();
            pivot(4.67*s,20,-5.26,-.31*strike+.19*lift,0,s*(.17*sin(t*.15)+.34*effort-.64*stun));
            rig.draw(i==0?"arc0":"arc1",stun>0?-.83:.63*effort+.45*thunder+.31*strike);
            pop();
            push();
            double reach=.31*stride*s-.89*jab-.71*lift-.18*cross+.14*stun;
            pivot(s*7.97,25.5,0,reach,.11*s*effort,
                    s*(.19*release+.12*gather+.18*lift-.12*asleep));
            move(-s*(2.57*cross+2.44*jab),0,2.47*jab);
            rig.draw(i==0?"arm0":"arm1");
            // The wrists compensate the shoulder on the forward thrust so the
            // thrusting edge remains parallel to the illuminated ground lane.
            pivot(s*8.65,16.74,5.92,
                    -reach+.31+.08*s+.05*sin(t*.14+s)-.67*effort-.63*jab-1.54*lift+.15*stun,
                    s*(.54+.28*release-.93*cross-.78*jab-.66*asleep-.15*gather),s*.13);
            rig.draw(i==0?"blade0":"blade1",.51*effort+.64*jab+.55*release+.49*lift);
            pop();
        }
    }

    private void beast() {
        double sleep=mob.sealed()?1:0;
        double inhale=main?ramp(0,14)*(1-ramp(20,26)):0;
        double spit=main?pulse(20,26,34):0;
        double siphon=main?pulse(31,45,53):0;
        double feed=main && mob.progress()>0 ? pulse(46,55,64):0;
        double roar=main?ramp(54,64):fromMain?1-ramp(0,9):0;
        double rear=alt?ramp(0,19)*(1-ramp(23,30)):0;
        double plant=alt?ramp(23,30):fromAlt?1-ramp(0,10):0;
        double down=broken?ramp(0,8)*recover(9):0;
        double breath=sin(t*.117);
        double lean=.107*down+.098*sleep+.11*spit-.19*rear+.12*plant;
        for(int i=0;i<4;i++) {
            int s=i%2*2-1;
            double a=phase*1.12+(i<2?0:PI);
            double step=slope(a)*s;
            double up=i<2?rear:0;
            push();
            move(s*(1.05*down+.82*plant),max(0,s*cos(a))*walk*2.31+up*2.5,
                    step*2.29+(i<2?1:-1)*(1.42*down+1.91*plant));
            pivot(s*(i<2?9.27:7.96),14,i<2?8.32:-10.58,
                    -.27*step-.36*up,0,s*(.15*down+.08*plant));
            rig.draw(LEGS[i]);
            pop();
        }
        move(0,.29*breath+.68*abs(slope(phase*1.12))-2.14*down-1.72*plant+1.34*rear,
                2.4*spit+1.74*siphon);
        pivot(0,13,0,lean,0,.039*slope(phase*1.12));
        rig.draw("body",.39*feed);
        for(int i=0;i<5;i++) {
            double bloom=main?pulse(5+i*2,18+i,31+i)+pulse(33+i,46+i,58+i):rear;
            push();
            pivot(0,21.68-i*.36,7.16-i*5.01,.55*bloom-.47*down,0,.09*sin(t*.18+i*.9));
            rig.draw("crest"+i,.43*bloom);
            pop();
        }
        push();
        pivot(0,15,10,.49*pitch-.22*inhale-.21*siphon-.19*roar+.07*down,look*.78,.04*breath);
        rig.draw("head",sleep>0?-.29:.19*roar);
        push();
        size(0,10.49,14.35,1+.14*breath+.39*inhale+.35*feed+.21*down);
        rig.draw("sac",.72*feed+.54*down);
        pop();
        pivot(0,11.81,14.7,.07+.057*breath+.49*spit+.56*siphon+.34*roar+.07*down,0,0);
        rig.draw("jaw",feed*.74+.31*spit);
        pop();
        for(int i=0;i<2;i++) {
            int s=i*2-1;
            push();
            pivot(s*5.24,19,6,.12*breath-.36*inhale+.32*spit+.31*plant,
                    s*.13*siphon,-s*(.25*siphon+.23*rear+.32*down));
            rig.draw(i==0?"vine0":"vine1",.28*siphon+.29*rear);
            size(s*13.2,25.82,3.43,1+.084*breath+.24*inhale+.19*feed);
            rig.draw(i==0?"fruit0":"fruit1",.59*inhale+.5*feed+.39*roar);
            pop();
        }
        push();
        pivot(0,15.5,-12.4,.15*sin(t*.16)-.35*down+.41*rear,.38*sin(t*.116),0);
        rig.draw("tail");
        pivot(5.2,16.2,-23.71,.18*sin(t*.16-1),.45*sin(t*.116-.88),0);
        rig.draw("club",.39*inhale+.35*rear);
        pop();
    }
}
