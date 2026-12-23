package dev.twf.finalboss.boss;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Secondary projectiles in the air beyond the decks, sampled from the real, timestamped cues. */
final class CastleBatteries {
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final int ICE=0x7eefff, VIOLET=0xa676ff, FIRE=0xff7535, LIGHT=0xfff4c4;
    private static final int[] SIDES={-1,1};

    private final Radiance g;
    private final Fx.Scene scene;
    private final Vec3 from,to,center;
    private final double age,ttl,reach;
    private final int color;

    private CastleBatteries(Radiance g,Fx.Scene scene,Fx.Path shot,double age) {
        this.g=g;
        this.scene=scene;
        this.from=shot.from();
        this.to=shot.to();
        this.center=scene.sites().get(0);
        this.age=age;
        this.ttl=shot.duration();
        this.color=shot.color();
        double extent=48;
        for(Vec3 p:scene.sites()) extent=max(extent,p.subtract(center).horizontalDistance()+16);
        this.reach=extent;
    }

    static void path(KnightClient.Mesh m,Radiance g,Fx.Scene scene,Fx.Path shot,double age,float time) {
        if(scene==null || scene.sites().isEmpty() || age<0 || scene.radius()<1) return;
        switch(shot.kind()) {
            case WAVE,DART,HEAVY_DART,BOUNCE,CRASH,BOLT,SHOCK,RIFT,PIN -> {}
            default -> {return;}
        }
        var level=Minecraft.getInstance().level;
        if(level==null || !(level.getEntity(scene.owner()) instanceof ApocalypseKnight k)) return;
        int id=k.motion(),n=shot.duration();
        Fx.Cue kind=shot.kind();
        boolean matches=switch(id) {
            case 301,303,-1,-9 -> kind==Fx.Cue.WAVE;
            case 302 -> kind==Fx.Cue.DART || kind==Fx.Cue.HEAVY_DART;
            case 304 -> kind==Fx.Cue.BOUNCE;
            case 306 -> kind==Fx.Cue.CRASH && n==25;
            case -6 -> kind==Fx.Cue.BOLT && (n==4||n==7);
            case -11 -> kind==Fx.Cue.SHOCK && n==20 || kind==Fx.Cue.RIFT && n==21;
            case -108 -> kind==Fx.Cue.BOLT && n==7;
            case -18 -> kind==Fx.Cue.PIN && n==10;
            default -> false;
        };
        if(!matches) return;
        CastleBatteries fx=new CastleBatteries(g,scene,shot,age);
        switch(id) {
            case 301 -> fx.crescents();
            case 302 -> fx.fletching(kind==Fx.Cue.HEAVY_DART);
            case 303 -> fx.prism();
            case 304 -> fx.skip();
            case 306 -> fx.shell();
            case -1 -> fx.gate();
            case -6 -> fx.mirror();
            case -9 -> fx.tide();
            case -11 -> fx.petals(kind==Fx.Cue.SHOCK);
            case -108 -> fx.eclipse();
            case -18 -> fx.rain();
        }
    }

    private static double sat(double x) { return min(1,max(0,x)); }
    private static Vec3 radial(double q) { return new Vec3(cos(q),0,sin(q)); }

    private double light(Vec3 p) {
        return CastleFlanks.clear(scene,p,2.)*CastleFlanks.visibility(g,p.subtract(g.eye));
    }

    // Keep the complete ribbon, not just its moving tip, clear of playable silhouettes.
    private void streak(Vec3 a,Vec3 b,double w0,double w1,int hot,int cold,double power) {
        // Split long mirror rays so a protected origin hides only its local section.
        if(a.distanceToSqr(b)>36) {
            Vec3 mid=a.lerp(b,.5);
            double w=(w0+w1)*.5;
            streak(a,mid,w0,w,hot,cold,power);
            streak(mid,b,w,w1,hot,cold,power);
            return;
        }
        double visibility=min(light(a),light(b));
        if(visibility<.02) return;
        if(a.distanceToSqr(b)>16) visibility=min(visibility,light(a.lerp(b,.5)));
        Vec3 p=a.subtract(g.eye),q=b.subtract(g.eye),face=p.cross(q).normalize();
        double strength=power*visibility;
        g.stroke(p,q,face.scale(w0),face.scale(w1),hot,cold,strength,strength*.82);
        if(w0>.52) g.stroke(p,q,face.scale(w0*.19),face.scale(w1*.19),LIGHT,hot,strength*.91,strength*.36);
    }

    private static Vec3 flight(Vec3 a,Vec3 b,double lift,double u) {
        return a.lerp(b,u).add(0,4*u*(1-u)*lift,0);
    }

