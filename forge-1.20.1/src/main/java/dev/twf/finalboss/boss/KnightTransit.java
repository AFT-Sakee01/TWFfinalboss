package dev.twf.finalboss.boss;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** A short, non-attacking move. The server moves the entity; MOVE carries one pose blend to clients. */
final class KnightTransit {
    static final int RISE=1, LAND=2, BANK=3, SHIFT=4, LINK=5;
    private static final int MARK=1<<30, BROKEN=1<<29;
    // Six bits per skill including the six negative co-op motion identifiers.
    private static int code(int id) {
        if(id==19) return 62;
        if(id==-108) return 63;
        if(id<0) return 40-id;
        return id>=301?id-266:id>=200?id-173:id>=101?id-82:id;
    }
    private static int skill(int c) {
        if(c==62) return 19;
        return c==63?-108:c>40?40-c:c>=35?c+266:c>=27?c+173:c>=19?c+82:c;
    }
    static boolean active(int m) { return m>=MARK; }
    static int kind(int m) { return m&7; }
    static int duration(int m) { return m>>3&63; }
    static int startAge(int m) { return m>>9&255; }
    static int from(int m) { return skill(m>>17&63); }
    static int to(int m) { return skill(m>>23&63); }
    static boolean broken(int m) { return (m&BROKEN)!=0; }
    private static double smooth(double t) { t=Mth.clamp(t,0,1); return t*t*(3-2*t); }
    private static double arc(double a) { return atan2(sin(a),cos(a)); }
    private static double angle(Vec3 v) { return atan2(v.z,v.x); }
    private static float bearing(Vec3 d) { return (float)toDegrees(atan2(-d.x,d.z)); }
    private static Vec3 tangent(double yaw) {
        return new Vec3(-sin(toRadians(yaw)),0,cos(toRadians(yaw)));
    }

    final int move, ticks, target, style;
    final boolean fracture;
    private final Vec3 start, end, carry, aim;
    private final float initial;
    private final double a0, da, v0, v1;
    private int elapsed;

    private KnightTransit(ApocalypseKnight k,int style,int from,int age,int target,int ticks,
                          Vec3 end,Vec3 aim,boolean fracture) {
        this.style=style; this.ticks=ticks; this.target=target; this.fracture=fracture;
        move=MARK | (fracture?BROKEN:0) | style | ticks<<3 | min(age,255)<<9 | code(from)<<17 | code(target)<<23;
        start=k.position(); initial=k.getYRot(); this.end=end; this.aim=aim;
        var d=start.subtract(k.center());
        a0=angle(d);
        double delta=arc(angle(end.subtract(k.center()))-a0);
        int sign=KnightOrbit.direction(from);
        if(style==BANK && sign==KnightOrbit.direction(target) && delta*sign<0) delta+=sign*PI*2;
        da=delta;
        // Match angular velocity on both sides, including the turns where the rider doubles back.
        v0=style==BANK?ticks*arc(angle(KnightOrbit.offset(from,k.radius(),age+.5))-
                angle(KnightOrbit.offset(from,k.radius(),age-.5))):0;
        v1=style==BANK?ticks*arc(angle(KnightOrbit.offset(target,k.radius(),-.5))-
                angle(KnightOrbit.offset(target,k.radius(),-1.5))):0;
        carry=sign==0?Vec3.ZERO:tangent(initial).scale(min(8,start.distanceTo(end)*.32));
    }

