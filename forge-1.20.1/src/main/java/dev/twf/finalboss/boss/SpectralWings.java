package dev.twf.finalboss.boss;

import static dev.twf.finalboss.boss.ForgeMesh.*;
import static java.lang.Math.*;
import net.minecraft.world.phys.Vec3;

/** Blade-feathers anchored to the barding. The distal wing lags the shoulder
 * through each stroke and folds back during a charge. All points are saddle-local. */
final class SpectralWings {
    private static final int WHITE=0xfff6ffff, NIGHT=0xff211a4e;
    private static final int[] SIDES={-1,1};
    private record Palette(int edge,int spark,int glass,int shadow) {}
    private static final Palette DAWN=new Palette(0xffffdf86,0xff7cfbff,0xb04bcbff,0xbd4954cf);
    private static final Palette ECLIPSE=new Palette(0xffffa6cd,0xffebd8ff,0xb8c278ff,0xb85f36bb);

    private SpectralWings() {}

    static double spread(int move,float age,boolean broken) {
        double u=broken?1-age/12:move==605 || move==705?age/21:1;
        u=max(0,min(1,u));
        return u*u*(3-2*u);
    }

    // +X is forward. Both links retain their length as the joint angles change.
    private static Vec3 ray(int side,double back,double elevation,double length) {
        double reach=length*cos(back);
        return v(-length*sin(back),reach*sin(elevation),side*reach*cos(elevation));
    }
    private record Span(Vec3 root,Vec3 elbow,Vec3 wrist,int side,boolean lower,double sweep,double lift,double spread) {
        Vec3 base(double u) { return wrist.lerp(elbow,.72*u); }
        Vec3 tip(double u) {
            double angle=lift+(lower?.045-.93*u:.81-1.49*u);
            double back=sweep+.71*u;
            double length=(lower?2.16:3.17)*(1-.22*u*u)*spread;
            return base(u).add(ray(side,back,angle,length));
        }
    }
    private static Span span(WeaponPose.Rig rig,int side,boolean lower,double spread) {
        double stroke=rig.gait()*.5-(lower?1.52:0);
        double flex=.39*rig.drive()+.54*rig.kick()-.40*rig.wind();
        double tuck=max(1-spread,max(0,flex));
        double lift=.30*sin(stroke)+.13*rig.wind()-.12*rig.drive()+side*rig.bank()*.27;
        double arc=lower?-.53:.69;
        Vec3 root=v(lower?-1.05:-.71,lower?1.32:1.49,.36*side);
        Vec3 elbow=root.add(ray(side,.53+.43*tuck,arc+lift,(lower?.9:1.23)*spread));
        Vec3 wrist=elbow.add(ray(side,-.24+.71*tuck,arc*.64+.36*sin(stroke-.63)-.23*tuck,(lower?1:1.54)*spread));
        return new Span(root,elbow,wrist,side,lower,.43+.39*tuck,
                .31*sin(stroke-1.12)+.21*rig.wind()-.27*tuck,spread);
    }
    // The additive wakes sample precisely the outermost blade on the model.
    static Vec3 tip(WeaponPose.Rig rig,int side,double spread) {
        return span(rig,side,false,spread).tip(0);
    }
    static void draw(KnightClient.Mesh m,WeaponPose.Rig rig,int move,double spread) {
        if(spread<.04) return;
        boolean eclipse=move>=700;
        Palette p=eclipse?ECLIPSE:DAWN;
        for(int s:SIDES) {
            if(eclipse) fan(m,span(rig,s,true,spread),p,rig.gait());
            fan(m,span(rig,s,false,spread),p,rig.gait());
        }
    }
    private static void fan(KnightClient.Mesh m,Span w,Palette p,double gait) {
        double scale=(w.lower?.68:1)*w.spread;
        tube(m,w.root,w.elbow,.116*scale,.082*scale,5,NIGHT);
        tube(m,w.elbow,w.wrist,.097*scale,.039*scale,5,NIGHT);
        Vec3 edge=v(.062,.071,0).scale(scale);
        m.beam(w.root.add(edge),w.elbow.add(edge),.044*scale,p.edge);
        m.beam(w.elbow.add(edge),w.wrist,.037*scale,p.edge);
        Vec3 spur=w.elbow.add(-.48*scale,.31*scale,0);
        tube(m,w.elbow,spur,.122*scale,0,4,p.edge);
        // Alternate long split primaries with short inner coverts. Use the
        // neighbouring feather to define width even while folded nearly on edge.
        int count=w.lower?5:7;
        for(int i=0;i<count;i++) {
            double u=i/(count-1.);
            Vec3 root=w.base(u),tip=w.tip(u);
            Vec3 tangent=w.tip(u+.03).subtract(w.tip(u-.03)).normalize();
            Vec3 width=tangent.scale((.182+.028*cos(i*PI))*scale);
            blade(m,p,root,tip,width,i==0);
            if(i>0) {
                Vec3 smallRoot=w.elbow.lerp(w.root,u*.81);
                Vec3 end=smallRoot.add(tip.subtract(root).scale(.59)).add(0,-.16,0);
                blade(m,p,smallRoot,end,width.scale(.62),false);
            }
            // A travelling fleck along the bright keel, always in the wing plane.
            double k=(gait*.052+i*.43)%1;
            Vec3 star=root.lerp(tip,k);
            double r=sin(k*PI)*scale;
            Vec3 a=v(.022,.121,0).scale(r),b=v(0,0,.078*r);
            m.quad(star.add(a),star.add(b),star.subtract(a),star.subtract(b),WHITE);
        }
    }
    private static void blade(KnightClient.Mesh m,Palette p,Vec3 root,Vec3 tip,Vec3 width,boolean lead) {
        Vec3 shoulder=root.lerp(tip,.33),barb=root.lerp(tip,.65);
        Vec3 edge=shoulder.subtract(width),heel=shoulder.add(width);
        Vec3 ridge=barb.add(.048,.024,0),hook=barb.add(width.scale(1.17));
        // Deep indigo bevel on the trailing edge, glass on the lit face.
        m.quad(root,heel,hook,ridge,p.shadow);
        m.quad(root,edge,tip,ridge,p.glass);
        m.quad(ridge,hook,tip,tip,p.glass);
        m.quad(heel,hook,hook.lerp(ridge,.28),heel.lerp(shoulder,.28),p.shadow);
        m.quad(root,edge,tip,edge.lerp(shoulder,.24),lead?p.edge:p.spark);
        m.beam(root,ridge,lead?.055:.028,p.edge);
        m.beam(ridge,tip,lead?.049:.021,WHITE);
        Vec3 inset=shoulder.lerp(edge,.72);
        m.quad(root.lerp(inset,.62),inset,inset.lerp(tip,.47),shoulder,WHITE);
    }
}
