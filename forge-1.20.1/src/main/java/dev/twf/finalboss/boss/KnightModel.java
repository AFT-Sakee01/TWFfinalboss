package dev.twf.finalboss.boss;

import static dev.twf.finalboss.boss.ForgeMesh.*;
import static java.lang.Math.*;
import com.mojang.math.Axis;
import net.minecraft.world.phys.Vec3;

/** Local +X faces the charge, +Y is up. Every moving plate shares a joint with the limb beneath. */
final class KnightModel {
    private static final int INK=0xff0b0920, MAIL=0xff201940, STEEL=0xff38306a, EDGE=0xff7869b5,
            OBSIDIAN=0xff342461, RIM=0xff9583ff, FROST=0xff86f4ff, IVORY=0xffeaffff;
    private final int light,glow;
    private int move;
    private int toll;
    private double spread;
    private RitualPose ritual;
    private double split;
    private double falling=-1;
    private WeaponPose.Rig rig;
    private final KnightClient.Mesh m;
    private final float time;
    private final boolean air,broken;
    private KnightModel(KnightClient.Mesh m,float time,boolean air,boolean broken,int power) {
        light=switch(power) { case Celestial.SUN -> 0xffffedbd; case Celestial.STARS -> 0xffdaa1ff; default -> FROST; };
        glow=switch(power) { case Celestial.SUN -> 0xffbb9aff; case Celestial.MOON -> 0xff439cff; default -> 0xff8258ff; };
        this.m=m; this.time=time; this.air=air; this.broken=broken;
    }
    static void draw(KnightClient.Mesh m,float time,boolean air,boolean broken,int power) {
        new KnightModel(m,time,air,broken,power).render(WeaponPose.rig(air,broken,time,0,0));
    }
    static void draw(KnightClient.Mesh m,float time,ApocalypseKnight k) {
        int stage=k.ritual();
        if(stage!=0) {
            rite(m,stage,k.ritualAge(time),k.toll());
            return;
        }
        var pose=new KnightModel(m,time,k.flying(),k.broken(),k.aspect());
        pose.move=k.motion();
        pose.falling=k.fallAge(time);
        pose.toll=k.toll();
        if(WeaponPose.winged(pose.move)) pose.spread=SpectralWings.spread(pose.move,k.motionTime(time),k.broken());
        pose.render(pose.toll>0?WeaponPose.rig(false,false,time,0,0):WeaponPose.rig(k,time));
    }
    static void fallen(KnightClient.Mesh m,float age) {
        rite(m,6,age,12);
    }
    private static void rite(KnightClient.Mesh m,int stage,float age,int toll) {
        if(stage==1 && age<=0 || stage==6 && age>=44) return;
        int power=switch(stage) {
            case 2 -> Celestial.MOON;
            case 3,4 -> Celestial.SUN;
            default -> Celestial.STARS;
        };
        var motion=RitualPose.at(stage,age);
        var pose=new KnightModel(m,age,motion.rig().flight()>.5,false,power);
        pose.ritual=motion;
        pose.spread=motion.wings();
        pose.move=stage==4?605:stage==5?705:stage==6?700:0;
        pose.toll=stage==6?max(10,toll):0;
        pose.split=motion.split();
        float ghost=m.ghost;
        if(stage==1 && age<11) m.ghost=age/11;
        if(stage==6 && age>39) m.ghost=(44-age)/5;
        pose.render(motion.rig());
        m.ghost=ghost;
    }
    private void render(WeaponPose.Rig pose) {
        var p=m.p;
        p.pushPose();
        rig=pose;
        p.translate(0,WeaponPose.PIVOT+rig.seat(),0);
        p.mulPose(Axis.XP.rotation(rig.bank()));
        p.mulPose(Axis.ZP.rotation(rig.pitch()));
        p.translate(0,-WeaponPose.PIVOT,0);
        if(spread>0) SpectralWings.draw(m,rig,move,spread);
        if(falling<0)Warhorse.draw(m,time,air,broken,rig,ritual==null?rig.leftHand():ritual.reins(),split);
        else {
            double u=min(1,falling/OathCast.FALL);
            double rise=max(0,min(1,(falling-OathCast.FALL-OathCast.EXPOSED+13)/13));
            double away=u*(1-rise);
            if(away<.99){
                p.pushPose();
                p.translate(-away*2.8,.48*sin(PI*away),0);
                p.mulPose(Axis.ZP.rotation((float)(away*.49)));
                float ghost=m.ghost;
                if(away>.01)m.ghost=(float)(1-away);
                Warhorse.draw(m,time,air,false);
                m.ghost=ghost;
                p.popPose();
            }
            p.translate(.19*away,-.68*away,0);
            p.mulPose(Axis.XP.rotation((float)(.34*sin(u*PI))));
        }
        for (int side:new int[]{-1,1}) {
            if(split>0) separate(-.31,.18,.53*side,-.48*side);
            greave(side);
            if(split>0) p.popPose();
        }
        p.translate(-.20,1.66,0);
        p.mulPose(Axis.YP.rotation(rig.sweep()));
        p.mulPose(Axis.ZP.rotation(rig.body()));
        cape();
        body();
        helmet();
        for(int side:new int[]{-1,1}) {
            if(split>0) separate(.35,.19,.95*side,.38*side);
            arm(side);
            if(split>0) p.popPose();
        }
        p.popPose();
    }

