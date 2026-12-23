package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Camera-relative spell geometry. A packet describes one whole gate, blade or lance. */
final class AerialArt {
    private static final Vec3 X=new Vec3(1,0,0), UP=new Vec3(0,1,0), Z=new Vec3(0,0,1);
    private static final int WHITE=0xfff6dd;
    private AerialArt() {}

    static void draw(KnightClient.Mesh m,Radiance g,Fx.Shape s,Vec3 a,Vec3 b,double time,double opacity) {
        int rgb=s.color();
        double width=s.width();
        switch(s.kind()) {
            case AIRSPACE -> boundary(g,a,b,rgb,time,opacity);
            case SKY_BLADE -> blade(m,g,a,b,rgb,width,time,opacity);
            case SKY_PATH -> path(m,g,a,b,rgb,width,time,opacity);
            case SKY_LANCE -> spear(m,g,a,b,rgb,width>0,time,opacity);
            case SKY_SPHERE -> sphere(g,a,width,rgb,time,opacity);
            default -> throw new IllegalArgumentException("Not an aerial shape");
        }
    }
    private static Vec3 unit(Vec3 x,Vec3 y,double angle) {
        return x.scale(cos(angle)).add(y.scale(sin(angle)));
    }
    private static Vec3 normal(Vec3 dir) {
        return dir.cross(abs(dir.y)>.97?X:UP).normalize();
    }
    private static int color(int rgb,double alpha) {
        return rgb|((int)(min(1,alpha)*255)<<24);
    }
    private static void boundary(Radiance g,Vec3 min,Vec3 max,int rgb,double t,double opacity) {
        for(int i=0;i<4;i++) {
            Vec3 base=new Vec3((i&1)==0?min.x:max.x,min.y,(i&2)==0?min.z:max.z);
            Vec3 top=new Vec3(base.x,max.y,base.z);
            g.beam(base,top,.15,rgb,.46*opacity);
            for(int n=0;n<6;n++) {
                Vec3 p=base.lerp(top,(t*.006+n/6.)%1);
                g.star(p,.26,rgb,opacity*.72);
            }
            Vec3 d=(i==0 || i==3)?X.scale((i==0?1:-1)*(max.x-min.x)):Z.scale((i==1?1:-1)*(max.z-min.z));
            g.beam(top,top.add(d),.13,rgb,.48*opacity);
            g.beam(base,base.add(d),.13,rgb,.48*opacity);
            // Gates on a nearby wall gain short vertical marks as the player approaches.
            double near=1-min(1,abs(d.x==0?base.x:base.z)/6);
            if(near>0) for(int j=1;j<16;j++) {
                Vec3 p=base.add(d.scale(j/16.));
                g.beam(p,p.add(0,top.y-base.y,0),.062,rgb,.33*near*opacity);
            }
        }
    }
    private static void hoop(Radiance g,Vec3 c,Vec3 u,Vec3 v,double r,double spin,double w,int rgb,double alpha,int count) {
        Vec3 last=c.add(unit(u,v,spin).scale(r));
        for(int i=1;i<=count;i++) {
            Vec3 next=c.add(unit(u,v,spin+i*2*PI/count).scale(r));
            g.beam(last,next,w,rgb,alpha);
            if(i%(count/4)==0) g.star(next,min(.42,r*.16),rgb,alpha);
            last=next;
        }
    }
    private static void sphere(Radiance g,Vec3 c,double r,int rgb,double time,double alpha) {
        double angle=time*.045;
        hoop(g,c,X,Z,r,angle,.14,rgb,.94*alpha,48);
        for(int i=0;i<3;i++) {
            Vec3 axis=unit(X,Z,i*PI/3+angle*.45);
            hoop(g,c,axis,UP,r,angle+i*.58,.11,rgb,.76*alpha,40);
        }
        // Compass teeth at both poles keep the silhouette readable from inside.
        for(int j=0;j<24;j++) {
            Vec3 radial=unit(X,Z,j*PI/12-angle*.45);
            Vec3 p=c.add(radial.scale(r));
            double h=(j%3==0?.15:.053)*r;
            g.beam(p.subtract(UP.scale(h)),p.add(UP.scale(h)),.085,WHITE,alpha*.83);
        }
        g.star(c,.78,rgb,alpha);
    }
    private static void path(KnightClient.Mesh m,Radiance g,Vec3 a,Vec3 b,int rgb,double w,double time,double alpha) {
        Vec3 dir=b.subtract(a).normalize();
        if(dir.lengthSqr()<.1) return;
        Vec3 left=normal(dir), up=left.cross(dir);
        boolean hot=w<0;
        double r=abs(w);
        g.beam(a,b,hot?1.35:.28,rgb,alpha*(hot?.93:.54));
        m.beam(a,b,hot?.2:.062,color(WHITE,.9*alpha));
        for(int i=0;i<4;i++) {
            Vec3 off=unit(left,up,i*PI/2+.78).scale(r);
            g.beam(a.add(off),b.add(off),.10,rgb,.62*alpha);
        }
        // Moving gates establish the direction of travel before the horse commits.
        for(int i=0;i<4;i++) {
            double u=(i*.25+time*.017)%1;
            Vec3 point=a.lerp(b,u);
            hoop(g,point,left,up,r,time*.08+i,.105,rgb,(.36+.52*u)*alpha,16);
        }
        hoop(g,b,left,up,r,-time*.12,.21,rgb,alpha,24);
        g.star(b,hot?1.45:.6,rgb,alpha);
    }
    private static void blade(KnightClient.Mesh m,Radiance g,Vec3 a,Vec3 b,int rgb,double width,double t,double alpha) {
        boolean live=width>0;
        double r=abs(width);
        Vec3 dir=b.subtract(a).normalize();
        // Project the teeth perpendicular to the hand. Keep a stable in-plane
        // tangent for the two vertical clock faces, even at the poles.
        Vec3 span=(abs(dir.z)<1e-6?new Vec3(-dir.y,dir.x,0):
                abs(dir.x)<1e-6?new Vec3(0,dir.z,-dir.y):
                UP.subtract(dir.scale(dir.y))).normalize().scale(r);
        // Keep the full blade, including a retreating half entirely on one
        // side of the camera. Only the decorative teeth use a local window.
        double length=a.distanceTo(b);
        double start=max(0,min(length-148,-a.dot(dir)-74));
        Vec3 first=a.add(dir.scale(start)), last=a.add(dir.scale(min(length,start+148)));
        g.beam(a,b,live?1.12:.28,rgb,alpha*(live?.97:.45));
        m.beam(a,b,live?.18:.046,color(live?WHITE:rgb,alpha));
        for(int sign:new int[]{-1,1}) {
            Vec3 offset=span.scale(sign);
            g.beam(a.add(offset),b.add(offset),.122,rgb,alpha*.8);
            for(int i=0;i<24;i++) {
                double u=(i/24.+t*.009*sign+100)%1;
                Vec3 p=first.lerp(last,u);
                Vec3 tip=p.add(offset.scale(.88));
                g.beam(p.subtract(dir.scale(1.12)),tip,live?.25:.09,rgb,.67*alpha);
                g.beam(tip,p.add(dir.scale(.38)),.073,WHITE,.68*alpha);
                if(i%3==0) g.star(tip,.32,rgb,.93*alpha);
            }
        }
        g.star(a,1,rgb,alpha);
        g.star(b,1,rgb,alpha);
    }
    private static void spear(KnightClient.Mesh m,Radiance g,Vec3 tip,Vec3 to,int rgb,boolean live,double t,double alpha) {
        Vec3 dir=to.subtract(tip).normalize(), left=normal(dir), up=left.cross(dir);
        Vec3 neck=tip.subtract(dir.scale(1.24)), tail=tip.subtract(dir.scale(3.5));
        m.beam(tail,tip,.112,color(WHITE,alpha));
        g.beam(tail,tip,.37,rgb,.8*alpha);
        if(live) {
            g.beam(tip.subtract(dir.scale(7)),tip,.7,rgb,.66*alpha);
            g.star(tip,.82,rgb,alpha);
        } else hoop(g,tail,left,up,.91,t*.083,.115,rgb,.83*alpha,16);
        for(int i=0;i<4;i++) {
            Vec3 edge=unit(left,up,t*.104+i*PI/2);
            Vec3 barb=neck.add(edge.scale(.36));
            g.beam(tip,barb,.157,rgb,.94*alpha);
            m.beam(tip,barb,.088,color(rgb,.97*alpha));
            g.beam(barb,neck.add(dir.scale(.3)),.099,WHITE,.86*alpha);
            g.beam(tail.add(edge.scale(.29)),tail.add(dir.scale(.7)),.122,rgb,.83*alpha);
        }
    }
}
