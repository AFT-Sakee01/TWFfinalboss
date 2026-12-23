package dev.twf.finalboss.boss;

import java.util.Arrays;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/**
 * A single local history for the rider being watched. The client samples the actual
 * pose once per tick, so a bank remains visible behind the mount when it turns away.
 */
final class RiderWake {
    private static final int LIFE=21, ICE=0x64ecff, CORE=0xb2ffff, BLUE=0x3765ff, IRIS=0xa658ff;
    private static final Vec3 UP=new Vec3(0,1,0), ROOT=new Vec3(-1.214,1.413,0);
    private record Primaries(Vec3 left,Vec3 right,int hue) {}
    private record Sample(Vec3 feet,Vec3 root,Vec3 left,Vec3 right,Vec3 dir,
                          double gait,double speed,double lift,boolean air,boolean surge,boolean plant,Primaries wings) {}
    private final Sample[] track=new Sample[LIFE+2];
    private long newest;
    private int count,owner,motion;

    void clear() {
        if(count!=0) Arrays.fill(track,null);
        count=0;
    }
    private static double smooth(double x) {
        x=min(1,max(0,x));
        return x*x*(3-2*x);
    }

    private static Sample sample(ApocalypseKnight k,float partial,Vec3 dir,double speed,Sample last) {
        Vec3 feet=k.getPosition(partial);
        float yaw=Mth.rotLerp(partial,k.yRotO,k.getYRot());
        float t=k.tickCount+partial;
        var rig=WeaponPose.rig(k,t);
        double spread=WeaponPose.winged(k.motion())?SpectralWings.spread(k.motion(),k.motionTime(t),k.broken()):0;
        Primaries wings=spread>.04?new Primaries(
                rig.world(SpectralWings.tip(rig,-1,spread),feet,yaw),
                rig.world(SpectralWings.tip(rig,1,spread),feet,yaw),
                k.motion()>=700?0xff79bc:0xffd678):null;
        // The next cast restarts its animation clock. Keep the nearest full turn of
        // the stride so the spiralling wisps and the kick do not jump mid-bank.
        double gait=last==null?rig.gait():last.gait+IEEEremainder(rig.gait()-last.gait,2*PI);
        // The pressure pulse is timed to the rear pair completing their power stroke.
        boolean surge=last!=null && speed>.95 && rig.flight()>.65
                && floor((gait+1.7)/(2*PI))>floor((last.gait+1.7)/(2*PI));
        boolean plant=last!=null && last.air && !k.flying() && KnightTransit.active(k.motion())
                && KnightTransit.kind(k.motion())==KnightTransit.LAND;
        return new Sample(feet,rig.world(ROOT,feet,yaw),
                rig.world(Warhorse.hindHeel(rig,-1),feet,yaw),
                rig.world(Warhorse.hindHeel(rig,1),feet,yaw),dir,gait,speed,rig.flight(),k.flying(),surge,plant,wings);
    }

    void tick(ApocalypseKnight k,long now) {
        if(k.getId()!=owner || !k.isAlive()) clear();
        int move=k.motion();
        boolean transit=KnightTransit.active(move);
        if(!k.isAlive() || (transit?KnightTransit.kind(move)==KnightTransit.SHIFT:!k.flying())) {
            if(now-newest>10) clear();
            return;
        }
        // A flying skill, a bank and the following skill share one contiguous path.
        if(now!=newest+1) clear();
        Sample last=track[0];
        Vec3 step=last==null ? Vec3.ZERO : k.position().subtract(last.feet);
        double speed=step.length();
        // Never bridge a teleport or the large client interpolation step from a catch-up packet.
        // Two ordinary orbital steps can arrive together at the fastest part of a turn.
        // A diagonal plunge from 18 blocks up can travel six blocks on the last tick.
        int source=transit?KnightTransit.from(move):move;
        boolean plunge=(source==4 || source==104 || abs(source)==18) && step.y<-.5;
        boolean winged=WeaponPose.winged(source);
        double limit=winged || KnightOrbit.direction(source)!=0?8.5:plunge?6.4:5.2;
        if(speed>limit || abs(step.y)>(winged?7:plunge?3.7:3)) {
            clear();
            last=null;
            speed=0;
        }
        Vec3 dir=speed>.05 ? step.normalize() : last==null ? k.getLookAngle() : last.dir;
        if(last!=null && last.speed>.25) dir=last.dir.lerp(dir,.67).normalize();
        double energy=last==null ? 0 : last.speed*.52+speed*.48;
        // Keep a thin connection as the rider stalls at the top of a reversal.
        if(transit && KnightTransit.kind(move)==KnightTransit.BANK) energy=max(.52,energy);
        System.arraycopy(track,0,track,1,min(count,track.length-1));
        track[0]=sample(k,1,dir,energy,last);
        owner=k.getId();
        motion=move;
        newest=now;
        count=min(track.length,count+1);
    }

