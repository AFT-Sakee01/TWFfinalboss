package dev.twf.finalboss.boss;

import java.util.WeakHashMap;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Distant facets of the rider's motion. No new world objects, timers or attack messages. */
final class CastleArts {
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final int ICE=0x80eaff,GOLD=0xffbe46,WHITE=0xffefcb,VIOLET=0xb881ff,RED=0xff4157;
    private static final int[] BOTH={-1,1};
    private record Cut(Vec3 pivot,float yaw,float contact) {}
    // A melee hit and the end of motion 5 arrive together. Remember only the weapon's last pose.
    private static final WeakHashMap<ApocalypseKnight,Cut> cuts=new WeakHashMap<>();
    private final Radiance g;
    private final Fx.Scene scene;
    private final Vec3 c;
    private final double span,height;

    private CastleArts(Radiance g,Fx.Scene scene) {
        this.g=g;
        this.scene=scene;
        c=scene.sites().get(0);
        double width=34, top=18;
        for(int i=1;i<=4 && i<scene.sites().size();i++) {
            Vec3 p=scene.sites().get(i).subtract(c);
            width=max(width,p.horizontalDistance()+5);
            top=max(top,p.y+13);
        }
        span=width;
        height=top;
    }

    private static double sat(double v) { return min(1,max(0,v)); }
    private static double rise(double v) { v=sat(v);return v*v*(3-2*v); }
    private static Vec3 dir(double a) { return new Vec3(cos(a),0,sin(a)); }
    private Vec3 tower(int i) {
        Vec3 p=scene.sites().size()>i+1?scene.sites().get(i+1):c.add(dir(PI*(1.25-.5*i)).scale(34));
        return new Vec3(p.x,max(c.y+10,p.y+10),p.z);
    }
    private double light(Vec3 p) {
        return CastleFlanks.visibility(g,p.subtract(g.eye))*CastleFlanks.clear(scene,p.add(0,-3,0),2.8);
    }
    private void line(Vec3 a,Vec3 b,int hue,double size,double energy) {
        if(energy<.012) return;
        // Check entire short sections, including the middle of a ribbon spanning a roof.
        double v=energy*min(light(a),min(light(b),light(a.lerp(b,.5))));
        if(v<.009) return;
        Vec3 p=a.subtract(g.eye),q=b.subtract(g.eye);
        Vec3 side=q.subtract(p).cross(g.look).normalize().scale(size);
        g.stroke(p,q,side,side,hue,hue,v,v);
        if(size>.5) g.stroke(p,q,side.scale(.16),side.scale(.16),WHITE,hue,v*.78,v*.76);
    }
    private void spark(Vec3 p,int hue,double size,double alpha) {
        double v=light(p)*alpha;
        if(v>.012) g.star(p.subtract(g.eye),size,hue,v);
    }

    static void draw(KnightClient.Mesh m,Radiance g,Fx.Scene scene,ApocalypseKnight k,float partial) {
        if(scene==null || scene.radius()<1 || scene.sites().isEmpty()) return;
        float time=k.tickCount+partial, t=k.motionTime(time);
        int move=k.motion();
        float yaw=Mth.rotLerp(partial,k.yRotO,k.getYRot());
        Vec3 pos=k.getPosition(partial);
        if(move==5 && t>=PatternGeometry.SWEEP_START) {
            if(!cuts.containsKey(k)) cuts.put(k,new Cut(pos,yaw,time-t+PatternGeometry.SWEEP_HIT));
        }
        Cut cut=cuts.get(k);
        if(cut!=null && time>=cut.contact()) {
            if(time-cut.contact()>=9) cuts.remove(k);
            else if(move!=5) new CastleArts(g,scene).slash(cut,time-cut.contact());
        }
        if(move!=3 && move!=9 && move!=10 && move!=11 && move!=13 && move!=14 && move!=15 && move!=16 && move!=17) return;
        CastleArts art=new CastleArts(g,scene);
        Vec3 tip=WeaponPose.point(pos,yaw,time,k.flying(),move,t);
        switch(move) {
            case 3 -> art.discs(pos,k.shieldSocket(),t);
            case 9 -> art.chains(tip,t);
            case 10 -> art.wind(tip,t);
            case 11 -> art.banners(tip,t);
            case 13 -> art.comets(tip,t);
            case 14 -> art.clock(tip,t);
            case 15 -> art.traces(tip,t);
            case 16 -> art.briars(tip,t);
            case 17 -> art.edict(pos.add(0,3.1,0),t);
        }
    }

