package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Client-only survey marks for the practice roof. No blocks, particles or hitboxes. */
final class RangeArt {
    private static final int GOLD=0xffcf78, ICE=0x80eaff, IRIS=0x9874ff;
    private static final int[] SIGNS={-1,1};
    private RangeArt() {}

    static void draw(KnightClient.Mesh m,Radiance g,Fx.Scene scene,float time,boolean idle) {
        if(scene.sites().isEmpty() || scene.radius()<=0) return;
        Vec3 c=scene.sites().get(0).subtract(g.eye).add(0,.046,0);
        double r=scene.radius();
        if(c.lengthSqr()>80*80) return;
        // Natural battlements already mark the perimeter; their corners contain actual towers.
        if((scene.occupied() & Fx.Scene.CASTLE_ROOF)==0) for(int sx:SIGNS) for(int sz:SIGNS) {
            Vec3 p=c.add(sx*(r-.07),0,sz*(r-.07));
            for(int i=0;i<3;i++) {
                Vec3 a=p.add(-sx*(.58+i*.36),0,0);
                Vec3 b=p.add(0,0,-sz*(.58+i*.36));
                m.beam(a,b,i==1?.085:.046,i==1?0xcaffcf78:0x9789a8ff);
            }
            if(!idle) continue;
            Vec3 gem=p.add(0,.71+.07*sin(time*.07+sx*sz),0);
            Vec3 tip=gem.add(0,.54,0),foot=gem.add(0,-.46,0);
            for(int s:SIGNS) {
                Vec3 x=gem.add(.19*s,0,0),z=gem.add(0,0,.19*s);
                m.quad(tip,x,foot,z,0xbc8574fb);
                m.quad(tip,z,foot,gem.add(-.19*s,0,0),0xad495aca);
                m.beam(x,tip,.037,0xdfbaeaff);
            }
            g.star(tip,.21,GOLD,.83);
            g.pool(p,.83,IRIS,.52);
        }
        if(!idle) return;
        Vec3 target=c.add(0,0,-3);
        m.ring(target,1.41,.046,0xcfaf88ff);
        m.ring(target,1.55,.078,0xb580eaff);
        g.ring(target,1.55,.17,IRIS,.46);
        g.pool(target,2.25,IRIS,.45);
        for(int i=0;i<8;i++) {
            double a=i*PI/4;
            Vec3 spoke=new Vec3(cos(a),0,sin(a));
            Vec3 side=new Vec3(-spoke.z,0,spoke.x).scale(.105);
            Vec3 p=target.add(spoke.scale(1.6));
            m.quad(p.add(spoke.scale(.43)),p.add(side),p.subtract(spoke.scale(.13)),p.subtract(side),
                    i%2==0?0xeaffcf78:0xdc80eaff);
        }
        graduations(m,g,target,scene.radius());
        astrolabe(m,g,target.add(0,2.04,-2.32),time);
    }

    // One notch per block from the target, with brass divisions and low arcs every three.
    private static void graduations(KnightClient.Mesh m,Radiance g,Vec3 target,int r) {
        for(int side:SIGNS) {
            Vec3 start=target.add(side*1.46,0,0);
            m.beam(start.add(0,0,.98),start.add(0,0,r+3),.028,0xb67984eb);
            for(int d=1;d<=r+3;d++) {
                boolean major=d%3==0;
                Vec3 p=start.add(0,0,d);
                m.beam(p.add(-side*.08,0,0),p.add(side*(major?.54:.21),0,0),
                        major?.078:.052,major?0xfaffcf78:0xc0a9e9ff);
                if(major) g.pool(p,.39,GOLD,.52);
            }
        }
        for(int d=3;d<=r+3;d+=3) {
            // The arc ends at the edge of each scale, even on the smallest practice roof.
            double from=acos(min(1.,r/(double)d)), to=acos(2.17/d);
            int n=max(6,(int)ceil(d*(to-from)*1.35));
            for(int side:SIGNS) {
                Vec3 prev=target.add(side*d*cos(from),0,d*sin(from));
                for(int i=1;i<=n;i++) {
                    double a=from+(to-from)*i/n;
                    Vec3 next=target.add(side*d*cos(a),0,d*sin(a));
                    if(i%5!=0) m.beam(prev,next,.047,0x927e8ff9);
                    prev=next;
                }
            }
        }
    }

    private static Vec3 rim(Vec3 hub,double a,double r) {
        return hub.add(r*cos(a),r*sin(a),0);
    }
    private static int ink(int color,double opacity) { return color|((int)(255*opacity)<<24); }

    // An open sight behind the rider. It fades when the camera passes through its plane.
    private static void astrolabe(KnightClient.Mesh m,Radiance g,Vec3 hub,float time) {
        double light=min(1,(-hub.z-.65)/2.8);
        if(light<=0 || hub.dot(g.look)<-4) return;
        double start=-PI/6,step=PI/48;
        for(int i=0;i<=64;i++) {
            double a=start+i*step;
            Vec3 edge=rim(hub,a,3.58);
            if(i<64) {
                Vec3 next=rim(hub,a+step,3.58);
                m.quad(edge,next,rim(hub,a+step,3.34),rim(hub,a,3.34),ink(0x4144a2,.34*light));
                m.beam(edge,next,.038,ink(IRIS,.95*light));
                if(i%8<7) m.beam(rim(hub,a,3.28),rim(hub,a+step,3.28),.052,ink(ICE,.82*light));
                g.beam(edge,next,.14,IRIS,.47*light);
            }
            boolean major=i%8==0;
            Vec3 tip=rim(hub,a,major?3.94:i%4==0?3.72:3.53);
            m.beam(rim(hub,a,3.38),tip,major?.081:.037,ink(GOLD,(major?.98:.74)*light));
            if(!major) continue;
            Vec3 point=rim(hub,a,3.68);
            double size=i==32?.45:.23;
            Firmament.spark(m,point,size,ink(0xffebaf,light));
            g.star(point,size,GOLD,light*(.74+.20*cos(i-time*.07)));
        }
        // Twin pinpricks glide along the inner arc. No sweeping telegraph across the floor.
        double u=.5-.5*cos(time*.023);
        for(int s:SIGNS) {
            double a=PI*.5+s*u*PI*.62;
            g.star(rim(hub,a,3.28),.24,ICE,.86*light);
        }
    }
}
