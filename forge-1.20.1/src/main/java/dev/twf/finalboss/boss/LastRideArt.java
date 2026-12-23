package dev.twf.finalboss.boss;

import com.mojang.math.Axis;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** One moving seam opens into a full cavalry wedge. All inputs are camera relative. */
final class LastRideArt {
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final int ICE=0x74eaff, ROSE=0xeb8bff, WHITE=0xecffff;
    private LastRideArt() {}
    private static double unit(double t) { return max(0,min(1,t)); }

    static void draw(KnightClient.Mesh m,Radiance g,Vec3 crown,Vec3 lock,int bits,double t,double opacity) {
        if(t<0 || t>=45 || lock.lengthSqr()>104*104) return;
        for(int r=0;r<LastRide.ranks(bits);r++) {
            double age=t-r*4;
            if(age<0) continue;
            Vec3 front=LastRide.forward(bits,r),side=LastRide.flank(front);
            Vec3 gate=LastRide.center(lock,front,r,0,0);
            int tint=r==0?ICE:ROSE;
            if(age<16) {
                Vec3 pulse=crown.lerp(gate,unit(age/7));
                g.beam(crown,pulse,.24,tint,opacity*unit((13-age)/5));
                g.star(pulse,1.16,tint,opacity);
                if(age<5) continue;
                double open=unit((age-5)/4);
                for(int lane=-LastRide.flankCount(r);lane<=LastRide.flankCount(r);lane++) {
                    Vec3 root=LastRide.center(lock,front,r,lane,0);
                    Vec3 p=gate.lerp(root,open);
                    g.beam(gate,p,.19,tint,opacity*open);
                    g.beam(p.add(0,-1.35*open,0),p.add(0,2.4*open,0),.53,tint,opacity*.71);
                    g.star(p,1.27*open,tint,opacity);
                    // Short forward streaks travel with each emerging horse.
                    Vec3 snout=p.add(front.scale(1.6)).add(0,.87,0);
                    g.beam(snout,snout.add(front.scale(open*7)),.105,WHITE,.77*opacity);
                }
            }
            double alpha=opacity*unit((age-6)/4)*unit((45-t)/3);
            if(alpha<.01) continue;
            for(int lane=-LastRide.flankCount(r);lane<=LastRide.flankCount(r);lane++) {
                Vec3 pos=LastRide.center(lock,front,r,lane,t);
                if(pos.dot(g.look)<-11) continue;
                float stride=(float)(age*1.65+lane*3.17);
                double near=alpha*unit((pos.length()-.6)*.58);
                Vec3 feet=pos.add(0,-1.25+.082*sin(stride*.42),0);
                if(near>.018 && pos.dot(g.look)>-2.7 && pos.lengthSqr()<54*54) {
                    float ghost=m.ghost;
                    m.p.pushPose();
                    m.p.translate(feet.x,feet.y,feet.z);
                    m.p.mulPose(Axis.YP.rotation((float)-atan2(front.z,front.x)));
                    m.ghost=(float)near;
                    if(lane==0) KnightModel.draw(m,stride,true,false,r==0?Celestial.MOON:Celestial.STARS);
                    else Warhorse.draw(m,stride,true,false);
                    m.ghost=ghost;
                    m.p.popPose();
                }
                Vec3 brow=feet.add(front.scale(1.53)).add(0,2.07,0);
                g.disc(brow,.93,tint,.74*near);
                g.beam(brow.subtract(side.scale(.42)),brow.add(side.scale(.42)),.15,WHITE,near);
                g.disc(pos,1.44,tint,.37*near);
                if(age<=14) continue;
                // Taper two flanking wakes and a raised plume back along the actual lane.
                for(int i=-1;i<=1;i++) {
                    Vec3 root=feet.add(side.scale(i*.4)).add(0,i==0?1.9:.68,0);
                    Vec3 last=root;
                    for(int j=1;j<=7;j++) {
                        double v=j/7., length=min((age-14)*LastRide.SPEED,i==0?9:6.4);
                        Vec3 next=root.subtract(front.scale(length*v))
                                .add(side.scale(v*(.62*i+.26*sin(stride*.32-j))))
                                .add(0,v*(.46*cos(stride*.38+i-j*.74)-.39),0);
                        g.beam(last,next,.41*(1-v*.85),j==1?WHITE:tint,alpha*(1-v*.96));
                        last=next;
                    }
                }
                // Keep the denser hoof impact fans on the lead mount only.
                if(lane==0) {
                    Vec3 from=gate.add(0,-1.25,0);
                    KineticWake.hooves(m,g,from,from.add(front.scale(28*LastRide.SPEED)),
                            front,tint,age-14,28);
                }
            }
        }
    }
}