    // As the saddle gives way, detach the metal sections at their joints.
    // Keep the breastplate fixed at the heart of the final discharge.
    private void separate(double x,double y,double z,double spin) {
        m.p.pushPose();
        m.p.translate(x*split,y*split,z*split);
        m.p.mulPose(Axis.YP.rotation((float)(spin*split)));
    }

    private void greave(int s) {
        var a=v(-.24,1.81,.32*s); var b=v(.29,1.48,.595*s); var foot=v(.04,1.02,.61*s);
        tube(m,a,b,.203,.158,8,MAIL);
        tube(m,b,foot,.165,.097,8,STEEL);
        tube(m,b.lerp(foot,.16),b.lerp(foot,.27),.174,.16,8,RIM);
        tube(m,b.lerp(foot,.78),foot,.124,.118,8,OBSIDIAN);
        hull(m,INK,new double[]{-.09,1,.61*s,.105,.115},new double[]{.22,.995,.61*s,.097,.139},
                new double[]{.36,1.04,.61*s,.039,.061});
        tube(m,v(-.05,.88,.73*s),v(.265,.88,.73*s),.025,.025,6,RIM);
        tube(m,v(-.05,.88,.73*s),v(.115,1.21,.73*s),.022,.022,6,RIM);
        tube(m,v(.265,.88,.73*s),v(.115,1.21,.73*s),.022,.022,6,RIM);
        for (int i=0;i<3;i++) {
            double x=-.32+i*.174,y=1.805-.13*i,z=.524*s+i*.061*s;
            loft(m,STEEL,new double[]{x,y,z,.26,.135},new double[]{x+.014,y+.055,z,.247,.121},
                    new double[]{x+.05,y+.21,z-.07*s,.135,.082});
            loft(m,RIM,new double[]{x,y-.015,z,.26,.137},new double[]{x,y+.027,z,.259,.138});
        }
        tube(m,b,b.add(.066,.024,s*.174),.163,.09,6,RIM);
        tube(m,b.add(.066,.024,s*.17),b.add(.12,.062,s*.197),.096,.055,6,STEEL);
    }
    private void body() {
        loft(m,0xff2687ff,new double[]{0,0,0,.24,.31},new double[]{0,.86,0,.24,.315});
        for(int j=0;j<3;j++) {
            double y=.12+j*.131;
            loft(m,STEEL,new double[]{0,y,0,.278,.311},new double[]{.014,y+.116,0,.246,.302});
            loft(m,j==0?RIM:light,new double[]{0,y-.02,0,.281,.317},new double[]{0,y+.014,0,.282,.314});
        }
        loft(m,MAIL,new double[]{.017,.406,0,.236,.27},new double[]{.055,.627,0,.291,.384},
                new double[]{.01,.812,0,.278,.44},new double[]{-.012,.956,0,.204,.26});
        for(int s:new int[]{-1,1}) {
            Vec3 top=v(.237,.864,.296*s), mid=v(.36,.71,0), lower=v(.301,.486,0);
            facet(m,top,v(.21,.642,.335*s),lower,mid,STEEL);
            tube(m,top,mid,.023,.041,5,RIM);
            tube(m,top,v(.263,.639,.285*s),.022,.01,5,OBSIDIAN);
            tube(m,v(.273,.604,.222*s),lower,.016,.022,5,RIM);
        }
        tube(m,v(.322,.75,0),v(.299,.416,0),.033,.017,6,FROST);
        tube(m,v(.351,.678,0),v(.403,.678,0),.092,.058,6,light);
        loft(m,OBSIDIAN,new double[]{0,.878,0,.22,.232},new double[]{0,.958,0,.31,.34});
        loft(m,FROST,new double[]{0,.944,0,.304,.333},new double[]{0,.968,0,.309,.339});
    }
    private void helmet() {
        var p=m.p;
        p.pushPose();
        p.translate(.061,.95,0);
        if(split>0) {
            p.translate(-.53*split,.84*split,.139*split);
            p.mulPose(Axis.XP.rotation((float)(.61*split)));
        }
        p.mulPose(Axis.ZP.rotation(rig.helmet()));
        loft(m,INK,new double[]{.096,-.053,0,.089,.082},new double[]{.054,.184,0,.222,.214},
                new double[]{-.025,.38,0,.211,.225},new double[]{-.07,.488,0,.141,.191});
        for (int s:new int[]{-1,1}) {
            Vec3 nose=v(.301,.129,0),brow=v(.298,.238,0),temple=v(.176,.303,s*.224);
            Vec3 eye=v(.299,.149,.007*s),end=v(.175,.218,.222*s);
            Vec3 jaw=v(.192,-.069,.025*s);
            facet(m,nose,v(.18,.192,s*.207),v(.034,-.025,.109*s),jaw,0xff161131);
            tube(m,v(.18,.198,s*.21),jaw,.012,.004,4,EDGE);
            m.quad(eye,end,end.add(.004,.057,.002*s),eye.add(.002,.057,0),0xff15baff);
            m.quad(eye.add(.004,.011,0),end.add(.006,.043,0),end.add(.007,.054,0),eye.add(.004,.047,0),0xffedffff);
            tube(m,end.add(.002,.038,0),v(-.195,.352,.32*s),.023,0,4,FROST);
            Vec3 peak=v(-.122,.537,.087*s),edge=v(-.254,.393,.201*s);
            facet(m,brow,temple,edge,peak,STEEL);
            facet(m,brow,peak,v(-.076,.575,0),v(.221,.404,0),EDGE);
            tube(m,brow,temple,.017,.014,5,RIM);
            // Three solid ridges leave the black faceplate, then sweep into a bladed crown.
            Vec3 root=v(.226,.323,.13*s),ridge=v(-.196,.53,.232*s),tip=v(-.604,.843,.317*s);
            Vec3 low=v(-.271,.445,.276*s);
            facet(m,root,temple,low,ridge,MAIL);
            facet(m,low,tip,ridge,root,STEEL);
            tube(m,root,ridge,.023,.044,5,RIM);
            tube(m,ridge,tip,.044,0,5,0xffb8acff);
            tube(m,low,v(-.718,.586,.352*s),.049,0,5,EDGE);
        }
        tube(m,v(.298,.221,0),v(.147,.506,0),.033,.054,5,EDGE);
        tube(m,v(.147,.506,0),v(-.193,.936,0),.073,0,5,RIM);
        tube(m,v(.152,.493,0),v(-.116,.81,0),.021,0,5,light);
        p.popPose();
    }