    static void path(KnightClient.Mesh m,Radiance g,Fx.Scene scene,Fx.Path shot,double age,float time) {
        if(scene==null || scene.radius()<1 || scene.sites().isEmpty() || age<0) return;
        int life=shot.duration();
        // The guard's five-tick link is emitted only on the actual thrust. Ignore its draw.
        if(shot.kind()==Fx.Cue.LINK && life==5 && age<10)
            new CastleArts(g,scene).thrust(shot,age);
        if((shot.kind()==Fx.Cue.SHOCK && life==20 && shot.color()==0xffbc39 ||
                shot.kind()==Fx.Cue.HOLLOW && life==PatternGeometry.bellDelay(scene.radius())) && age>=life && age<life+9)
            new CastleArts(g,scene).bells(shot,age-life);
        if(shot.kind()==Fx.Cue.HORSE && life==1 && age<2)
            new CastleArts(g,scene).retrace(shot,age);
    }

    // 03. The shield's locked lane is also the rider's fixed Z coordinate.
    private void discs(Vec3 pos,Vec3 socket,double t) {
        int r=scene.radius();
        int leg=PatternGeometry.shieldTravel(r), back=PatternGeometry.shieldReturn(r);
        int turn=PatternGeometry.SHIELD_START+leg, recall=turn+PatternGeometry.SHIELD_PAUSE;
        boolean returning=t>=recall;
        double u=sat((t-(returning?recall:PatternGeometry.SHIELD_START))/(returning?back:leg));
        double travel=rise(t/PatternGeometry.SHIELD_START), fade=travel*rise((recall+back-t)/8);
        int hue=t<turn?ICE:0x6aff93;
        for(int sign:BOTH) {
            Vec3 p=null,prev=null;
            for(int j=0;j<=10;j++) {
                double h=max(0,u-j*.029);
                Vec3 lane=PatternGeometry.shield(c,r,pos.z-c.z,h,returning).subtract(c);
                Vec3 q=socket.lerp(c.add(lane.x*span/r,11.5+2.4*sin(PI*h),lane.z+sign*span*.87),travel);
                if(j==0) p=q;
                else {
                    double taper=1-j/11.;
                    line(prev,q,hue,2.25*taper,fade*.78*taper);
                    line(prev.add(0,2,0),q.add(0,2,0),WHITE,.52*taper,fade*.66*taper);
                }
                prev=q;
                if(h==0) break;
            }
            Vec3 normal=dir(sign*.88*sin(t*.19));
            Vec3 last=null;
            for(int i=0;i<=32;i++) {
                double a=i*PI/16+sign*t*.21, size=(i&3)==0?6:4.3;
                Vec3 q=p.add(normal.scale(size*cos(a))).add(0,size*sin(a),0);
                if(last!=null) line(last,q,hue,1.24,.94*fade);
                if((i&7)==0 && i<32) line(p,q,WHITE,.28,.45*fade);
                last=q;
            }
            spark(p,hue,3.6,fade);
        }
    }

    // 05. Re-sample the actual lance sweep, propagating its silhouette only after contact.
    private void slash(Cut cut,double t) {
        double power=rise(t/1.8)*rise((9-t)/4.5);
        Vec3 last=null;
        for(int i=0;i<=36;i++) {
            double u=i/36.;
            float sample=(float)((1-u)*(PatternGeometry.SWEEP_HIT-PatternGeometry.SWEEP_START));
            Vec3 blade=WeaponPose.point(cut.pivot(),cut.yaw(),cut.contact()-sample,false,5,PatternGeometry.SWEEP_HIT-sample);
            Vec3 ray=blade.subtract(cut.pivot()).multiply(1,0,1).normalize();
            Vec3 edge=cut.pivot().add(ray.scale(span*(.46+t*.112))).add(0,8+u*8+t*.68,0);
            if(last!=null) line(last,edge,GOLD,2.3*sin(PI*u)+.15,power*.79);
            last=edge;
        }
    }

    // 06. Glass splinters on the far side of the actual counter's axis.
    private void thrust(Fx.Path s,double t) {
        Vec3 d=s.to().subtract(s.from()).normalize(), side=d.cross(UP);
        double u=t/10;
        for(int j=-3;j<=3;j++) {
            Vec3 root=s.to().add(d.scale(span*(.48+u))).add(0,9+13*u,0);
            Vec3 tip=root.add(side.scale(j*(.6+u*5))).add(d.scale(14-abs(j)*2)).add(0,2+j*j*.37,0);
            line(root,tip,ICE,1.47,(1-u)*.72);
            spark(tip,ICE,.86,1-u);
        }
    }

