package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** The tower's ivory masonry, cut in the same vertex batch as the rider and spell meshes. */
final class TowerMasonry {
    // Axis-aligned strokes on a seven-cell grid. Each entry is x0, y0, x1, y1.
    // A battlement, a sun key, a broken moon and a forked lightning mark.
    private static final int[][] RUNES={
            {-2,1,-2,3, 2,1,2,3, -2,1,2,1, 0,-3,0,3, -1,-2,1,-2},
            {-2,2,2,2, -2,-1,-2,2, 2,-1,2,2, -2,-1,2,-1, 0,-3,0,-1, 0,0,0,0},
            {-2,-2,-2,2, -2,2,1,2, -2,-2,1,-2, 0,0,2,0, 2,0,2,1, 0,-3,0,-2},
            {-2,2,1,2, 1,0,1,3, -1,0,1,0, -1,-3,-1,0, -1,-2,2,-2}
    };
    private static final Vec3 FRONT=new Vec3(0,0,1);
    private TowerMasonry() {}

    private static int paint(int rgb,double alpha) {
        return (rgb&0xffffff)|((int)(min(1,alpha)*255)<<24);
    }
    private static void face(KnightClient.Mesh m,Vec3 c,Vec3 x,Vec3 y,int color) {
        Vec3 a=c.subtract(x),b=c.add(x);
        m.quad(a.subtract(y),b.subtract(y),b.add(y),a.add(y),color);
    }

    // Layer the full incision first so that the bright inlay joins across corners.
    private static void carve(KnightClient.Mesh m,Vec3 c,Vec3 x,Vec3 y,Vec3 z,int id,int hue,double alpha) {
        double cell=min(x.length(),y.length())*.185;
        Vec3 u=x.normalize().scale(cell),v=y.normalize().scale(cell);
        int[] rune=RUNES[id&3];
        for(int layer=0;layer<2;layer++) {
            double w=layer==0?.83:.34;
            Vec3 plane=c.add(z.scale(layer==0?.04:.08));
            int ink=paint(layer==0?0x482165:hue,alpha);
            for(int i=0;i<rune.length;i+=4) {
                double dx=(rune[i+2]-rune[i])*.5,dy=(rune[i+3]-rune[i+1])*.5;
                Vec3 p=plane.add(u.scale(rune[i]+dx)).add(v.scale(rune[i+1]+dy));
                face(m,p,u.scale(dx+w),v.scale(dy+w),ink);
            }
        }
    }

    // Orthogonal half-axes. For camera-relative effects, only detail the exposed end.
    static void brick(KnightClient.Mesh m,Vec3 c,Vec3 x,Vec3 y,Vec3 z,int rune,int hue,double alpha) {
        if(c.dot(z)>0) { z=z.reverse(); x=x.reverse(); }
        block(m,c,x,y,z,rune,hue,alpha);
    }
    private static void block(KnightClient.Mesh m,Vec3 c,Vec3 x,Vec3 y,Vec3 z,int rune,int hue,double alpha) {
        if(alpha<.025) return;
        face(m,c.subtract(z),x,y,paint(0x9991b2,alpha));
        face(m,c.subtract(x),z,y,paint(0x9287ae,alpha));
        face(m,c.add(x),z,y,paint(0xb4aec8,alpha));
        face(m,c.subtract(y),x,z,paint(0x716388,alpha));
        face(m,c.add(y),x,z,paint(0xfff8ee,alpha));
        Vec3 front=c.add(z);
        // Thin bevels catch a warm upper highlight and leave a violet mortar line below.
        Vec3 a=front.subtract(x),b=front.add(x);
        Vec3 inner=front.add(z.scale(.13)),u=x.scale(.92),v=y.scale(.86);
        Vec3 l=inner.subtract(u),r=inner.add(u);
        m.quad(a.subtract(y),b.subtract(y),r.subtract(v),l.subtract(v),paint(0x9e92af,alpha));
        m.quad(a.add(y),b.add(y),r.add(v),l.add(v),paint(0xfffdf5,alpha));
        m.quad(a.subtract(y),a.add(y),l.add(v),l.subtract(v),paint(0xbab5cd,alpha));
        m.quad(b.subtract(y),b.add(y),r.add(v),r.subtract(v),paint(0xf6eef2,alpha));
        face(m,inner,u,v,paint(rune<0?0xccc9d9:0xe9e5e4,alpha));
        if(rune>=0) {
            // Short broken flecks, like the tooling marks in the roof blocks.
            Vec3 edge=inner.add(z.scale(.02));
            face(m,edge.add(x.scale(.72)).add(y.scale(.51)),x.scale(.12),y.scale(.058),paint(0xccc4cc,alpha));
            face(m,edge.subtract(x.scale(.65)).subtract(y.scale(.58)),x.scale(.19),y.scale(.063),paint(0xfff7ee,alpha));
            carve(m,inner,x,y,z,rune,hue,alpha);
        }
    }

    // A broken arch behind the helmet. The front of this local plane is always +Z.
    static void halo(KnightClient.Mesh m,double t,int hue,boolean eclipse) {
        double turn=eclipse?PI/12-t*.013:PI/2-t*.009;
        for(int i=0;i<6;i++) {
            double a=turn+i*PI/3;
            double lift=.048*sin(t*.074+i*PI/3);
            double radius=(eclipse?1.71:1.48)+lift;
            double pitch=-.39+.12*sin(t*.07+i*PI/3);
            for(int j=-1;j<=1;j++) {
                double angle=a+j*.246;
                Vec3 radial=new Vec3(cos(angle),sin(angle),0),x=new Vec3(radial.y,-radial.x,0);
                Vec3 y=radial.scale(cos(pitch)).add(FRONT.scale(sin(pitch))),z=x.cross(y);
                boolean key=j==0;
                Vec3 p=radial.scale(radius-(key?0:.05)).add(0,0,key?0:-.065);
                block(m,p,x.scale(key?.177:.131),y.scale(key?.168:.072),z.scale(.087),
                        key?i:-1,hue,key?1:.88);
                if(key) {
                    Vec3 seam=p.subtract(y.scale(.17)).add(z.scale(.03));
                    face(m,seam,x.scale(.139),z.scale(.019),paint(hue,.94));
                }
            }
        }
    }
}