    // A curved ballistic exhaust with fading, joined sections, no extra projectile entities.
    private void bolt(Vec3 a,Vec3 b,double lift,double u,double width,int tint) {
        if(u<=0 || u>=1) return;
        double intensity=.79*sat(u*8)*sat((1-u)*5);
        Vec3 p=flight(a,b,lift,u);
        double visibility=light(p);
        if(visibility>.05) {
            g.disc(p.subtract(g.eye),width*1.82,tint,intensity*visibility);
            if(width>.87) g.star(p.subtract(g.eye),width,LIGHT,intensity*visibility);
        }
        double tail=min(u,.242);
        for(int j=1;j<=5;j++) {
            Vec3 q=flight(a,b,lift,u-tail*j/5.);
            streak(p,q,width*(6-j)/5.,width*(5-j)/5.,j==1?LIGHT:tint,tint,intensity*(6-j)/5.);
            p=q;
        }
    }

    // Crescent blades peel off the charging wave. The split cast supplies two actual emitters.
    private void crescents() {
        boolean across=abs(to.x-center.x)>abs(to.z-center.z) && color!=0xc074ff;
        Vec3 side=across?new Vec3(0,0,1):new Vec3(1,0,0);
        Vec3 front=across?new Vec3(1,0,0):new Vec3(0,0,1);
        for(int s:SIDES) {
            Vec3 anchor=from.lerp(to,.38);
            double u=(age-ttl*.38)/(ttl*.62+9);
            if(u<0||u>1) continue;
            // The two real split emitters may be on the same side of the platform.
            // Preserve both centres, fanning their arcs apart with the actual muzzle offset.
            double divergence=color==0xc074ff?(to.x-center.x)*.69:0;
            Vec3 target=to.add(side.scale(s*reach)).add(front.scale(reach*.72+s*divergence));
            Vec3 p=flight(anchor,target,10,u);
            // A shared edge on adjacent segments keeps the thin lunar horns smooth even edge-on.
            double power=(color==VIOLET?.49:.76)*sat((1-u)*4)*sat(u*7);
            Vec3 last=null,edge=null;
            double prev=0;
            for(int j=0;j<=24;j++) {
                double x=(j-12)/12., arc=1-x*x;
                Vec3 q=p.add(side.scale(x*u*13)).add(front.scale(-x*x*u*9)).add(0,u*(7*x*x+4*s*x),0);
                double glow=power*light(q);
                Vec3 point=q.subtract(g.eye);
                Vec3 normal=side.scale(13).add(front.scale(-18*x)).add(0,14*x+4*s,0)
                        .cross(point).normalize().scale(.12+arc*1.04);
                if(last!=null) {
                    g.stroke(last,point,edge,normal,color,color,prev,glow);
                    g.stroke(last,point,edge.scale(.22),normal.scale(.22),LIGHT,ICE,prev*.9,glow*.9);
                }
                last=point;edge=normal;prev=glow;
            }
            bolt(anchor,target,10,u,.93,color);
        }
    }

    private void fletching(boolean heavy) {
        Vec3 d=PatternGeometry.direction(from,to),side=d.cross(UP);
        for(int i=0;i<(heavy?5:2);i++) for(int s:SIDES) {
            Vec3 end=to.add(d.scale(reach*.56)).add(side.scale(s*(17+i*8.2))).add(0,5+i*3,0);
            bolt(from,end,11+2*i,(age-i*.86)/(ttl+6),heavy?.99:.62,i%2==0?color:VIOLET);
        }
    }

    private void prism() {
        Vec3 p=from.lerp(to,.36);
        double u=(age-ttl*.36)/(ttl*.64+9);
        if(u<0||u>1) return;
        for(int i=0;i<6;i++) {
            Vec3 d=radial(i*PI/3+.19);
            Vec3 knee=p.add(d.scale(reach*.47)).add(0,9+4*(i%2),0);
            Vec3 end=knee.add(radial(i*PI/3+1.12).scale(reach*.62)).add(0,-12,0);
            int rgb=i%3==0?color:i%3==1?VIOLET:ICE;
            double brightness=.67*sat(u*8)*sat((1-u)*4);
            streak(p,knee.lerp(p,1-sat(2*u)),.41,.74,rgb,rgb,brightness);
            if(u>.5) {
                streak(knee,knee.lerp(end,2*u-1),.81,.31,ICE,rgb,brightness);
                g.star(knee.subtract(g.eye),1.52,ICE,light(knee)*brightness);
            }
        }
    }

    private void skip() {
        Vec3 apex=PatternGeometry.trajectory(Fx.Cue.BOUNCE,from,to,.5);
        Vec3 d=PatternGeometry.direction(from,to);
        double u=(age-ttl*.5)/(ttl*.5+9);
        for(int s:SIDES) {
            Vec3 knee=apex.add(d.cross(UP).scale(s*reach*.52)).add(d.scale(10));
            Vec3 end=knee.add(knee.subtract(apex)).add(0,-7,0);
            if(u<.49) bolt(apex,knee,10,u/.49,1.43,color);
            else bolt(knee,end,15,(u-.49)/.51,1.19,FIRE);
        }
    }

    private void shell() {
        for(int i=0;i<12;i++) {
            Vec3 d=radial(i*PI/6);
            Vec3 end=to.add(d.scale(reach+8)).add(0,-4,0);
            bolt(to,end,10+(i%3)*4,age/ttl,1.12,color);
            bolt(to,end.add(d.cross(UP).scale(4)),9+(i%3)*4,(age-1.1)/(ttl-1.1),.51,FIRE);
        }
    }

