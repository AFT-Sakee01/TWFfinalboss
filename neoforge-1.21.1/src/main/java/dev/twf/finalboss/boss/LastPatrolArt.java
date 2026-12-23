package dev.twf.finalboss.boss;

import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** The horses and their streamers share the server's orbit. Only the
 * steering missiles need history, kept in world space as the pilot flies. */
final class LastPatrolArt {
    private static final int ICE=0x62efff, BLUE=0x238cff, VIOLET=0xb964ff, WHITE=0xf1ffff;
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final Map<Integer,Trail> trails=new HashMap<>();
    private static int tick=-1;
    private LastPatrolArt() {}
    static void clear() { trails.clear(); tick=-1; }
    private static double unit(double a) { return max(0,min(1,a)); }
    private static int color(int rgb,double alpha) { return rgb|((int)(255*unit(alpha))<<24); }

    static void draw(KnightClient.Mesh m,Radiance g,Vec3 crown,Vec3 eye,double age,double opacity,Fx.Frame frame) {
        if(age<0 || age>=LastSky.END || opacity<=0) return;
        Vec3 origin=crown.subtract(eye);
        double arming=LastPatrol.arming(age);
        for(int i=0;i<LastPatrol.COUNT;i++) patrol(m,g,origin,i,age,opacity,arming);

        int now=(int)ceil(age);
        // A partial tick can be exactly zero or one when the game is paused.
        for(var s:frame.shapes()) if(s.kind()==Fx.Kind.LAST_STAND) { now=(int)s.width(); break; }
        if(now<tick) clear();
        if(now!=tick) {
            tick=now;
            trails.values().removeIf(t->tick-t.seen>1);
        }
        int flashes=0;
        double partial=unit(age+1-now);
        for(var s:frame.shapes()) {
            boolean blue=s.kind()==Fx.Kind.PATROL_BLUE;
            if(!blue && s.kind()!=Fx.Kind.PATROL_SEEKER) continue;
            Trail trail=trails.computeIfAbsent(s.color(),k->new Trail());
            trail.update(s);
            double life=abs(s.width())-1+partial;
            int horse=LastPatrol.horse(s.color());
            if(life<4 && (flashes&(1<<horse))==0) {
                flashes|=1<<horse;
                Vec3 port=LastPatrol.muzzle(origin,horse,age+1-life);
                if(life<1) g.beam(LastPatrol.muzzle(origin,horse,age),port,.76,WHITE,opacity);
                burst(g,port,trail.direction,life,blue?ICE:VIOLET,opacity);
            }
            missile(m,g,trail,eye,partial,blue,s.width()<0,life,opacity);
        }
    }

