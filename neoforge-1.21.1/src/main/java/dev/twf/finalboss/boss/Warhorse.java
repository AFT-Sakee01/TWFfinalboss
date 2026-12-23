package dev.twf.finalboss.boss;

import com.mojang.math.Axis;
import net.minecraft.world.phys.Vec3;

import static dev.twf.finalboss.boss.ForgeMesh.*;
import static dev.twf.finalboss.boss.WeaponPose.lerp;

/** The horse's luminous core is exposed in the gaps between the floating plates. */
final class Warhorse {
    private static final int COAT=0xd326266b, SHADE=0xf52b225b, NIGHT=0xff17142e,
            STEEL=0xff312951, VIOLET=0xff8353ff, AZURE=0xff318bff, ICE=0xff64faff,
            STAR=0xffe7ffff;
    private static final int[] SIDES = {-1,1};
    // Soul fire flows from a white-hot base through lapis into a translucent violet tip.
    private static final int[] HEART={STAR,0xffa7ffff,0xff50ebff,0xe3758aff,0xafa569ff};
    private static final int[] FLAME={0xf347f7ff,0xe422caff,0xdb336aff,0xb75c39ff,0x7c9a53ff};

    private Warhorse() {}

    static void draw(KnightClient.Mesh m, float time, boolean air, boolean broken) {
        draw(m,time,air,broken,WeaponPose.rig(air,broken,time,0,0));
    }
    static void draw(KnightClient.Mesh m, float time, boolean air, boolean broken, WeaponPose.Rig rig) {
        draw(m,time,air,broken,rig,rig.leftHand(),0);
    }
    static void draw(KnightClient.Mesh m,float time,boolean air,boolean broken,WeaponPose.Rig rig,
                     Vec3 reins,double split) {
        double stride = rig.gait(), sway = Math.sin(stride);
        double flight=rig.flight(), fold=rig.fold();
        double pitch=lerp(lerp(.027*sway+.077*rig.wind()-.096*rig.drive(),
                -.092+.078*sway+.156*rig.wind()-.115*rig.drive(),flight)+.097*rig.rear(),-.40,fold);
        // Spine, heart, withers and croup. Split the outer shell at the floating ribs.
        hull(m,0xd379eeff,section(-1.28,1.30,0,.048,.109),section(-.72,1.26,0,.152,.23),
                section(-.08,1.22,0,.132,.19),section(.64,1.25,0,.31,.276),section(.99,1.37,0,.08,.13));
        hull(m,COAT,section(-1.36,1.25,0,.145,.21), section(-1.24,1.28,0,.29,.345),
                section(-.98,1.27,0,.375,.425), section(-.61,1.24,0,.32,.373));
        hull(m,0xb32e3582,section(-.56,1.242,0,.31,.363), section(-.08,1.204,0,.363,.413),
                section(.256,1.211,0,.40,.425));
        hull(m,COAT,section(.3,1.212,0,.40,.425),section(.58,1.247,0,.437,.431),
                section(.79,1.26,0,.39,.34),section(1,1.347,0,.20,.19));
        for (int s : SIDES) {
            leg(m,s,true,rig,time);
            leg(m,s,false,rig,time);
            if(split>0) {
                m.p.pushPose();
                m.p.translate(.11*split,.25*split,.87*split*s);
                m.p.mulPose(Axis.YP.rotation((float)(.58*split*s)));
            }
            barding(m,s,time,flight);
            if(split>0) m.p.popPose();
        }
        // Saddle pad, pommel and raised cantle.
        hull(m, NIGHT,section(-.63,1.64,0,.103,.349),section(-.43,1.576,0,.086,.434),
                section(.13,1.572,0,.078,.437),section(.28,1.637,0,.084,.362));
        hull(m, VIOLET,section(-.65,1.65,0,.109,.361),section(-.594,1.633,0,.114,.39));
        tail(m,time,rig);
        m.p.pushPose();
        m.p.translate(.51,1.47,0);
        m.p.mulPose(Axis.ZP.rotation((float)pitch));
        m.p.translate(-.51,-1.47,0);
        neck(m,time,flight);
        double nod=lerp(lerp(-.718+.035*Math.sin(stride-.75),
                -.57+.094*Math.sin(stride-.63)+.098*rig.drive(),flight)-.213*rig.rear(),-.906,fold);
        m.p.pushPose();
        m.p.translate(1.302,1.975,0);
        m.p.mulPose(Axis.ZP.rotation((float)nod));
        head(m,time);
        m.p.popPose();
        m.p.popPose();
        if(split>.01) return;
        for (int s : SIDES) {
            Vec3 bit = rotate(rotate(v(.63,-.083,s*.152),nod).add(.792,.505,0),pitch).add(.51,1.47,0);
            Vec3 hand = rig.rider(reins);
            Vec3 cheek = bit.add(-.345,.012,s*.154);
            Vec3 mid = cheek.lerp(hand,.48).add(0,-.177+.045*sway+.115*rig.rear(),.161*s);
            m.beam(bit,cheek,.034,ICE);
            m.beam(cheek,mid,.035,AZURE);
            m.beam(mid,hand,.033,VIOLET);
        }
    }

