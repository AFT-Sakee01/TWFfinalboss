package dev.twf.finalboss.boss;

import com.mojang.math.Axis;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import static dev.twf.finalboss.boss.ForgeMesh.*;
import static java.lang.Math.*;

/** Hollow bronze, relief panels and an echo which keeps playing after the boss despawns. */
final class CastleArt {
    private static final int DARK=0xff23182c, BRONZE=0xffa3522b, RIM=0xffffb653, IVORY=0xffffefb1;
    private static final Vec3 UP=v(0,1,0);
    private static Fx.Shape ending;
    private static long start;
    private CastleArt() {}
    static void receive(Fx.Frame frame,long tick) {
        if(frame.scene()!=null) clear();
        for(var s:frame.shapes()) if(s.kind()==Fx.Kind.CLAPPER) { ending=s; start=tick; }
    }
    static void clear() { ending=null; }
    static boolean active(long tick) { return ending!=null && tick-start<64; }

    static void hammer(KnightClient.Mesh m,Vec3 c,Vec3 axis,double scale) {
        double[] h={-.32,-.26,-.14,.10,.17,.23,.34};
        double[] r={.08,.18,.23,.21,.13,.14,.069};
        for(int i=0;i<h.length-1;i++)
            tube(m,c.add(axis.scale(h[i]*scale)),c.add(axis.scale(h[i+1]*scale)),r[i]*scale,r[i+1]*scale,8,
                    i==2?BRONZE:i==5?DARK:RIM);
    }
    static void planted(KnightClient.Mesh m,Vec3 hand,int toll) {
        // The lower piece comes free notch by notch, then only the broken haft remains.
        Vec3 shaft=v(-.625,1,-.65);
        Vec3 foot=hand.add(shaft.scale(-2.18+max(0,toll-1)*.052));
        tube(m,toll==12?hand.add(shaft.scale(-.46)):foot,hand.add(shaft.scale(1.56)),.07,.06,8,DARK);
        for(int i=0;i<5;i++) {
            Vec3 p=hand.add(shaft.scale(.2+i*.31));
            tube(m,p,p.add(shaft.scale(.064)),.099,.099,8,RIM);
        }
        tube(m,hand.add(shaft.scale(1.48)),hand.add(shaft.scale(1.81)),.07,.195,6,0xffa982ff);
        tube(m,hand.add(shaft.scale(1.81)),hand.add(shaft.scale(2.82)),.195,0,6,0xffccddff);
        if(toll<12) hammer(m,foot,shaft.normalize(),1.13);
    }

    private static Vec3 rim(int i,double y,double r) {
        return v(r*cos(i*PI/8),y,r*sin(i*PI/8));
    }
    static void bell(KnightClient.Mesh m,Vec3 c,double degrees) {
        if(c.lengthSqr()>140*140) return;
        var p=m.p;
        p.pushPose();
        p.translate(c.x,c.y+1.38,c.z);
        p.mulPose(Axis.ZP.rotationDegrees((float)degrees));
        p.translate(0,-1.38,0);
        double[] h={-1.34,-1.23,-1.10,-.8,.34,.62,.8,.96,1.05};
        double[] r={1.46,1.52,1.37,1.2,1.02,1,.89,.61,.22};
        for(int i=0;i<16;i++) {
            for(int j=0;j<h.length-1;j++) {
                int tint=j<2 || j==4 || j==7?RIM:j==5?DARK:BRONZE;
                facet(m,rim(i,h[j],r[j]),rim(i+1,h[j],r[j]),rim(i+1,h[j+1],r[j+1]),rim(i,h[j+1],r[j+1]),tint);
                facet(m,rim(i,h[j],r[j]-.14),rim(i,h[j+1],r[j+1]-.14),rim(i+1,h[j+1],r[j+1]-.14),rim(i+1,h[j],r[j]-.14),DARK);
            }
            facet(m,rim(i,-1.34,1.32),rim(i+1,-1.34,1.32),rim(i+1,-1.34,1.46),rim(i,-1.34,1.46),RIM);
            if(i%2==0) for(int sign:new int[]{-1,1}) {
                var corner=rim(i+sign,-.25,1.19);
                m.beam(rim(i,.27,1.08),corner,.07,0xff6edfff);
                m.beam(corner,rim(i,-.73,1.245),.064,IVORY);
            }
        }
        m.box(0,1.22,0,.45,.46,.43,DARK);
        m.box(0,1.38,0,.63,.14,.46,RIM);
        p.popPose();
    }