    static boolean airEntry(int id) {
        return switch(id) {
            case 1,2,3,4,7,8,9,10,13,14,15,16,18,101,104,107,108,301,302,303,304,305,306 -> true;
            default -> id>=200 && id<=207;
        };
    }
    static KnightTransit enter(ApocalypseKnight k,int target,int from,int age,int duration) {
        Vec3 c=k.center(),foot=k.clamp(k.focus().position(),0);
        int r=k.radius(),d=r+12;
        // Finish on the sample *before* release. Repeating sample zero at the seam
        // would freeze the mount for a tick and interrupt the gallop on every change.
        if(KnightOrbit.direction(target)!=0) {
            if(KnightOrbit.direction(from)!=0 && k.flying()) {
                double side=(angle(k.position().subtract(c))+PI*.5)/(PI*.5);
                int dir=KnightOrbit.direction(from);
                boolean same=dir==KnightOrbit.direction(target);
                k.orbitQuarter=(int)round(side+(same?dir*.92:0));
                duration=same?max(21,(int)round(abs(k.orbitQuarter-side)*26)):26;
                return new KnightTransit(k,BANK,from,age,target,duration,c.add(KnightOrbit.path(k,target,-1)),
                        KnightOrbit.heading(k,target,-1),false);
            }
            k.orbitQuarter=0;
        }
        Vec3 dest=target<0?c.add(0,0,-4):switch(target) {
            case 1,101,18 -> c.add(0,10,-d);
            case 2 -> c.add(-d,8,-r);
            case 3 -> c.add(-d,8,foot.z-c.z);
            case 4,104 -> c.add(0,18,-4);
            case 7,107,14,302,304,305 -> c.add(KnightOrbit.path(k,target,-1));
            case 8,108 -> c.add(0,12,-d);
            case 9 -> c.add(foot.x-c.x,8,foot.z>=c.z?d:-d);
            case 10 -> c.add(0,9,-d);
            case 13 -> c.add(-d,9,0);
            case 15 -> c.add(d,9,0);
            case 16 -> c.add(0,15,0);
            case 301,303,306 -> c.add(0,11,-r-14);
            case 200,201,202,203,204,205,206,207 -> c.add(0,9,0);
            default -> k.flying()?k.arena.nearestDeck(k.landing(),1.025):k.position();
        };
        boolean air=dest.y>c.y+.1;
        int style=air?(k.flying()?LINK:RISE):k.flying()?LAND:SHIFT;
        Vec3 aim=KnightOrbit.direction(target)!=0?KnightOrbit.heading(k,target,-1):
                target<0 || target>=301?c.subtract(dest):null;
        if(duration==0) duration=air?max(14,min(32,(int)ceil(k.position().distanceTo(dest)*.65)+6)):
                max(8,(int)ceil(k.position().distanceTo(dest)*1.15));
        return new KnightTransit(k,style,from,age,target,duration,dest,aim,false);
    }
    static KnightTransit settle(ApocalypseKnight k,int from,int age,Vec3 pos,boolean broken) {
        boolean air=k.flying();
        int n=air?max(8,min(37,(int)ceil(k.position().distanceTo(pos)*.78)+6)):max(8,(int)ceil(k.position().distanceTo(pos)*1.3));
        return new KnightTransit(k,air?LAND:SHIFT,from,age,0,n,pos,null,broken);
    }
    static KnightTransit recover(ApocalypseKnight k) {
        return new KnightTransit(k,SHIFT,0,0,0,9,k.position(),null,true);
    }

    private Vec3 circle(ApocalypseKnight k,double u) {
        double turn=da*smooth(u)+u*(1-u)*((1-u)*v0-u*v1);
        double a=a0+turn;
        double lift=pow(sin(PI*u),2);
        double radius=KnightOrbit.radius(k.radius(),a);
        double height=Mth.lerp(smooth(u),start.y,end.y)+(v0*v1<0?7.2:3.8)*lift;
        return new Vec3(k.center().x+cos(a)*radius,height,k.center().z+sin(a)*radius);
    }
    private Vec3 point(ApocalypseKnight k,double u) {
        if(u>=1) return end;
        if(style==BANK) return circle(k,u);
        if(style==LAND) u=min(1,u/.8);
        double p=smooth(u);
        if(style==SHIFT) return start.lerp(end,p);
        double bow=sin(PI*u);
        Vec3 chord=end.subtract(start);
        double reach=style==LINK?1:min(1,chord.length()/9);
        Vec3 side=chord.cross(new Vec3(0,1,0)).normalize().scale(min(3.7,chord.horizontalDistance()*.15));
        Vec3 offset=side.scale(bow*bow).add(carry.scale(3.0*u*(1-u)*(1-u)));
        double lift=(style==RISE?4.6:style==LINK?3.5:2.25)*reach;
        Vec3 pos=start.lerp(end,p).add(offset).add(0,lift*bow*bow,0);
        if(style==RISE && aim!=null && KnightOrbit.direction(target)!=0)
            pos=pos.subtract(aim.scale(3.4*bow*u*u));
        return pos;
    }
    boolean advance(ApocalypseKnight k) {
        double u=(double)++elapsed/ticks;
        Vec3 feet=point(k,u);
        Vec3 focus=k.clamp(k.focus().position(),0);
        Vec3 look=aim==null?focus.subtract(feet):aim;
        float desired=look.horizontalDistanceSqr()<.001?k.getYRot():bearing(look);
        float yaw;
        if(style==BANK) {
            // Follow the wall around the tower; roll through the inside of a direction change.
            double turn=angle(feet.subtract(k.center()))-a0;
            float facing=initial+(float)toDegrees(arc(turn));
            float residual=Mth.wrapDegrees(desired-initial-(float)toDegrees(da));
            yaw=facing+residual*(float)smooth((u-.17)/.66);
        } else {
            double blend=style==LAND?smooth(u/.82):smooth(u);
            yaw=initial+Mth.wrapDegrees(desired-initial)*(float)blend;
            // Do not flip across the +/-180 seam when a target walks behind the saddle.
            yaw=Mth.approachDegrees(k.getYRot(),yaw,24);
        }
        boolean landing=style==LAND;
        boolean air=style!=SHIFT && (!landing || elapsed*5<ticks*4);
        k.travel(feet,yaw,air,fracture && (style==LAND || from(move)!=0 || elapsed<ticks));
        if((landing && elapsed==(ticks*4+4)/5 || style==SHIFT && from(move)!=0 && elapsed==1)
                && target==0 && k.recovery>0) k.touchdown(fracture);
        return elapsed==ticks;
    }
}