    void draw(Radiance g,Fx.Scene scene,ApocalypseKnight k,long now,float partial) {
        if(count<3 || owner!=k.getId() || !k.isAlive()) return;
        double elapsed=now-newest+partial;
        boolean live=now==newest && k.motion()==motion;
        // When a rider returns to the roof the old trail evaporates in place.
        double fade=live?1:1-smooth(elapsed/10);
        if(fade<=0) return;
        Sample head=live?sample(k,partial,track[0].dir,track[0].speed,track[0]):track[0];
        Strip prev=null;
        Primaries last=null;
        for(int i=0;i<count;i++) {
            Sample s=i==0?head:track[i];
            double age=i==0?max(0,elapsed-1):elapsed+i-1;
            if(age>LIFE) break;
            Vec3 p=s.root.subtract(g.eye);
            if(p.dot(g.look)<-5 || p.lengthSqr()>128*128) { prev=null; last=null; continue; }
            double near=smooth((p.length()-2.0)/5);
            if(s.wings!=null && age<11) {
                double energy=near*fade*pow(1-age/11,1.35*g.decay);
                double light=energy*(.28+.72*smooth(s.speed/1.5));
                filament(g,last==null?null:last.left,s.wings.left,s.wings.hue,age,light);
                filament(g,last==null?null:last.right,s.wings.right,s.wings.hue,age,light);
            }
            last=s.wings;
            if(s.plant && age<8) skid(g,s,age,near*fade);
            double power=fade*near*smooth((s.speed-.1)/.95)*(.17+.83*s.lift);
            if(power<.002 && prev==null) continue;
            if(age>1) power*=.25+.75*CastleFlanks.clear(scene,s.root,1.2);
            if(s.surge && age<8 && power>.04) shock(g,p,s.dir,age,power);
            Strip next=section(g,s,p,age,power,prev);
            if(prev!=null && prev.pos.distanceToSqr(next.pos)>.00001)
                connect(g,prev,next,age);
            prev=power<.002?null:next;
        }
    }

    private static void filament(Radiance g,Vec3 previous,Vec3 tip,int hue,double age,double light) {
        Vec3 b=tip.subtract(g.eye);
        light*=smooth((b.length()-.75)/3);
        if(previous==null) {
            g.star(b,.47,hue,light);
            return;
        }
        if(previous.distanceToSqr(tip)>81) return;
        Vec3 a=previous.subtract(g.eye);
        double width=.29*(1-age/11);
        g.beam(a,b,width,hue,light*.91);
        g.beam(a,b,width*.23,0xfffaff,light*.87);
    }

    private record Strip(Vec3 pos,Vec3 edge,Vec3 outer,Vec3 inner,Vec3 port,Vec3 starboard,
                         double heat,double flameL,double flameR) {}
    private static Vec3 across(Vec3 dir) {
        // The last charge can be exactly vertical.
        return dir.cross(abs(dir.y)>.995?new Vec3(0,0,1):UP).normalize();
    }
    private static Strip section(Radiance g,Sample s,Vec3 p,double age,double power,Strip prev) {
        double u=age/LIFE,heat=pow(1-u,1.2*g.decay)*power;
        Vec3 side=across(s.dir),up=side.cross(s.dir);
        Vec3 broad=s.dir.cross(p).normalize();
        if(broad.lengthSqr()<.1) broad=g.left;
        if(prev!=null && prev.edge.dot(broad)<0) broad=broad.reverse();
        // Let the plume rise as it cools. The two wisps occupy different depths
        // in the turn, while the soft cross section always faces the observer.
        Vec3 center=p.add(0,.83*u*u,0);
        double phase=age*.54+.33*s.gait;
        Vec3 curl=side.scale(cos(phase)).add(up.scale(sin(phase)));
        double diameter=(.68+.27*sin(u*PI))*(1-u*u);
        Vec3 offset=curl.scale(diameter*(.42+.42*sin(u*PI)));
        double l=kick(s.gait-.49,age),r=kick(s.gait+.49,age);
        Vec3 jet=s.dir.scale(-.43*age).add(0,-.11*age,0);
        Vec3 port=s.left.subtract(g.eye).add(jet).subtract(side.scale(age*.065));
        Vec3 starboard=s.right.subtract(g.eye).add(jet).add(side.scale(age*.065));
        return new Strip(center,broad.scale(diameter),center.add(offset),center.subtract(offset),
                port,starboard,heat,power*l,power*r);
    }