    // The gate's two horizontal fronts carry different elevations. They stay separate
    // from the physical spear wall already extended by CastleFlanks.
    private void gate() {
        Vec3 d=PatternGeometry.direction(from,to);
        for(int s:SIDES) for(int i=0;i<3;i++) {
            Vec3 end=to.add(d.scale(22)).add(d.cross(UP).scale(s*(26+i*7))).add(0,6+i*1.7,0);
            bolt(from,end,(d.x<0?16:9)+i,(age-1.26*i)/(ttl+4),.86,color);
        }
    }

    private void mirror() {
        Vec3 d=PatternGeometry.direction(from,to);
        double u=age/(ttl+8);
        if(u>1) return;
        for(int s:SIDES) {
            Vec3 glass=from.add(d.cross(UP).scale(23*s)).add(0,18,0);
            Vec3 end=glass.add(d.scale(reach)).add(0,-21,0);
            double power=.82*sat(u*7)*sat((1-u)*4);
            streak(from,from.lerp(glass,sat(2.5*u)),.36,.91,color,color,power);
            if(u>.4) {
                Vec3 p=glass.lerp(end,(u-.4)/.6);
                streak(glass,p,.93,.63,LIGHT,color,power);
                g.star(glass.subtract(g.eye),2.64,color,power*light(glass));
                for(int i=-1;i<=1;i++) {
                    Vec3 target=end.add(d.cross(UP).scale(7*i));
                    bolt(glass,target,2.4,(u-.4)/.6,.76,color);
                }
            }
        }
    }

    private Vec3 nearest(Vec3 p) {
        Vec3 result=center;
        for(Vec3 site:scene.sites()) if(site.distanceToSqr(p)<result.distanceToSqr(p)) result=site;
        return result;
    }

    private void tide() {
        double s=from.x<nearest(from).x?-1:1;
        for(int i=0;i<7;i++) {
            double u=(age-i*1.18)/ttl;
            Vec3 end=to.add(s*(23+5*i),-3,reach*.61-i*4.9);
            double lift=10+2*i;
            bolt(from,end,lift,u,1.21,i%2==0?FIRE:color);
            if(u>.15&&u<1) {
                Vec3 p=flight(from,end,lift,u);
                streak(p,p.add(0,-5-2.18*i,0),1.25,.11,color,FIRE,.39*sin(PI*u));
            }
        }
    }

    // The pulse first curls back towards its own banner, then sheds six scarlet petals.
    private void petals(boolean inward) {
        double u=age/(ttl+(inward?0:7));
        if(u>1) return;
        for(int i=0;i<6;i++) {
            double a=i*PI/3;
            Vec3 start=inward?from:to;
            double f=inward?sin(PI*u):u;
            Vec3 last=null;
            for(int j=0;j<=6;j++) {
                double t=u-j*min(.035,u/6.);
                double r=inward?sin(PI*t):t;
                Vec3 p=start.add(radial(a+t*(inward?2.3:-1.15)).scale(r*(inward?28:reach)))
                        .add(0,16*sin(PI*t)+f*4,0);
                if(j==0) g.disc(p.subtract(g.eye),2.5,color,.74*light(p)*sin(PI*u));
                else streak(last,p,1.48-.18*j,1.3-.18*j,color,VIOLET,.68*sin(PI*u));
                last=p;
            }
        }
    }

    private void eclipse() {
        // The short charge bolts touch each local disc three ticks before its real broadside.
        // Fire tangent fans from these contacts, leaving the original celestial halo intact.
        double u=(age-ttl)/4.9;
        if(u<=0||u>=1) return;
        boolean solar=(color&255)<128;
        Vec3 axis=solar?new Vec3(1,0,0):new Vec3(0,0,1);
        for(int s:SIDES) for(int i=-2;i<=2;i++) {
            Vec3 end=to.add(axis.scale(s*reach)).add(axis.cross(UP).scale(14*i)).add(0,6+2*i,0);
            bolt(to,end,(solar?12:19)-abs(i)*1.7,u,1.47,solar?color:ICE);
        }
    }

    private void rain() {
        Vec3 d=PatternGeometry.direction(from,to);
        for(int i=-1;i<=1;i++) {
            Vec3 rise=from.add(d.scale(reach*.63)).add(d.cross(UP).scale(8*i)).add(0,18+4*i,0);
            Vec3 end=rise.add(d.scale(11)).add(0,-32,0);
            double u=(age-abs(i)*1.25)/(ttl+2);
            if(u<.54) bolt(from,rise,6,u/.54,.84,color);
            else {
                double v=(u-.54)/.46;
                bolt(rise,end,0,v,1.22,color);
                if(v<1) {
                    Vec3 p=rise.lerp(end,v);
                    streak(p,p.add(d.scale(-3)).add(0,10,0),.86,.046,LIGHT,color,.86*sin(PI*v));
                }
            }
        }
    }
}