    /** Tool silhouettes inset in a double-rimmed hexagonal die. */
    static void mould(KnightClient.Mesh m,Radiance g,Vec3 a,int id,double size,float time) {
        if(a.lengthSqr()>52*52) return;
        var p=m.p;
        p.pushPose();
        p.translate(a.x,a.y+.035*sin(.12*time+id),a.z);
        p.mulPose(Axis.YP.rotation((float)atan2(-a.x,-a.z)));
        p.scale((float)size,(float)size,(float)size);
        tube(m,v(0,0,-.1),v(0,0,.01),.51,.49,6,BRONZE);
        tube(m,v(0,0,.01),v(0,0,.05),.47,.43,6,RIM);
        tube(m,v(0,0,.05),v(0,0,.07),.41,.4,6,DARK);
        int color=size>1?0xff8effff:IVORY;
        p.translate(0,0,.085);
        switch(id) {
            case 0,1 -> {
                p.mulPose(Axis.ZP.rotationDegrees(-29));
                m.box(0,-.16,0,.038,.36,.04,RIM);
                m.box(0,-.06,0,id==0?.13:.33,.05,.05,color);
                double w=id==0?.053:.105;
                tube(m,v(0,-.035,0),v(0,.20,0),w*.75,w,4,color);
                tube(m,v(0,.2,0),v(0,.35,0),w,0,4,color);
            }
            case 2 -> {
                tube(m,v(0,0,0),v(0,0,.075),.33,.27,8,color);
                tube(m,v(0,0,.075),v(0,0,.11),.24,.19,8,0xff585dab);
                m.box(0,0,.12,.28,.045,.03,color);
                m.box(0,0,.12,.045,.28,.03,color);
            }
            case 3 -> {
                m.box(0,-.05,0,.055,.56,.05,RIM);
                for(int s:new int[]{-1,1}) {
                    var tip=v(.32*s,-.055,0);
                    m.beam(v(0,.165,0),tip,.069,color);
                    m.beam(tip,v(0,-.23,0),.024,color);
                }
                tube(m,v(0,.2,0),v(0,.34,0),.081,0,4,color);
            }
            case 4 -> {
                m.box(0,-.10,0,.042,.5,.05,RIM);
                for(int i=0;i<2;i++)
                    tube(m,v(i*.15-.076,.15,0),v(i*.15-.076,.15,.04),.13,.12,8,i==0?RIM:0xff9cbeff);
            }
            case 5 -> {
                tube(m,v(0,-.15,0),v(0,.16,0),.255,.128,8,color);
                m.box(0,-.16,0,.56,.05,.046,RIM);
                m.box(0,.2,0,.089,.136,.05,RIM);
                m.box(0,-.245,0,.09,.11,.066,RIM);
            }
        }
        p.popPose();
        g.disc(a,.74,size>1?0x67eaff:0xff9943,.27);
    }

    static void armour(KnightClient.Mesh m,float time,int facing) {
        var p=m.p;
        p.pushPose();
        p.mulPose(Axis.YP.rotationDegrees(-Direction.from2DDataValue(facing).toYRot()));
        double blink=.64+.28*cos(time*.24);
        m.box(0,.88,-.32,.9,1.54,.065,0x80447ad3);
        for(int s:new int[]{-1,1}) {
            m.box(.46*s,.88,-.2,.047,1.62,.07,0xff96eaff);
            m.box(.34*s,1.36,-.048,.35,.22,.27,0xff6458aa);
            for(int j=0;j<4;j++) {
                double y=.44+j*.22;
                m.box(s*(.144+j*.015),y,0,.225+j*.024,.213,.21,0xff312450+j*0x090d14);
                m.beam(v(s*.038,y-.121,.119),v(s*(.25+j*.032),y+.005,.12),.043,0xffb1caff);
            }
        }
        m.box(0,1.48,-.108,.3,.3,.3,0xff4f4495);
        for(int i=0;i<6;i++) m.beam(v((i%2-.5)*.065,.38+i*.16,.128),
                v((.5-i%2)*.065,.54+i*.16,.128),.035+.04*blink,0xffffd66d);
        m.box(0,.913,.16,.147,.15,.087,0xfffff5cc);
        p.popPose();
    }

    static void cord(Radiance g,Vec3 a,Vec3 b,int rgb,double age,double opacity) {
        double u=age<400?(age%80)/80:1-(age%20)/20;
        double lift=rgb==0x5889db?0:min(13,a.distanceTo(b)*.23);
        Vec3 last=a;
        for(int i=1;i<=24;i++) {
            double t=i/24.;
            Vec3 next=a.lerp(b,t).add(0,lift*sin(PI*t),0);
            double bright=pow(max(0,1-abs(t-u)*8),2);
            g.beam(last,next,.095+.085*bright,rgb,opacity*(.16+.56*bright));
            if(bright>.48) g.star(next,.13+.12*bright,rgb,opacity*.58);
            last=next;
        }
    }
    static void end(KnightClient.Mesh m,Radiance g,Vec3 eye,long tick,float partial) {
        double t=tick-start+partial;
        Vec3 center=ending.a().subtract(eye), here=ending.b().subtract(eye);
        double u=min(1,t/23);
        if(center.lengthSqr()<170*170 && u<1) {
            for(int i=0;i<3;i++) {
                Vec3 dir=v(i==2?1:-1,0,i==0?-1:1);
                Vec3 castle=center.add(dir.scale(24)).add(0,13,0);
                Vec3 horse=center.lerp(castle,u).add(0,7*sin(PI*u),0);
                m.p.pushPose();
                m.p.translate(horse.x,horse.y,horse.z);
                m.p.mulPose(Axis.YP.rotation((float)atan2(-dir.z,dir.x)));
                m.ghost=(float)(1-u);
                Warhorse.draw(m,(float)t,true,false);
                m.ghost=0;
                m.p.popPose();
                g.beam(castle.lerp(center,u),center.add(0,1,0),.28,0xac82ff,.9*(1-u));
            }
        }
        // A short fall under gravity and one small rebound. No item or loot entity.
        Vec3 target=here.distanceToSqr(center)>5?here:center;
        double y=t<11?1.76-.012*t*t:t<19?.308+.014*(t-11)*(19-t):.308;
        var pos=target.add(0,y,0);
        double fade=min(1,(64-t)/12);
        hammer(m,pos,UP,1.04*fade);
        g.pool(target.add(0,.07,0),.86,0xff9640,.56*fade);
        if(here.distanceToSqr(center)>5 && center.lengthSqr()<56*56)
            hammer(m,center.add(0,y,0),UP,1.1*fade);
    }
}