    // 09. A descending chain with alternating iron links, drawn taut on failure.
    private void chains(Vec3 tip,double t) {
        for(int i=0;i<4;i++) {
            Vec3 end=tower(i), side=end.subtract(tip).cross(UP).normalize();
            double fade=rise(t/11)*rise((130-t)/9), slack=1-rise((t-94)/14);
            for(int j=1;j<=13;j++) {
                double f=j/13.;
                if(f>t/17) break;
                Vec3 p=tip.lerp(end,f).add(0,sin(PI*f)*(10*slack+sin(t*.29-j*.6)),0);
                Vec3 a=p.add(side.scale(.66)), b=p.subtract(side.scale(.66));
                if(j%2==0) { a=p.add(0,.74,0); b=p.add(0,-.74,0); }
                for(int sign:BOTH) {
                    Vec3 point=p.add(end.subtract(tip).scale(sign*.042));
                    int hue=t>=100?RED:j%2==0?GOLD:VIOLET;
                    line(a,point,hue,.31,.64*fade);
                    line(b,point,hue,.31,.64*fade);
                }
            }
        }
    }

    // 10. North-to-south gusts peel off both sides of the horn.
    private void wind(Vec3 tip,double t) {
        for(int i=0;i<14;i++) {
            double age=t-i*1.74;
            if(age<0) continue;
            Vec3 prev=null;
            for(int j=0;j<=12;j++) {
                double f=(age%33-j*.85)/33;
                if(f<0) break;
                double a=f*PI*5+i;
                Vec3 p=tip.add((i%2==0?1:-1)*(span*(.44+.055*i)*rise(f*4)+3*sin(a)),
                        rise(f*4)*(height*.48+4*cos(a)),(span*1.6+scene.radius())*f);
                if(prev!=null) line(prev,p,ICE,1-j*.065,.64*rise(f*6)*rise((1-f)*5)*rise((PatternGeometry.WIND_LENGTH-t)/10));
                prev=p;
            }
        }
    }

    // 11. The four towers unfurl separate, wind-sheared crimson streamers.
    private void banners(Vec3 tip,double t) {
        for(int i=0;i<4;i++) {
            Vec3 p=tip.lerp(tower(i),rise(t/16));
            double power=rise((t-6)/12)*rise((80-t)/8);
            Vec3 axis=c.subtract(p).multiply(1,0,1).normalize(),side=axis.cross(UP);
            Vec3 last=p;
            spark(p,GOLD,2.4,power);
            for(int j=1;j<=18;j++) {
                double f=j/18.,drift=f*rise(t/27);
                Vec3 q=p.add(axis.scale(16*drift)).add(side.scale(3*drift*sin(f*8-t*.18+i)))
                        .add(0,6*drift+2*f*sin(f*10-t*.16),0);
                line(last,q,RED,2.84-.12*j,.93*power);
                line(last.add(0,1.5,0),q.add(0,1.5,0),GOLD,.41,.78*power);
                if(j%3==0) line(q,q.add(0,-2-f*2,0),GOLD,.41,.73*power);
                last=q;
            }
        }
    }

    // 12. The two real bell impacts throw opposite travelling overtones through the spires.
    private void bells(Fx.Path s,double age) {
        boolean outer=s.kind()==Fx.Cue.HOLLOW;
        for(int i=0;i<4;i++) {
            Vec3 p=tower(i);
            double u=age/9;
            Vec3 source=s.from().lerp(p,rise(u*3));
            Vec3 last=null;
            for(int j=0;j<=22;j++) {
                Vec3 q=source.add(dir(j*PI/11).scale(2+u*11)).add(0,(outer?1-u:u)*13,0);
                if(last!=null) line(last,q,s.color(),1.35,.67*rise(u*4)*(1-u));
                last=q;
            }
        }
    }

    // 13. Three independent star showers start with the three throws, never on an assumed parry.
    private void comets(Vec3 tip,double t) {
        for(int wave=0;wave<3;wave++) for(int i=0;i<8;i++) {
            double u=(t-wave*30-i*.74)/27.5;
            if(u<0 || u>=1) continue;
            Vec3 end=tower(i%4).add(dir(i*2.4).scale(9+i));
            Vec3 last=null;
            for(int j=0;j<=7;j++) {
                double f=max(0,u-j*.022);
                Vec3 p=tip.lerp(end,f).add(0,sin(f*PI)*(15+2*i),0);
                double glow=rise(f*6)*rise((1-u)*6);
                if(last==null) spark(p,i%2==0?ICE:VIOLET,1.72,glow);
                else line(last,p,VIOLET,1.31-j*.15,glow*.67);
                last=p;
            }
        }
    }