    private static Vec3 rotate(Vec3 p,double angle) {
        double c = Math.cos(angle), s = Math.sin(angle);
        return v(c*p.x-s*p.y,s*p.x+c*p.y,p.z);
    }

    private static double[] section(double x,double y,double z,double a,double b) {
        return new double[]{x,y,z,a,b};
    }

    // A folded, tapered ribbon with two luminous edges, an inner filament and a faint corona.
    // Its wave travels towards the tip, even when the root moves with the hoof.
    private static void flame(KnightClient.Mesh m,Vec3 root,double length,double lift,double drift,
                              double radius,double phase) {
        Vec3 last=root, up=v(0,radius,0), side=v(0,0,.65*radius);
        for(int i=0;i<5;i++) {
            double u=(i+1)*.2, angle=phase-u*6.4;
            double bend=Math.sin(angle)*u*radius*1.22;
            Vec3 center=root.add(-u*length,lift*u+bend+radius*Math.sin(u*Math.PI*1.8),
                    drift*u+Math.cos(.83*angle)*u*radius);
            double width=radius*(1-u*u)*(1+.18*Math.sin(angle));
            Vec3 top=v(0,width,.22*width*Math.cos(angle)), face=v(0,0,.65*width);
            m.quad(last.add(up),center.add(top),center.subtract(top),last.subtract(up),FLAME[i]);
            m.quad(last.add(side),center.add(face),center.subtract(face),last.subtract(side),FLAME[i]);
            for(int s:SIDES) {
                Vec3 a=last.add(side.scale(.63*s)), b=center.add(face.scale(.63*s));
                m.quad(a.add(up.scale(.34)),b.add(top.scale(.34)),b.subtract(top.scale(.34)),
                        a.subtract(up.scale(.34)),HEART[i]);
                m.quad(last.add(up.scale(s)),center.add(top.scale(s)),center.add(top.scale(1.72*s)),
                        last.add(up.scale(1.72*s)),i<2?0x4335ceff:0x358d48ff);
            }
            last=center; up=top; side=face;
        }
    }

    private static void star(KnightClient.Mesh m,Vec3 a,double r) {
        Vec3 up=v(0,r,0),wide=v(.24*r,0,0);
        m.quad(a.add(up),a.add(wide),a.subtract(up),a.subtract(wide),STAR);
        m.quad(a.add(up.scale(.16)),a.add(wide.scale(2.8)),a.subtract(up.scale(.16)),a.subtract(wide.scale(2.8)),ICE);
        m.quad(a.add(up),a.add(0,0,r*.24),a.subtract(up),a.add(0,0,-r*.24),ICE);
    }

