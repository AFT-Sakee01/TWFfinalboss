package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

/** Flat-shaded metalwork, using local-space key light and a cool rim along the back edge. */
final class ForgeMesh {
    private static final Vec3 KEY=new Vec3(.57,.75,.34).normalize();
    private static final Vec3 RIM=new Vec3(-.82,.39,-.42).normalize();
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final Vec3 X=new Vec3(1,0,0);

    static Vec3 v(double x,double y,double z) { return new Vec3(x,y,z); }
    private static int channel(double value) { return Math.max(0,Math.min(255,(int)value)); }
    private static int lit(KnightClient.Mesh m,int rgb,Vec3 normal) {
        Vec3 n=normal.normalize();
        double key=Math.max(0,n.dot(KEY)), rim=Math.max(0,n.dot(RIM));
        double light=.62+.46*key+Math.max(-.17,.14*n.y)+.22*rim;
        double spec= Math.pow(key,12)*36+Math.pow(rim,8)*17;
        double r=(rgb>>16&255)*light+spec+rim*18;
        double g=(rgb>>8&255)*light+spec+rim*23;
        double b=(rgb&255)*light+spec*.83+rim*39+4;
        return (rgb&0xff000000) | (channel(r*(1-m.flash)+m.flash*255)<<16)
                | (channel(g*(1-.65*m.flash))<<8) | channel(b*(1-.65*m.flash));
    }
    static void facet(KnightClient.Mesh m,Vec3 a,Vec3 b,Vec3 c,Vec3 d,int color) {
        Vec3 n=b.subtract(a).cross(d.subtract(a));
        if (n.lengthSqr()<1e-12) n=b.subtract(a).cross(c.subtract(a));
        m.quad(a,b,c,d,lit(m,color,n.y<0 ? n.scale(-1) : n));
    }
    private static void join(KnightClient.Mesh m,Vec3[] base,Vec3[] top,Vec3 center,int color) {
        for (int i=0;i<base.length;i++) {
            int j=(i+1)%base.length;
            Vec3 a=base[i],b=base[j],c=top[j],d=top[i];
            Vec3 n=b.subtract(d).cross(c.subtract(a));
            if (n.dot(a.subtract(center))<0) n=n.scale(-1);
            m.quad(a,b,c,d,lit(m,color,n));
        }
    }
    private static void cap(KnightClient.Mesh m,Vec3[] ring,Vec3 center,Vec3 n,int color) {
        int ink=lit(m,color,n);
        for (int i=0;i<ring.length;i++) m.quad(center,ring[i],ring[(i+1)%ring.length],center,ink);
    }
    static void tube(KnightClient.Mesh m,Vec3 a,Vec3 b,double r0,double r1,int sides,int color) {
        Vec3 d=b.subtract(a).normalize();
        if (d.lengthSqr()<.001) return;
        Vec3 u=d.cross(Math.abs(d.y)>.92?X:UP).normalize(),w=d.cross(u);
        Vec3[] bottom=new Vec3[sides],top=new Vec3[sides];
        for (int i=0;i<sides;i++) {
            double t=(i+.5)*Math.PI*2/sides;
            Vec3 offset=u.scale(Math.cos(t)).add(w.scale(Math.sin(t)));
            bottom[i]=a.add(offset.scale(r0)); top[i]=b.add(offset.scale(r1));
        }
        join(m,bottom,top,a.lerp(b,.5),color);
        if (r0>.0001) cap(m,bottom,a,d.scale(-1),color);
        if (r1>.0001) cap(m,top,b,d,color);
    }
    static void loft(KnightClient.Mesh m,int color,double[]... rows) { surface(m,color,true,rows); }
    static void hull(KnightClient.Mesh m,int color,double[]... rows) { surface(m,color,false,rows); }
    private static void surface(KnightClient.Mesh m,int color,boolean upright,double[][] rows) {
        Vec3[] prev=null;
        Vec3 last=null;
        Vec3 axis=upright?UP:X;
        if (rows[0][upright?1:0]>rows[rows.length-1][upright?1:0]) axis=axis.scale(-1);
        for (int k=0;k<rows.length;k++) {
            double[] q=rows[k];
            Vec3 mid=v(q[0],q[1],q[2]);
            Vec3[] pts=new Vec3[8];
            for (int i=0;i<8;i++) {
                double a=(i+.5)*Math.PI/4;
                double x=Math.cos(a)*q[3]/.92387953, z=Math.sin(a)*q[4]/.92387953;
                pts[i]=upright?mid.add(x,0,z):mid.add(0,x,z);
            }
            if (prev==null) cap(m,pts,mid,axis.scale(-1),color);
            else join(m,prev,pts,mid.lerp(last,.5),color);
            if (k==rows.length-1) cap(m,pts,mid,axis,color);
            prev=pts; last=mid;
        }
    }
}
