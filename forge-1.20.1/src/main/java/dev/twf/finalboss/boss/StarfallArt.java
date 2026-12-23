package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Rebuild the entire volley from the lock and its age, never one packet per lance. */
final class StarfallArt {
    private static final int MINT=0x44ffd1, ICE=0x77dfff, VIOLET=0xb584ff;
    private StarfallArt() {}

    static void draw(KnightClient.Mesh mesh,Radiance g,Fx.Shape s,Vec3 a,Vec3 b,double time,double opacity) {
        int wave=(int)s.width()/64, tick=(int)s.width()%64;
        double partial=time-floor(time);
        if(s.kind()==Fx.Kind.SKY_BELT) {
            boolean finale=s.color()==Starfall.ROSE;
            Starfall.belts(a,b,finale,(int)s.width(),(from,to,strand,i)->{
                needle(mesh,g,from,to,partial,Starfall.beltColor(finale,strand),
                        s.width()>=Starfall.ARM,opacity,i);
                return false;
            });
            Vec3 axis=b.subtract(a).normalize(), u=Starfall.tangent(axis), v=axis.cross(u);
            ring(g,a.add(axis.scale(finale?6:5)),u,v,finale?2.6:2.15,time*.07,opacity);
            return;
        }
        if(s.kind()==Fx.Kind.SKY_WEAVE) {
            boolean hot=tick>=30;
            Starfall.weave(a,b,wave,tick,(from,to,strand,i)->{
                boolean tilted=s.color()==Starfall.ROSE;
                int rgb=tilted?(strand==0?VIOLET:Starfall.ROSE):strand==0?ICE:strand==1?Starfall.GOLD:0xff8b4e;
                needle(mesh,g,from,to,partial,rgb,hot,opacity*(hot?1:.63)*(tilted?.64:1),i);
                return false;
            });
            return;
        }
        boolean twin=s.color()==Starfall.ROSE;
        Vec3 axis=b.subtract(a).normalize(), u=Starfall.tangent(axis), v=axis.cross(u);
        double age=tick-1+partial;
        double power=opacity*min(1,(age+3)/9);
        Starfall.shell(a,b,twin,wave,tick,(from,to,layer,i)->{
            int rgb=Starfall.shellColor(twin,layer,i);
            boolean hot=tick>=Starfall.ARM;
            // Foreshorten the needles as they converge. A single spark replaces
            // the dense last few pixels, avoiding a screen-filling white flash.
            double size=Starfall.radius(twin,layer,age);
            if(size>1.1) needle(mesh,g,from,to,partial,rgb,hot,power*min(.88,size*size/105),i);
            return false;
        });
        // In the double spiral the first burst must be visible while the
        // second layer is still converging. Only the inbound side draws it.
        if(twin && tick<=Starfall.end(true,0) && Starfall.radius(true,0,age)<2.2)
            g.star(a,1.06,Starfall.ROSE,opacity);
        int layer=twin?1:0;
        double r=Starfall.radius(twin,layer,age);
        if(r<2.2) { g.star(a,1.06,s.color(),opacity); return; }
        double target=min(b.distanceTo(a),r);
        double width=max(.52,target*sin(Starfall.aperture(twin,layer))-Starfall.HIT);
        // Two aligned rings show the depth of the opening, including from inside.
        Vec3 gate=a.add(axis.scale(target));
        ring(g,gate,u,v,width,time*.096,power);
        if(r>target+1.5) {
            double angle=Starfall.aperture(twin,layer);
            Vec3 pole=axis.scale(r*cos(angle));
            double lip=r*sin(angle)-.5;
            ring(g,a.add(pole),u,v,lip,-time*.06,power*.82);
            // Mark the opposing aperture more softly. The bright chevrons
            // and travelling wisps still guide the pilot to the chosen exit.
            ring(g,a.subtract(pole),u,v,lip,time*.06,power*.4);
        }
        for(int j=0;j<3;j++) {
            double t=(time*.055+j/3.)%1;
            g.star(a.lerp(gate,t),.15+.16*t,MINT,power);
        }
    }
    private static void ring(Radiance g,Vec3 c,Vec3 u,Vec3 v,double radius,double angle,double power) {
        Vec3 last=c.add(Starfall.radial(u,v,angle,radius));
        for(int j=1;j<=40;j++) {
            double a=angle+PI*j/20;
            Vec3 next=c.add(Starfall.radial(u,v,a,radius));
            g.beam(last,next,.255,MINT,power);
            if(j%10==0) {
                Vec3 tip=c.add(Starfall.radial(u,v,a,radius*.70));
                g.beam(last,tip,.18,MINT,power);
                g.beam(tip,c.add(Starfall.radial(u,v,a+.16,radius)),.18,MINT,power);
                g.star(next,.51,MINT,power);
            }
            last=next;
        }
    }
    private static void needle(KnightClient.Mesh m,Radiance g,Vec3 from,Vec3 to,double u,int rgb,
                               boolean live,double glow,int index) {
        Vec3 p=from.lerp(to,u);
        if(p.dot(g.look)<.14) return;
        double fade=min(1,max(0,(p.length()- .25)*.75))*glow;
        if(fade<.02) return;
        Vec3 motion=to.subtract(from);
        Vec3 tail=p.subtract(motion.scale(live?1.65:.70));
        if(p.lengthSqr()>96*96) {
            // Keep a single bright silhouette past the old 112-block cutoff.
            m.beam(p,tail,live?.34:.18,((int)(fade*225)<<24)|rgb);
            return;
        }
        if(motion.lengthSqr()>.0001) {
            g.beam(p,tail,live?.40:.20,rgb,fade*.88);
            m.beam(p,tail,live?.10:.066,((int)(fade*208)<<24)|rgb);
        }
        // Each lance keeps an opaque, faceted head against daylight and glowing clouds.
        double r=live?.31:.215;
        Vec3 w=g.left.scale(r), h=g.up.scale(r);
        m.quad(p.add(h),p.add(w),p.subtract(h),p.subtract(w),((int)(fade*235)<<24)|rgb);
        g.disc(p,r*3.1,rgb,fade*.94);
        g.disc(p,r*.98,0xfffaee,fade);
        if(index%6==0) g.star(p,r*1.75,rgb,fade);
    }
}