    private void clock(Vec3 tip,double t) {
        double angle=PatternGeometry.clockAngle(scene.radius(),t);
        // Both hands feed the raised dial. Its rim grows out of the weapon before the rotation.
        double grow=rise((t-PatternGeometry.CLOCK_SEED+1)/(PatternGeometry.CLOCK_START-PatternGeometry.CLOCK_SEED));
        double fade=grow*rise((PatternGeometry.clockEnd(scene.radius())+1-t)/10);
        Vec3 prev=null;
        for(int i=0;i<=96;i++) {
            double a=i*PI/48;
            Vec3 v=dir(a);
            Vec3 p=tip.lerp(c.add(v.scale(span)).add(0,15+4*sin(a),0),grow);
            if(prev!=null) line(prev,p,GOLD,.78,.69*fade);
            if(i%2==0 && i<96) {
                boolean major=i%8==0;
                Vec3 tick=p.add(v.scale((major?5:1.6)*grow)).add(0,(major?4:1.7)*grow,0);
                line(p,tick,major?WHITE:GOLD,major?1.12:.54,.91*fade);
                if(major) spark(tick,GOLD,2.55,fade);
            }
            prev=p;
        }
        for(int sign:BOTH) {
            Vec3 last=tip;
            for(int i=1;i<=14;i++) {
                double u=i/14.;
                Vec3 next=tip.lerp(c.add(dir(angle).scale(span*sign)).add(0,15+sign*4*sin(angle),0),u*grow);
                line(last,next,WHITE,.93,.53*fade);
                last=next;
            }
            spark(last,GOLD,1.74,fade);
        }
    }

    // 15. The recording unwinds in reverse as the real, one-tick horse samples play back.
    private void traces(Vec3 tip,double t) {
        double length=t<PatternGeometry.REVERSE?sat(t/PatternGeometry.TRACK_TICKS)
                :sat(2*(PatternGeometry.HOOF_END+1-t)/PatternGeometry.TRACK_TICKS);
        Vec3 prev=tip;
        for(int i=1;i<=72*length;i++) {
            double f=i/72.;
            Vec3 v=dir(f*PI*2);
            Vec3 q=c.add(v.scale(span)).add(0,height+6*sin(f*PI*4),0);
            if(i%3!=0) line(prev,q,t<PatternGeometry.REVERSE?VIOLET:ICE,.7,.6*rise(t/11));
            prev=q;
        }
    }

    private void retrace(Fx.Path s,double t) {
        for(int sign:BOTH) {
            Vec3 a=c.add(s.from().subtract(c).scale(2)).add(sign*span,height,0);
            Vec3 b=c.add(s.to().subtract(c).scale(2)).add(sign*span,height,0);
            line(a,b,ICE,1.38,.87);
            spark(a.lerp(b,sat(t)),ICE,1.67,.83*sat(2-t));
        }
    }

    private void briars(Vec3 tip,double t) {
        for(int j=0;j<4;j++) {
            Vec3 base=tower(j), last=tip;
            double power=rise(t/12)*rise((70-t)/8);
            for(int i=1;i<=24;i++) {
                double u=i/24.;
                if(u>t/32) break;
                Vec3 q=tip.lerp(base,u).add(0,3.8*sin(PI*u),0).add(dir(u*12+j).scale(u*2));
                double light=power*(.31+.42*rise((u-.09)*4));
                line(last,q,VIOLET,.81,light);
                if(i%2==0) {
                    Vec3 thorn=q.add(dir(i+j).scale(2.2)).add(0,2+u*4,0);
                    line(q,thorn,i%6==0?GOLD:VIOLET,.7,light*.87);
                    if(i%6==0) spark(thorn,GOLD,1.45,light*.82);
                }
                last=q;
            }
        }
    }

    // 17. A broken crown draws inward, freezes at the command, then vanishes.
    private void edict(Vec3 helm,double t) {
        double spread=rise(t/3), lock=rise((t-3)/(PatternGeometry.EDICT_LOCK-3));
        double fade=spread*rise((PatternGeometry.EDICT_END+1-t)/6);
        Vec3 last=null;
        for(int i=0;i<=48;i++) {
            double a=i*PI/24+.46*lock;
            double spike=i%4==0?13:i%2==0?5:0;
            Vec3 point=helm.add(dir(a).scale(span*(1.45-.59*lock)*spread)).add(0,(height*.57+spike+6*(1-lock))*spread,0);
            if(last!=null) line(last,point,GOLD,1.06,.67*fade);
            if(i%4==0 && i<48) spark(point,WHITE,1.14,.73*fade);
            last=point;
        }
    }
}
