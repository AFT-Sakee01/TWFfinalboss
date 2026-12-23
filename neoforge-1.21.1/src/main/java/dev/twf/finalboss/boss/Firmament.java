package dev.twf.finalboss.boss;

import static dev.twf.finalboss.boss.ForgeMesh.v;
import static java.lang.Math.*;
import com.mojang.math.Axis;
import net.minecraft.world.phys.Vec3;

/** Local camera plane, behind the helmet. Fine gold appears only on the eclipsed sun. */
final class Firmament {
    private static Vec3 radial(double a,double r) { return v(cos(a)*r,sin(a)*r,0); }

    static void draw(KnightClient.Mesh m,float t,int power,boolean air,boolean broken) {
        // The turntable uses GUI coordinates, with +Z already facing the viewer.
        facing(m,t,power,air,broken,0);
    }
    static void draw(KnightClient.Mesh m,float t,int power,boolean air,boolean broken,int move) {
        // Camera.orientation() maps +Z along the look vector in the level. Turn
        // the engraved side toward the eye and keep the disc behind the helmet.
        m.p.pushPose();
        m.p.mulPose(Axis.YP.rotationDegrees(180));
        facing(m,t,power,air,broken,move);
        m.p.popPose();
    }
    private static void facing(KnightClient.Mesh m,float t,int power,boolean air,boolean broken,int move) {
        var p=m.p;
        p.pushPose();
        p.translate(0,broken?2.22:air?3.23:3.10,-1.16);
        float scale=broken?.57f:air?1.49f:1.04f;
        p.scale(scale,scale,scale);
        boolean sun=power==Celestial.SUN,moon=power==Celestial.MOON,stars=power==Celestial.STARS;
        int light=sun?0xffffe090:moon?0xffa5faff:stars?0xffcea8ff:0xff719dff;
        Vec3 zero=Vec3.ZERO;
        boolean eclipse=WeaponPose.winged(move) && move>=700;
        for (int i=0;i<64;i++) {
            double a=i*PI/32+t*.014,b=a+PI/32;
            Vec3 inner=radial(a,.812),end=radial(b,.812);
            if (eclipse || sun || power==0)
                m.quad(zero,inner,end,zero,eclipse?0xdd1b082c:sun?0xde160e34:0x9c201743);
            if (sun || power==0 || i%16<5) m.quad(inner,radial(a,.852),radial(b,.852),end,
                    power==0?0xffcea3ff:light);
            double radius=sun?1.04:1.18;
            if (i%16<13) m.beam(radial(a,radius),radial(b,radius),.012,light);
            if (sun || power==0) {
                m.quad(radial(a,.854),radial(a,.97),radial(b,.97),radial(b,.854),sun?0x48ffa047:0x355387ff);
                if (i%2==0) {
                    double outer=(i%8==0?1.44:i%4==0?1.18:1.05)+.068*sin(a*7+t*.14);
                    Vec3 tip=radial(a,outer);
                    m.quad(radial(a-.031,.873),tip,radial(a+.031,.873),radial(a,.899),sun?0xffffefc0:0xffab82ff);
                }
            }
        }
        if (moon || power==0) {
            double start=moon?PI*.41:PI*.72;
            double r=moon?1.13:1.06;
            for (int j=0;j<40;j++) {
                double a=start+j*.087,b=a+.087;
                double wa=(moon?.30:.132)*sin(PI*j/40),wb=(moon?.30:.132)*sin(PI*(j+1)/40);
                m.quad(radial(a,r-wa),radial(a,r),radial(b,r),radial(b,r-wb),0xffacf1ff);
                m.beam(radial(a,r),radial(b,r),.03,0xfff1ffff);
            }
        }
        for(int j=0;j<7;j++) {
            double a=t*(stars?.048:.012)+j*2*PI/7;
            Vec3 point=radial(a,1.28);
            if (stars) {
                m.beam(point,radial(a+4*PI/7,1.28),.014,0xb67c75ff);
                m.beam(point,radial(a+2*PI/7,1.28),.011,0xbb8e5aff);
            }
            spark(m,point,(stars?.21:.082)*(1+.18*cos(a+2*t*.14)),stars?0xffdfb4ff:0xffcefafa);
        }
        if(eclipse) crown(m,t);
        if(!broken) TowerMasonry.halo(m,t,power==0?0xc284ff:light,eclipse);
        p.popPose();
    }
    // Twelve broken sectors counter-rotate against the original aspect.
    // Their four longer points remain readable from the opposite tower.
    private static void crown(KnightClient.Mesh m,double t) {
        for(int i=0;i<12;i++) {
            double angle=i*PI/6-t*.013;
            for(int j=-2;j<2;j++) {
                double a=angle+j*.097,b=a+.097;
                m.quad(radial(a,1.393),radial(a,1.44),radial(b,1.44),radial(b,1.393),0xffff87bb);
                m.beam(radial(a,1.478),radial(b,1.478),.011,0xffc694ff);
            }
            boolean major=i%3==0;
            Vec3 base=radial(angle,1.29),tip=radial(angle,(major?1.9:1.63)+.039*sin(.23*t+i));
            Vec3 left=radial(angle-.05,1.44),right=radial(angle+.05,1.44);
            m.quad(base,left,tip,right,0xffff76ba);
            m.quad(base,left.lerp(right,.39),tip,right.lerp(left,.39),0xfffff7ff);
            if(major) spark(m,tip,.123,0xfffcdbff);
        }
    }
    static void spark(KnightClient.Mesh m,Vec3 point,double size,int color) {
        for(int j=0;j<4;j++) {
            double a=PI*.5*j;
            Vec3 tip=point.add(radial(a,size));
            m.quad(point,point.add(radial(a-.785,.24*size)),tip,point.add(radial(a+.785,.24*size)),color);
        }
    }
}