    // Short, tangential hoof sparks at touchdown. They stay at the original
    // point of contact while the saddle compresses and the rider settles.
    private static void skid(Radiance g,Sample s,double age,double light) {
        Vec3 axis=s.right.subtract(s.left).multiply(1,0,1).normalize();
        Vec3 back=s.dir.multiply(-1,0,-1).normalize();
        if(back.lengthSqr()<.1) back=axis.cross(UP);
        double u=age/8;
        for(int side=-1;side<=1;side+=2) {
            Vec3 foot=side<0?s.left:s.right;
            Vec3 origin=new Vec3(foot.x,s.feet.y+.09,foot.z).subtract(g.eye);
            for(int j=0;j<4;j++) {
                Vec3 dir=back.scale(1.8-.28*j).add(axis.scale(side*(.3+.26*j)));
                Vec3 tip=origin.add(dir.scale(sqrt(u))).add(0,(.12+.16*j)*sin(PI*u),0);
                double fade=light*(1-u)*(1-u);
                g.beam(tip.subtract(dir.scale(.36*(1-u))),tip,.17,j%2==0?ICE:IRIS,fade);
                g.star(tip,.12,CORE,fade);
            }
        }
    }

    private static double kick(double phase,double age) {
        if(age>=6) return 0;
        return (.22+.78*pow(.5+.5*cos(phase+1.7),4))*(1-smooth(age/6));
    }

    private static void connect(Radiance g,Strip a,Strip b,double age) {
        double k=g.intensity*.34;
        if(k>0 && g.spread>0) {
            double size=1.9*g.spread;
            g.stroke(a.pos,b.pos,a.edge.scale(size),b.edge.scale(size),BLUE,BLUE,a.heat*k,b.heat*k);
        }
        g.stroke(a.pos,b.pos,a.edge,b.edge,IRIS,IRIS,a.heat*.76,b.heat*.76);
        g.stroke(a.pos,b.pos,a.edge.scale(.30),b.edge.scale(.30),ICE,ICE,a.heat,b.heat);
        g.stroke(a.outer,b.outer,a.edge.scale(.21),b.edge.scale(.21),CORE,ICE,a.heat*.78,b.heat*.78);
        g.stroke(a.inner,b.inner,a.edge.scale(.32),b.edge.scale(.32),BLUE,IRIS,a.heat,b.heat);
        if(age<7) {
            g.stroke(a.port,b.port,a.edge.scale(.32),b.edge.scale(.32),CORE,ICE,a.flameL,b.flameL);
            g.stroke(a.starboard,b.starboard,a.edge.scale(.32),b.edge.scale(.32),ICE,IRIS,a.flameR,b.flameR);
        }
    }

    // A broken cone of compressed vapour, perpendicular to the actual velocity.
    private static void shock(Radiance g,Vec3 p,Vec3 dir,double age,double power) {
        Vec3 side=across(dir),up=side.cross(dir);
        double u=age/8,light=.68*power*sin(PI*sqrt(u))*(1-u);
        double r=.53+2.24*sqrt(u);
        Vec3 origin=p.subtract(dir.scale(age*.14));
        Vec3 last=null;
        for(int j=0;j<=24;j++) {
            double a=PI*j/12+.19;
            Vec3 spoke=side.scale(cos(a)).add(up.scale(sin(a)));
            Vec3 rim=origin.add(spoke.scale(r));
            if(j%6>0) {
                g.beam(last,rim,.16,ICE,light);
                if(j%6==1) g.beam(rim,rim.subtract(dir.scale(1.65)).add(spoke.scale(.6)),.26,IRIS,light*.72);
            }
            last=rim;
        }
    }
}