    private static void neck(KnightClient.Mesh m,double t,double flight) {
        hull(m,0xe061faff,section(.52,1.43,0,.115,.18),section(.93,1.754,0,.223,.147),
                section(1.30,1.97,0,.12,.102));
        hull(m,COAT,section(.29,1.52,0,.11,.271),section(.54,1.49,0,.311,.352),
                section(.77,1.564,0,.415,.337),section(.91,1.73,0,.374,.287),
                section(1.095,1.875,0,.29,.242),section(1.31,1.92,0,.20,.17));
        for(int s:SIDES) {
            for(int j=0;j<4;j++) {
                double x=.60+.166*j,y=1.56+.144*j-.017*j*j;
                double z=s*(.393-.046*j+.021*Math.sin(t*.18-j));
                Vec3 tip=v(x-.167,y+.261,z*.83),a=v(x-.054,y-.062,z),
                        b=v(x+.133,y-.14,z),c=v(x+.036,y+.186,z);
                facet(m,tip,a,b,c,j%2==0?STEEL:NIGHT);
                m.quad(tip,a,a.lerp(b,.2),tip.lerp(c,.29),j==1?ICE:VIOLET);
                m.beam(a,b,.02,AZURE);
            }
            for(int j=0;j<3;j++) {
                double x=1.17-.177*j,y=2.106-.066*j-.026*j*j;
                flame(m,v(x,y,s*(.132+j*.045)),lerp(.56,.73,flight)-j*.059,.262-j*.052,
                        s*(.094+j*.055),.079+j*.007,t*.31-j*.91+s*.31);
            }
        }
        flame(m,v(1.286,2.099,0),lerp(.632,.94,flight),.383,.042,.124,t*.28);
    }

    private static void head(KnightClient.Mesh m,double time) {
        // Local X follows the nasal bone. Keep a break between jaw and muzzle.
        hull(m,SHADE,section(-.201,-.032,0,.102,.135),section(-.09,-.044,0,.213,.205),
                section(.078,-.059,0,.235,.221),section(.21,-.049,0,.216,.195),
                section(.464,-.024,0,.153,.140),section(.66,-.008,0,.128,.148));
        hull(m,0xff201938,section(.548,-.001,0,.124,.142),section(.698,-.012,0,.148,.166),
                section(.854,-.014,0,.114,.129),section(.904,-.023,0,.074,.088));
        hull(m,STEEL,section(-.166,.054,0,.121,.172),section(.011,.093,0,.137,.239),
                section(.172,.089,0,.117,.221),section(.305,.076,0,.088,.157));
        // A split violet mask exposes the glowing nasal ridge and swept eye sockets.
        hull(m,NIGHT,section(-.141,.167,0,.066,.142),section(.043,.199,0,.058,.227),
                section(.241,.175,0,.045,.136),section(.502,.122,0,.027,.068),
                section(.65,.106,0,.022,.026));
        hull(m,ICE,section(-.085,.237,0,.027,.023),section(.072,.258,0,.028,.044),
                section(.528,.151,0,.012,.012));
        hull(m,0xe34579ff,section(.531,-.011,0,.153,.166),section(.642,-.013,0,.144,.173));
        for(int s:SIDES){
            loft(m,NIGHT,section(-.035,.122,s*.137,.075,.063),
                    section(-.12,.212,s*.167,.068,.059),section(-.306,.354,s*.212,.006,.009));
            m.quad(v(-.077,.157,s*.195),v(-.048,.181,s*.18),v(-.288,.337,s*.225),v(-.125,.213,s*.227),ICE);
            Vec3 brow=v(.067,.122,s*.243),temple=v(-.058,-.132,s*.228);
            Vec3 front=v(.44,.058,s*.163),jaw=v(.188,-.183,s*.185);
            facet(m,brow,temple,jaw,front,NIGHT);
            facet(m,brow,v(-.048,.257,s*.226),v(.287,.146,s*.178),front,STEEL);
            m.beam(temple,jaw,.026,VIOLET);
            m.beam(jaw,v(.582,-.091,s*.151),.018,ICE);
            flame(m,v(.094,.027,s*.244),.432,-.093,s*.088,.038,time*.328+s);
            Vec3 a=v(.012,.113,s*.263),b=v(.134,-.069,s*.252);
            Vec3 c=v(.387,-.012,s*.192),d=v(.181,.103,s*.244);
            m.quad(a,b,c,d,0x9a288aff);
            m.quad(v(.032,.092,s*.267),v(.17,-.033,s*.263),v(.345,-.007,s*.212),
                    v(.188,.073,s*.25),ICE);
            m.quad(v(.092,.062,s*.274),v(.172,-.019,s*.273),v(.321,.001,s*.222),
                    v(.187,.055,s*.256),STAR);
            m.beam(v(-.071,.169,s*.256),v(.354,.043,s*.193),.026,VIOLET);
            star(m,v(.621,-.081,s*.19),.075);
            m.quad(v(.726,.044,s*.174),v(.764,.003,s*.171),v(.858,.03,s*.139),v(.81,.071,s*.158),AZURE);
            m.beam(v(.677,-.084,s*.157),v(.866,-.061,s*.123),.013,ICE);
        }
    }