    // Bank around the emitter. Tilting around the hooves would leave the
    // firing crystals floating to one side of the chest on tight turns.
    private record Mount(Vec3 base,Vec3 front,Vec3 up,Vec3 side,double scale,
                         double yaw,double pitch,double bank,float time,WeaponPose.Rig rig) {
        Vec3 point(double x,double y,double z) {
            return base.add(front.scale(x*scale)).add(up.scale(y*scale)).add(side.scale(z*scale));
        }
        Vec3 heel(int sign) {
            Vec3 p=Warhorse.hindHeel(rig,sign);
            return point(p.x,p.y,p.z);
        }
    }
    private static Mount mount(Vec3 origin,int id,double age) {
        Vec3 front=LastPatrol.heading(id,age);
        double yaw=atan2(front.z,front.x), pitch=atan2(front.y,front.horizontalDistance());
        Vec3 side=new Vec3(-sin(yaw),0,cos(yaw));
        double bank=max(-.41,min(.41,LastPatrol.heading(id,age+1).dot(side)*4.1));
        Vec3 up=side.cross(front).scale(cos(bank)).add(side.scale(sin(bank)));
        double scale=1+(LastPatrol.SCALE-1)*unit(age/14);
        Vec3 base=LastPatrol.feet(origin,id,age).add(0,1.32*scale,0).subtract(up.scale(1.32*scale));
        float time=(float)(age*1.51+id*4.92);
        return new Mount(base,front,up,front.cross(up),scale,yaw,pitch,bank,time,
                WeaponPose.rig(true,false,time,0,0));
    }
    private static void patrol(KnightClient.Mesh m,Radiance g,Vec3 origin,int id,double age,double opacity,double charge) {
        Mount h=mount(origin,id,age);
        Vec3 core=h.point(0,1.32,0);
        double distance=core.length(), depth=core.dot(g.look);
        double a=opacity*unit(age/4)*unit((distance-1)/5);
        if(a<.01 || depth< -60) return;
        int tint=(id&1)==0?ICE:VIOLET;
        streamers(m,g,origin,h,id,age,tint,a);
        if(depth< -9 || abs(core.dot(g.up))>1.62*max(0,depth)+11) return;
        m.p.pushPose();
        m.p.translate(h.base.x,h.base.y,h.base.z);
        m.p.mulPose(Axis.YP.rotation((float)-h.yaw));
        m.p.mulPose(Axis.ZP.rotation((float)h.pitch));
        m.p.mulPose(Axis.XP.rotation((float)h.bank));
        float k=(float)h.scale, old=m.ghost;
        m.p.scale(k,k,k);
        m.ghost=(float)a;
        Warhorse.draw(m,h.time,true,false,h.rig);
        m.ghost=old;
        m.p.popPose();

        // Paired swept crests and white slashes above the cheek plates.
        double nod=.078*sin(h.rig.gait());
        for(int sign=-1;sign<=1;sign+=2) {
            Vec3 temple=h.point(1.29,2.04+nod,.21*sign);
            Vec3 eye=h.point(1.59,1.83+nod,.26*sign);
            Vec3 spur=h.point(1.13,2.34+nod,.34*sign);
            Vec3 tip=h.point(.49,2.78+nod,.52*sign);
            Vec3 base=h.point(.94,2.14+nod,.36*sign);
            m.quad(eye,temple,spur,base,color(0x363689,a));
            m.quad(temple,spur,tip,base,color(tint,a*.89));
            g.beam(tip,spur,.31,tint,a);
            g.beam(spur,eye,.27,WHITE,a);
            g.beam(eye,h.point(1.19,1.94+nod,.30*sign),.39,ICE,a);
            g.star(eye,1.26,ICE,a*.87);
            g.disc(h.heel(sign),1.38,tint,.68*a);
        }
        g.disc(core,4.6,tint,.23*a);
        if(abs(charge)>.002) {
            Vec3 port=LastPatrol.muzzle(origin,id,age);
            int hue=charge>0?BLUE:VIOLET;
            double power=abs(charge);
            for(int j=0;j<3;j++) {
                double angle=age*.43+j*PI*2/3;
                Vec3 edge=h.side.scale(cos(angle)).add(h.up.scale(sin(angle)));
                Vec3 start=core.add(edge.scale(1.67));
                Vec3 bend=port.add(edge.scale(2.46-1.65*power)).subtract(h.front.scale(1.26));
                g.beam(start,bend,.47,hue,a*power);
                g.beam(bend,port,.38,hue,a*power);
                g.beam(bend.lerp(port,power*.73),port,.16,WHITE,a*power);
            }
            g.disc(port,2.4+2.7*power,hue,a*power*.86);
            g.star(port,2.45*power,hue,a*power);
        }
    }