    private void arm(int s) {
        boolean lance=s<0;
        Vec3 shoulder=v(-.038,.822,.412*s);
        Vec3 hand=lance?rig.hand():ritual==null?rig.leftHand():ritual.reins();
        if(toll>0 && ritual==null) hand=v(lance?.49:.64,(lance?.78:.54)+Math.min(10,toll-1)*.015,lance?-.156:0);
        // Solve two rigid links to the animated grip. Bend toward the outside of the armour.
        Vec3 delta=hand.subtract(shoulder), axis=delta.normalize();
        Vec3 pole=v(-.43,-.69-.16*rig.drive(),.87*s);
        Vec3 bend=pole.subtract(axis.scale(pole.dot(axis))).normalize();
        double reach=delta.length(), upper=.424, forearm=.469;
        double along=(upper*upper-forearm*forearm+reach*reach)/(2*reach);
        Vec3 elbow=shoulder.add(axis.scale(along)).add(bend.scale(sqrt(max(0,upper*upper-along*along))));
        tube(m,shoulder,elbow,.151,.107,8,INK);
        tube(m,elbow,hand,.13,.104,8,0xff30295a);
        for (double k:new double[]{.14,.78}) tube(m,elbow.lerp(hand,k),elbow.lerp(hand,k+.085),.144,.144,8,RIM);
        tube(m,hand.add(0,-.11,0),hand.add(.012,.093,0),.093,.111,7,MAIL);
        // Three overlapping, flared spaulders narrow toward the neck.
        for(int i=0;i<3;i++) {
            double x=-.078-i*.036,y=.692+.112*i,z=(.56-.046*i)*s,r=.314-.023*i;
            loft(m,i==2?STEEL:MAIL,new double[]{x,y,z,r,.211},new double[]{x-.023,y+.042,z,r+.003,.203},
                    new double[]{x+.027,y+.161,z-.041*s,r*.68,.142});
            loft(m,RIM,new double[]{x,y-.011,z,r+.014,.214},new double[]{x-.015,y+.022,z,r+.011,.218});
            tube(m,v(x-.14,y+.082,z+.102*s),v(x-.597,y+.193+i*.052,z+.185*s),.093,.002,5,i==2?0xff7665cf:EDGE);
        }
        if(toll>0) {
            if(lance) CastleArt.planted(m,hand,toll);
        } else if (lance) lance(hand); else if(move!=3) shield(hand);
    }
    private void shield(Vec3 hand) {
        // The catch resolves before the landing starts.
        var p=m.p;
        p.pushPose();
        Vec3 center=ritual==null?rig.shieldCenter():ritual.shieldCenter();
        tube(m,hand,center,.048,.061,6,EDGE);
        p.translate(center.x,center.y,center.z);
        p.mulPose(Axis.YP.rotation(.55f));
        if(ritual!=null) p.mulPose(Axis.XP.rotation((float)(-1.12*ritual.guard())));
        p.mulPose(Axis.ZP.rotation(-.12f));
        p.scale(1,1.27f,1);
        double[][] shape={{0,.49},{.335,.294},{.307,-.126},{.236,-.29},{0,-.586},{-.236,-.29},{-.307,-.126},{-.335,.294}};
        for (int i=0;i<8;i++) {
            double[] a=shape[i],b=shape[(i+1)%8];
            Vec3 aa=v(a[0],a[1],0),bb=v(b[0],b[1],0),mid=v(0,.045,.143);
            facet(m,aa,bb,mid,mid,i<4?STEEL:MAIL);
            tube(m,aa,bb,.031,.031,5,RIM);
            tube(m,aa.scale(.819).add(0,0,.037),bb.scale(.819).add(0,0,.037),.009,.009,4,OBSIDIAN);
        }
        for(int s:new int[]{-1,1}) {
            tube(m,v(0,.025,.155),v(0,s>0?.419:-.466,.042),.031,.008,5,RIM);
            tube(m,v(0,.04,.148),v(.244*s,.16,.055),.026,.014,5,RIM);
        }
        tube(m,v(0,.028,.138),v(0,.028,.22),.122,.046,4,light);
        Firmament.spark(m,v(0,.028,.222),.223,light);
        p.popPose();
    }
    private void lance(Vec3 hand) {
        var p=m.p;
        p.pushPose(); p.translate(hand.x,hand.y,hand.z);
        p.mulPose(Axis.YP.rotation(rig.yaw()));
        p.mulPose(Axis.ZP.rotation(rig.tilt()));
        tube(m,v(-1.29,0,0),v(2.591,0,0),.045,.058,8,STEEL);
        CastleArt.hammer(m,v(-1.51,0,0),v(1,0,0),.8);
        for(double x:new double[]{-1.25,-.62,-.17,.149,.725,1.302,2.06,2.4})
            tube(m,v(x,0,0),v(x+.044,0,0),.07,.075,7,EDGE);
        tube(m,v(.175,0,0),v(.47,0,0),.147,.071,6,OBSIDIAN);
        tube(m,v(2.22,0,0),v(2.651,0,0),.072,.158,6,STEEL);
        tube(m,v(2.63,0,0),v(4.109,0,0),.152,0,6,RIM);
        for(int j=0;j<4;j++) {
            p.mulPose(Axis.XP.rotationDegrees(90));
            tube(m,v(.28,.06,0),v(2.655,.061,0),.009,.015,4,glow);
            Vec3 ridge=v(2.592,.218,0);
            facet(m,v(2.35,.06,0),v(2.13,.316,0),ridge,v(3.06,.048,0),EDGE);
            m.quad(v(2.13,.316,0),ridge,v(4.141,0,0),v(2.586,.185,0),light);
            tube(m,v(2.116,.325,0),v(2.635,.109,0),.003,.041,5,glow);
            m.quad(v(2.45,.148,0),v(2.67,.244,0),v(4.35,0,0),v(3.02,.063,0),0x579bceff);
            m.beam(v(2.73,.169,0),v(4.184,0,0),.018,IVORY);
        }
        p.popPose();
    }