    private static void barding(KnightClient.Mesh m,int s,float time,double flight) {
        // Dark broken plates above the light of the chest.
        double wave=Math.sin(time*.19+s*.31);
        Vec3 n=v(.29,1.657,.375*s),edge=v(.533,1.523,(.51+wave*.027)*s),
                cheek=v(.88,1.456,.39*s),point=v(1.112,1.348,.014*s);
        Vec3 low=v(.36,1.309,.488*s),tip=v(.776,1.107,.429*s),bottom=v(.979,1.003,.01*s);
        facet(m,n,low,tip,edge,NIGHT);
        facet(m,edge,tip,v(.948,1.274,.365*s),cheek,STEEL);
        facet(m,cheek,tip,bottom,point,NIGHT);
        m.beam(n,edge,.036,VIOLET);
        m.beam(edge,cheek,.038,AZURE);
        m.beam(cheek,point,.042,ICE);
        m.beam(low,tip,.021,AZURE);
        m.beam(tip,bottom,.023,VIOLET);
        m.quad(v(1.099,1.424,0),v(1.09,1.256,.148*s),v(1.016,1.04,0),v(1.162,1.265,0),AZURE);
        m.quad(v(1.16,1.395,0),v(1.143,1.264,.077*s),v(1.119,1.116,0),v(1.178,1.262,0),STAR);
        flame(m,v(.738,1.227,.491*s),.323,.148,.029*s,.025,time*.26+s*.61);
        for(int i=0;i<3;i++) {
            double x=-.278-i*.294,y=1.29+.042*Math.sin(time*.171-i);
            double z=(.514+.024*Math.cos(time*.171-i))*s;
            Vec3 a=v(x+.11,y+.284,.431*s),b=v(x+.176,y-.081,z);
            Vec3 c=v(x-.266,y-.328+i*.135,z),d=v(x-.138,y+.184,z*.93);
            facet(m,a,b,c,d,i==1?STEEL:NIGHT);
            m.quad(a,b,b.lerp(c,.069),a.lerp(d,.11),VIOLET);
            m.beam(b,c,.026,i==1?ICE:AZURE);
            if(i==0) star(m,v(x-.018,y-.015,z*1.054),.121);
            else flame(m,c,lerp(.25,.386,flight),.085+i*.052,.04*s,.031,time*.263-i);
        }
        flame(m,v(.157,.903,.35*s),lerp(.403,.529,flight),.006,.046*s,.029,time*.26+s);
    }