    private static Vec3 plume(Mount h,int id,double t,double u) {
        return h.point(-1.23,1.46+u*(.38+.38*sin(t*.53+id)),u*.54*cos(t*.41+id));
    }
    private static void streamers(KnightClient.Mesh m,Radiance g,Vec3 origin,Mount h,int id,double age,int hue,double a) {
        Vec3 tail=plume(h,id,age,0), edge=h.up.scale(.62);
        Vec3 right=h.heel(1),left=h.heel(-1);
        int second=hue==ICE?VIOLET:ICE;
        double span=min(age,8.2-2*unit((age-400)/10));
        for(int j=1;j<=16;j++) {
            double u=j/16., sample=age-u*span, heat=1-u;
            Mount old=mount(origin,id,sample);
            Vec3 next=plume(old,id,sample,u);
            double twist=sin(sample*.37+id)*.75;
            Vec3 width=old.up.scale(cos(twist)).add(old.side.scale(sin(twist)))
                    .scale(heat*(.62+1.18*sin(u*PI)));
            double fade=a*heat*unit((min(next.length(),tail.length())-.74)*.25);
            // A folded pennant with two independently coloured edges.
            Vec3 top=tail.add(edge),end=next.add(width), low=tail.subtract(edge),bottom=next.subtract(width);
            if(fade>.01 && tail.dot(g.look)>.1 && next.dot(g.look)>.1) {
                m.quad(top,end,next,tail,color(0x7350ec,.42*fade));
                m.quad(tail,next,bottom,low,color(0x2457cb,.60*fade));
            }
            g.stroke(tail,next,edge.scale(1.8),width.scale(1.8),hue,second,.63*fade,.58*fade);
            g.beam(top,end,.36*heat,hue,fade);
            g.beam(low,bottom,.26*heat,second,fade);
            if(j<=10) {
                Vec3 r=old.heel(1), l=old.heel(-1);
                g.beam(right,r,.53,ICE,fade*(1-j/11.));
                g.beam(left,l,.53,VIOLET,fade*(1-j/11.));
                right=r; left=l;
            }
            edge=width; tail=next;
        }
        // The stars hang where the hind hooves actually passed.
        for(int j=0;j<4;j++) {
            double birth=2*floor((age-id*.37)/2)+id*.37-2*j;
            if(birth<=0) break;
            double t=age-birth, power=unit(1-t/8);
            int sign=((int)floor(birth/2)&1)==0?1:-1;
            Mount old=mount(origin,id,birth);
            Vec3 p=old.heel(sign).add(old.side.scale(.11*t*sign)).add(0,-.021*t*t,0);
            g.star(p,1.02*power,hue,a*power);
        }
    }

    private static Vec3 radial(Vec3 x,Vec3 y,double turn) {
        return x.scale(cos(turn)).add(y.scale(sin(turn)));
    }
    private static void burst(Radiance g,Vec3 origin,Vec3 forward,double age,int hue,double alpha) {
        double u=age/4, a=alpha*(1-u)*unit((origin.length()-.6)/3);
        if(a<.01 || origin.dot(g.look)<-5) return;
        Vec3 x=Starfall.tangent(forward), y=forward.cross(x);
        g.star(origin,3.66*(1-u),hue,a);
        for(int i=0;i<9;i++) {
            Vec3 spike=radial(x,y,i*2*PI/9).scale(2.44+.63*sin(i*4.7));
            Vec3 ray=spike.add(forward.scale(3.6+2.2*cos(i*4.3)));
            g.beam(origin.add(ray.scale(u)),origin.add(ray.scale(.42+.72*u)),.47,hue,a);
            g.beam(origin.add(ray.scale(u)),origin.add(ray.scale(.23+.82*u)),.15,WHITE,a);
        }
    }