    // Five overlapping, ragged streamers. Stars are attached to the moving fold rather than the camera.
    private Vec3 silk(double u,double z,int layer) {
        double phase=layer*.91+10*u-time*.248;
        double flight=rig.flight();
        double surge=rig.wind()*.24+rig.drive()*.13+rig.kick()*.39;
        double length=(2.65+flight*.73+Math.abs(rig.bank())*.97)*(.94+.123*cos(5*layer)+.079*sin(z*9.7));
        double x=-.252-u*length;
        double y=.868-u*(1.055-.365*flight)+u*.224*sin(phase)+.086*cos(6*z+u*5-time*.127)
                -.11*z*z-u*z*.79+u*.18*cos(4.12*layer);
        double turn=rig.bank()*u*u;
        return v(x,y+(surge-.397*rig.rear())*u+.12*u*sin(rig.gait()-u*4),z*(.297+.52*u)
                +u*.155*sin(time*.147-u*5+layer*.41)-2.74*turn);
    }
    private void cape() {
        for(int layer=-2;layer<=2;layer++) {
            double z=layer*.42;
            Vec3 a=silk(0,z-.267,layer),b=silk(0,z+.267,layer);
            for(int i=1;i<=24;i++) {
                double u=i/24d,w=.268*(1-pow(u,3.42));
                Vec3 c=silk(u,z-w,layer),d=silk(u,z+w,layer);
                int alpha=(int)(235-162*u);
                m.quad(a,b,d,c,alpha<<24 | (layer%2==0?0x4125b7:0x332385));
                Vec3 aa=a.lerp(b,.24),cc=c.lerp(d,.24);
                m.quad(a,aa,cc,c,alpha<<24 | (layer==0?0x486aff:0x723cdf));
                m.beam(a,c,.014*(1-.65*u),alpha<<24 | 0xaf9fff);
                if (i%3==0) {
                    Vec3 spark=c.lerp(d,.5+.31*sin(i*25+layer));
                    Firmament.spark(m,spark,.032+.015*cos(u*27+time*.1),0xffceeaff);
                }
                a=c; b=d;
            }
        }
        for (int i=0;i<30;i++) {
            double u=(i*.387+time*.009)%1;
            Vec3 spark=silk(u,.89*sin(8.8*i),i%5-2).add(-u*.46,u*.49*cos(i*2.61),0);
            Firmament.spark(m,spark,.018+.028*pow(sin(i+time*.14),2),0xc3b39cff);
        }
    }
}