    private static void tail(KnightClient.Mesh m,float t,WeaponPose.Rig rig) {
        double flight=rig.flight();
        for(int i=-2;i<=2;i++) {
            double phase=t*.225+i*.91;
            double length=lerp(1.226,2.376,flight)-Math.abs(i)*.192+.112*Math.sin(phase);
            double lift=lerp(lerp(-.466,-.293,rig.fold()),.102+.247*Math.sin(rig.gait()-.84),flight)
                    +.155*i+.295*rig.rear();
            double drift=.13*i+.142*Math.sin(phase)-1.36*rig.bank();
            flame(m,v(-1.214,1.413+i*.049,i*.061),length,lift,drift,
                    .161-.025*Math.abs(i),phase);
            double u=(t*.042+.273*(i+2))%1;
            star(m,v(-1.54-u*length,1.47+lift*u+.162*Math.cos(phase),.12*i+u*drift),.067*Math.sin(u*Math.PI));
        }
    }

    private record Leg(Vec3 root,Vec3 knee,Vec3 ankle,double angle) {
        Vec3 heel() { return ankle.add(rotate(v(.054,-.165,0),angle)); }
    }
    static Vec3 hindHeel(WeaponPose.Rig rig,int sign) {
        return joints(sign,false,rig).heel();
    }
    private static Leg joints(int s,boolean front,WeaponPose.Rig rig) {
        double z=s*(front?.288:.286);
        double phase=rig.gait()+s*.49+(front?.25:0);
        double extension=.5+.5*Math.cos(phase);
        double w=rig.flight(), fold=rig.fold(), rear=rig.rear();
        double step=Math.max(0,rig.step()*s*(front?1:-1));
        double gx=front?.434+s*.021:-.612, gy=front?1.017:.938;
        double ax=front?.389+.31*extension:-.553-.438*extension;
        double ay=front?.953+.154*extension:.927+.179*extension;
        double x=lerp(gx,ax,w), y=lerp(gy,ay,w);

        // Straighten the grounded leg as the saddle rises. Once the feet are down the
        // pasterns counter the chassis rotation instead of sliding through the stone.
        double brace=-rig.seat()-.24*fold;
        double ankleX=front?lerp(.613+s*.109,.556,fold):-1.016+s*.116;
        double ankleY=.255-rig.seat()+.172*step;
        ankleX+=step*(front?.15:-.1);
        double pitch=rig.pitch(), bank=rig.bank();
        double height=(ankleY-WeaponPose.PIVOT+z*Math.sin(bank))/Math.cos(bank);
        double plantedX=ankleX*Math.cos(pitch)+height*Math.sin(pitch);
        double plantedY=WeaponPose.PIVOT+height*Math.cos(pitch)-ankleX*Math.sin(pitch);
        double groundAngle=(front?-1.42*fold:0)-pitch-.27*step;
        double kneeX=front?lerp(.672+s*.035+.59*brace,.893,fold):-1.097+s*.041-.71*brace;
        double kneeY=front?lerp(.588+.35*brace,.578,fold):lerp(.56+.38*brace,.859,fold);
        kneeX+=step*(front?.136:-.135)+.44*(plantedX-ankleX);
        kneeY+=step*.128+.52*(plantedY-ankleY);

        // Forefeet fold at the knee before the hind pair finishes driving off the ground.
        double arm=front?.757+.785*Math.cos(phase):-.562-.826*Math.cos(phase);
        double cannon=front?-.083+1.223*Math.cos(phase+.79):-.218-1.075*Math.cos(phase-.54);
        double toe=front?-.176+.964*Math.cos(phase+.86)-.42*Math.sin(phase):-.539-.812*Math.cos(phase-.47);
        double lift=rear*(front?1:.27);
        arm=lerp(arm,front?1.31+s*.14:-1.09,lift);
        cannon=lerp(cannon,front?-1.23+s*.21:-1.34,lift);
        toe=lerp(toe,front?-1.34:-.946,lift);
        double moving=w+(1-w)*lift;
        double length=front?.367:.319;
        kneeX=lerp(kneeX,x+.526*Math.sin(arm),moving);
        kneeY=lerp(kneeY,y-.526*Math.cos(arm),moving);
        ankleX=lerp(plantedX,kneeX+length*Math.sin(cannon),moving);
        ankleY=lerp(plantedY,kneeY-length*Math.cos(cannon),moving);
        double angle=lerp(groundAngle,toe,moving);
        return new Leg(v(x,y,z),v(kneeX,kneeY,z),v(ankleX,ankleY,z),angle);
    }
    private static void leg(KnightClient.Mesh m,int s,boolean front,WeaponPose.Rig rig,double time) {
        Leg leg=joints(s,front,rig);
        double flight=rig.flight();
        Vec3 shoulder=leg.root(),knee=leg.knee(),ankle=leg.ankle();
        double x=shoulder.x,y=shoulder.y,z=shoulder.z,kneeX=knee.x,kneeY=knee.y;
        double angle=leg.angle(),phase=rig.gait()+s*.49;
        if(front) {
            loft(m,COAT,section(.55,1.538,s*.225,.181,.127),
                    section(.633,1.301,z,.286,.179),section(.569,1.111,z,.232,.163),
                    section(x,y-.035,z,.132,.107));
        } else {
            loft(m,COAT,section(-.89,1.55,z*.75,.191,.136),
                    section(-.94,1.269,z,.349,.174),section(-.891,1.076,z,.321,.159),
                    section(x,y-.04,z,.149,.112));
        }
        tube(m,shoulder,knee,.107,.075,6,ICE);
        tube(m,shoulder.lerp(knee,.142),shoulder.lerp(knee,.76),.153,.119,6,NIGHT);
        tube(m,knee,ankle,.058,.053,6,ICE);
        tube(m,knee.lerp(ankle,.22),knee.lerp(ankle,.74),.083,.089,6,SHADE);
        loft(m,STEEL,section(kneeX,kneeY+.112,z,.08,.096),section(kneeX,kneeY,z,.119,.113),
                section(kneeX,kneeY-.086,z,.087,.076));
        Vec3 plate=knee.add(0,0,s*(.126+.017*Math.sin(time*.19+phase)));
        facet(m,plate.add(-.156,.134,0),plate.add(-.059,-.014,0),plate.add(.04,-.098,0),
                plate.add(.071,.044,0),STEEL);
        m.beam(plate.add(-.156,.134,0),plate.add(.071,.044,0),.018,AZURE);

        m.p.pushPose();
        m.p.translate(ankle.x,ankle.y,z);
        m.p.mulPose(Axis.ZP.rotation((float)angle));
        loft(m,0xbf34bfff,section(0,.061,0,.087,.079),section(.007,-.036,0,.101,.096),
                section(.064,-.163,0,.076,.071));
        loft(m,NIGHT,section(.058,-.132,0,.081,.082),section(.096,-.147,0,.111,.095),
                section(.11,-.238,0,.137,.116));
        loft(m,ICE,section(.111,-.204,0,.14,.117),section(.121,-.254,0,.133,.117));
        m.p.popPose();

        // Follow the world-up draft rather than the hoof's pitch as the pastern folds.
        Vec3 heel=leg.heel();
        double w=time*.33+(front?0:2.24)+s;
        double flare=flight*Math.pow(Math.max(0,Math.cos(phase+(front?-1.64:1.7))),3);
        flame(m,heel.add(0,0,s*.096),lerp(.274,.612,flight)+.582*flare,lerp(.252,.117,flight),.054*s,.077+.04*flare,w);
        flame(m,heel.add(.101,0,-s*.063),lerp(.181,.379,flight)+.305*flare,.234,-.1*s,.051,w+1.7);
        double u=(time*.063+(front?.37:.79)+s*.113)%1;
        star(m,heel.add(-u*lerp(.379,.705,flight),.291*u,s*.129),.063*Math.sin(u*Math.PI));
    }
}