    private static final class Trail {
        final Vec3[] samples=new Vec3[8];
        int count,seen=-1,coast=-1;
        Vec3 direction;
        void update(Fx.Shape s) {
            if(seen==tick) return;
            // Restart at the received segment after a gap. An invented chord
            // across a missed turn would imply a false line of damage.
            if(count==0 || tick!=seen+1 || samples[0].distanceToSqr(s.a())>.001) {
                samples[0]=s.a(); count=1;
            }
            if(s.width()<0 && coast<0) coast=tick;
            count=min(count+1,samples.length);
            System.arraycopy(samples,0,samples,1,count-1);
            samples[0]=s.b();
            direction=s.b().subtract(s.a()).normalize();
            if(direction.lengthSqr()<.5) direction=UP;
            seen=tick;
        }
    }
    private static void missile(KnightClient.Mesh m,Radiance g,Trail trail,Vec3 eye,double partial,boolean blue,
                                boolean locked,double age,double opacity) {
        Vec3 head=trail.samples[1].lerp(trail.samples[0],partial).subtract(eye);
        int face=blue?0x29adff:locked?0xff7727:0xd05aff;
        int side=blue?0x2c4acd:locked?0xd92942:0x7836e8;
        int core=blue?0xbfffff:locked?0xffdc62:0xffbefb;
        Vec3 last=head;
        double power=opacity*unit((head.length()-.36)/1.7);
        Vec3 axis=trail.direction,edge=axis.cross(head);
        edge=(edge.lengthSqr()<1.e-6?g.left:edge.normalize()).scale(blue?.64:.51);
        for(int i=1;i<trail.count;i++) {
            Vec3 p=trail.samples[i].subtract(eye);
            double heat=unit(1-(i-1+partial)/7);
            double energy=opacity*heat*unit((p.length()-.36)/1.7);
            Vec3 cross=last.cross(p);
            if(cross.lengthSqr()<1.e-6) cross=edge;
            if(cross.dot(edge)<0) cross=cross.reverse();
            Vec3 width=cross.normalize().scale(heat*(blue?.64:.51));
            // The last violet exhaust drifts out behind the now orange nose.
            int tint=locked && tick-i<trail.coast?VIOLET:face;
            if(min(last.dot(g.look),p.dot(g.look))>.12) {
                g.stroke(last,p,edge.scale(1.45),width.scale(1.45),tint,side,power*.78,energy*.71);
                g.stroke(last,p,edge.scale(.31),width.scale(.31),core,tint,power,energy);
                if(!blue) g.beam(last.add(edge),p.add(width),.18,tint,energy);
            }
            edge=width; last=p; power=energy;
        }

        double distance=head.length(), depth=head.dot(g.look);
        double a=opacity*unit((distance-.36)/1.22)*unit((depth-.17)*1.6);
        if(a<.01) return;
        double r=min(min(distance*.135,depth*.39),blue?.77:.64);
        g.veiled(head,axis,r*1.6,face,a,48);
        Vec3 x=Starfall.tangent(axis), y=axis.cross(x);
        double turn=age*(blue?.091:.27);
        Vec3 nose=head.add(axis.scale(r*(blue?2.12:1.65)));
        Vec3 base=head.subtract(axis.scale(r*(blue?1.53:1.27)));
        // Solid facets keep the cross section readable against the sky even
        // with bloom disabled. Blue crystals have two long cutting ridges.
        int n=blue?4:6;
        for(int i=0;i<n;i++) {
            Vec3 spoke=radial(x,y,turn+i*2*PI/n);
            Vec3 pa=head.add(spoke.scale(r)),pb=head.add(radial(x,y,turn+(i+1)*2*PI/n).scale(r));
            m.quad(pa,nose,pb,base,color((i&1)==0?face:side,a*.97));
            g.beam(nose,pa,r*.25,core,a*.92);
            if((i&1)!=0) continue;
            Vec3 wing=base.add(spoke.scale(r*(blue?1.24:1.65)));
            Vec3 tip=wing.subtract(axis.scale(r*(blue?.63:1.4)));
            m.quad(pa,wing,tip,base,color(blue?BLUE:side,a*.94));
            g.beam(pa,tip,.31,face,a);
            g.beam(wing,tip,.17,core,a);
        }
        g.disc(head,r*3.4,face,a*.66);
        g.star(nose,r*1.23,core,a);
        if(locked && tick-trail.coast<3)
            burst(g,head,axis,tick-trail.coast+partial,0xff8d30,a*.74);
    }
}
