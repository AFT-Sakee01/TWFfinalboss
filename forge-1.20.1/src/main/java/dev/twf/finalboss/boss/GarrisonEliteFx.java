package dev.twf.finalboss.boss;

import com.mojang.math.Axis;
import net.minecraft.world.phys.Vec3;

import static dev.twf.finalboss.boss.GarrisonFx.*;
import static dev.twf.finalboss.boss.GarrisonKind.*;
import static java.lang.Math.*;

/** The three sealed rooms share a rune vocabulary but have distinct silhouettes:
 * linked shackles, forked lightning and hooked thorns. Hazard boundaries stay
 * on the server's coordinates, including both ends of a teleport. */
final class GarrisonEliteFx {
    private static final int ROSE=0xff54b7, PINK=0xffb6e7, MAGENTA=0xa71360,
            BLUE=0x3795ff, ARC=0x92faff, INDIGO=0x1625ad, LEAF=0x72ed5a,
            ACID=0xd2ff61, MOSS=0x175539, RED=0xff3c64, WHITE=0xfff4fb;
    private static final Vec3 FLOOR=new Vec3(0,.067,0), UP=new Vec3(0,1,0);
    private static final double TURN=PI*2;
    private final GarrisonFx fx;
    private final GarrisonMob mob;
    private final Vec3 mark;
    private final double t;

    GarrisonEliteFx(GarrisonFx fx) {
        this.fx=fx;
        mob=fx.mob;
        mark=fx.mark.add(FLOOR);
        t=fx.t;
    }

    void draw(boolean main,boolean after) {
        switch(mob.kind()) {
            case GOLEM -> { if(main) gravity(after); else chainStrike(after); }
            case JAILER -> { if(main) blink(after); else grid(after); }
            case BEAST -> { if(main) spores(after); else brambles(after); }
            default -> { }
        }
    }

    /** Suspended links and a split sigil leave the face and the core visible.
     * Seals can remain visible indefinitely, so their motion uses entity time. */
    void seal() {
        double age=mob.tickCount+cycle(t);
        double r=mob.kind()==JAILER?1.68:2.14;
        int color=mob.kind()==GOLEM?ROSE:mob.kind()==JAILER?BLUE:LEAF;
        int shine=mob.kind()==GOLEM?PINK:mob.kind()==JAILER?ARC:ACID;
        Vec3 face=Vec3.directionFromRotation(0,mob.getYRot()), side=UP.cross(face);
        if(mob.projected()) projection(face,side,color,shine,age);
        fx.band(FLOOR,r-.26,r,0,TURN,color,.16);
        fx.band(FLOOR,r-.039,r,0,TURN,color,.88);
        for(int i=0;i<8;i++) {
            double angle=i*PI/4+age*.007;
            fx.band(FLOOR,r-.26,r-.215,angle+.094,PI/4-.188,shine,.82);
            Vec3 point=at(FLOOR,angle,r-.115,0);
            Vec3 tip=at(FLOOR,angle,r-.38,.01);
            for(int s=-1;s<=1;s+=2) {
                Vec3 a=at(FLOOR,angle+s*.065,r-.216,0);
                fx.line(point,a,.039,shine,.96);
                fx.line(a,tip,.038,color,.92);
            }
        }
        for(int s=-1;s<=1;s+=2) {
            Vec3 rail=side.scale(s*r);
            Vec3 sigil=rail.add(0,mob.getBbHeight()*.78+.12*sin(age*.072+s),0);
            Vec3 wrist=mob.kind()==GOLEM
                    ? rail.scale(.5).add(face.scale(.32)).add(0,1.34,0)
                    : rail.scale(.24).add(face.scale(.19)).add(0,mob.getBbHeight()*.56,0);
            chain(wrist,sigil,.14,color,shine,.85);
            chain(sigil,rail.scale(.71).subtract(face.scale(r*.64)).add(FLOOR),.1,color,shine,.72);
            Vec3 l=sigil.subtract(side.scale(.29)), right=sigil.add(side.scale(.29));
            Vec3 top=up(sigil,.47), low=up(sigil,-.47);
            fx.mesh.quad(top,l,low,right,ink(0x1e1440,.88));
            fx.line(top,l,.057,color,1);fx.line(top,right,.057,color,1);
            fx.line(low,l,.057,color,1);fx.line(low,right,.057,color,1);
            // Keyhole, lightning bolt, or split fern.
            if(mob.kind()==GOLEM) {
                fx.line(up(sigil,.01),up(sigil,-.19),.079,shine,1);
                fx.glint(up(sigil,.1),.13,WHITE,1);
            } else if(mob.kind()==JAILER) {
                Vec3 a=sigil.add(side.scale(.105)), b=sigil.subtract(side.scale(.105));
                fx.line(up(sigil,.22),b,.05,shine,1);fx.line(a,b,.046,WHITE,1);
                fx.line(a,up(sigil,-.22),.05,shine,1);
            } else {
                fx.line(up(sigil,.22),up(sigil,-.19),.045,shine,1);
                fx.line(up(sigil,-.09),up(sigil.add(side.scale(.13)),.067),.046,shine,1);
                fx.line(up(sigil,-.09),up(sigil.subtract(side.scale(.13)),.067),.046,shine,1);
            }
            fx.glint(top,.14,shine,.96);
        }
    }

    /** Fallback cells have no force-field blocks. Project the nine panes behind
     * the captive. This is visual only, so the floor and the doorway stay clear. */
    private void projection(Vec3 face,Vec3 side,int color,int shine,double age) {
        Vec3 base=face.scale(-1.3);
        for(int x=-1;x<=1;x++)for(int y=0;y<3;y++) {
            Vec3 p=base.add(side.scale(x)).add(0,y+.5,0);
            Vec3 along=side.scale(.476);
            Vec3 l=p.subtract(along),r=p.add(along);
            double wave=.5+.5*cos(age*.075-x*1.6-y*.92);
            fx.mesh.quad(up(l,-.476),up(l,.476),up(r,.476),up(r,-.476),ink(color,.15+wave*.14));
            Vec3 top=up(p,.34),bottom=up(p,-.34);
            for(int s=-1;s<=1;s+=2) {
                Vec3 tip=p.add(side.scale(s*.34));
                fx.line(top,tip,.024,shine,.27+wave*.33);
                fx.line(bottom,tip,.024,shine,.27+wave*.33);
            }
            fx.glint(p,.083,shine,.54+wave*.33);
        }
        for(int j=0;j<=3;j++) {
            Vec3 end=base.add(side.scale(j-1.5));
            fx.line(end,up(end,3),.037,color,.79);
            fx.line(up(base.add(side.scale(-1.5)),j),up(base.add(side.scale(1.5)),j),.037,color,.79);
        }
    }

    // Alternating link planes reveal the pull direction even when viewed end-on.
    private void chain(Vec3 a,Vec3 b,double sag,int color,int edge,double alpha) {
        if(alpha<.01) return;
        double length=a.distanceTo(b);
        int n=max(2,min(20,(int)ceil(length/.29)));
        Vec3 axis=b.subtract(a).normalize();
        Vec3 x=axis.cross(abs(axis.y)>.94?fx.side:UP).normalize(), y=x.cross(axis);
        Vec3 flat=axis.scale(length*.57/n);
        for(int i=0;i<n;i++) {
            double u=(i+.5)/n;
            Vec3 center=up(a.lerp(b,u),-sag*4*u*(1-u));
            Vec3 longEnd=up(flat,-sag*4*(1-2*u)*.57/n);
            Vec3 wing=(i%2==0?x:y).scale(.095);
            Vec3 left=center.subtract(longEnd), right=center.add(longEnd);
            for(int s=-1;s<=1;s+=2) {
                Vec3 l=left.add(longEnd.scale(.41)).add(wing.scale(s));
                Vec3 r=right.subtract(longEnd.scale(.41)).add(wing.scale(s));
                fx.line(left,l,.048,color,alpha);
                fx.line(l,r,.054,s>0?edge:color,alpha);
                fx.line(r,right,.048,color,alpha);
            }
        }
    }

    private void jump(Vec3 p,Vec3 axis,int color,double glow) {
        for(int s=-1;s<=1;s+=2) {
            Vec3 tip=up(p,.2+.049*sin(t*.48));
            fx.line(p.add(axis.scale(.16*s)),tip,.057,color,glow);
            fx.line(up(p,.15).add(axis.scale(.16*s)),up(tip,.15),.041,WHITE,glow*.92);
        }
    }

    /** Symmetric lanes with a hard edge at the true half width. */
    private void lane(Vec3 a,Vec3 b,double half,int color,double progress,boolean fixed) {
        Vec3 w=UP.cross(b.subtract(a)).normalize().scale(half);
        fx.mesh.quad(a.add(w),b.add(w),b.subtract(w),a.subtract(w),ink(color,fixed?.23:.11));
        for(int s=-1;s<=1;s+=2) {
            Vec3 l=a.add(w.scale(s)),r=b.add(w.scale(s));
            fx.line(l,r,.068,color,fixed?.97:.46);
            fx.line(up(l,.012),up(l.lerp(r,unit(progress)),.012),.037,WHITE,.92);
        }
        fx.line(a.add(w),a.subtract(w),.041,color,.74);
        fx.line(b.add(w),b.subtract(w),.06,color,.91);
    }

    private void gravity(boolean after) {
        if(after) {
            double a=unit(1-t/9);
            fx.band(FLOOR,3,6,0,TURN,ROSE,a*.36);
            fx.band(up(FLOOR,.26),3+2.75*(1-a),3.22+2.75*(1-a),0,TURN,PINK,a*.96);
            for(int i=0;i<12;i++) fx.glint(at(FLOOR,i*PI/6,4.5,.27+a*.33),.19,PINK,a);
            return;
        }
        if(t<23) {
            double strength=t<8?.34+.056*t:1;
            fx.band(FLOOR,6.93,7,0,TURN,ROSE,strength*.78);
            for(int i=0;i<10;i++) {
                double angle=i*TURN/10;
                double u=cycle(t*.056+i*.63);
                Vec3 p=at(FLOOR,angle,6.83-5.9*u,.12+.5*u);
                Vec3 q=at(FLOOR,angle,7-5.58*u,.11+.47*u);
                Vec3 wing=new Vec3(-sin(angle)*.19,0,cos(angle)*.19);
                fx.line(q.add(wing),p,.052,PINK,strength*.84);
                fx.line(q.subtract(wing),p,.052,PINK,strength*.84);
                fx.line(at(FLOOR,angle,6.9,0),at(FLOOR,angle,1.28,0),.024,ROSE,.49*strength);
                if(t>=8) {
                    Vec3 stone=at(p,angle+.24,.26,.46*sin(PI*u));
                    double size=.09+.13*u;
                    fx.mesh.box(stone.x,stone.y,stone.z,size,size*.68,size,ink(0xb077a1,.86));
                    fx.line(stone,at(stone,angle,.45,-.16),.043,ROSE,.72);
                }
            }
        }
        if(t<38) {
            boolean fixed=t>=24;
            fx.clock(mark,2.35,ROSE,(t-24)/14,fixed);
            fx.band(mark,0,2.15,0,TURN,MAGENTA,fixed?.31:.16);
            for(int s=-1;s<=1;s+=2) {
                double raised=unit((t-20)/12)*unit((38-t)/5);
                Vec3 hand=fx.side.scale(s*(.94+.19*raised)).add(fx.forward.scale(.42+.29*raised));
                Vec3 anchor=mark.add(fx.side.scale(s*1.15));
                chain(up(hand,1.26+.55*raised),up(anchor,.15),fixed?.14:.3,ROSE,PINK,fixed?.96:.6);
                fx.glint(up(anchor,.14),.205,PINK,.92);
                if(fixed) gauntlet(anchor,s,unit((t-24)/14));
            }
        } else {
            fx.burst(mark,2.35,ROSE,t-38);
            fx.clock(FLOOR,6,ROSE,(t-38)/12,true);
            fx.band(FLOOR,3,3.11,0,TURN,PINK,.98);
            fx.band(FLOOR,3,5.84,0,TURN,MAGENTA,.28);
            for(int i=0;i<12;i++) {
                double a=i*PI/6;
                Vec3 tip=at(FLOOR,a,5.8,.2);
                fx.line(at(FLOOR,a,3.1,.2),tip,.032,ROSE,.73);
                jump(at(FLOOR,a,4.5,.09),new Vec3(-sin(a),0,cos(a)),PINK,.97);
            }
        }
    }

    /** Echo the segmented knuckles, gold cuff and keyway of the raised stone fists. */
    private void gauntlet(Vec3 anchor,int s,double u) {
        double drop=1-u*u*u;
        Vec3 p=up(anchor,.39+(2.16+s*.27)*drop);
        fx.line(up(anchor,.14),up(p,-.31),.055,ROSE,.65);
        KnightClient.Mesh mesh=fx.mesh;
        mesh.p.pushPose();
        mesh.p.translate(p.x,p.y,p.z);
        mesh.p.mulPose(Axis.YP.rotation((float)atan2(fx.forward.x,fx.forward.z)));
        mesh.box(0,0,-.05,.77,.61,.53,ink(0x832356,.74));
        mesh.box(-s*.408,-.084,.055,.22,.37,.41,ink(ROSE,.62));
        for(int j=-1;j<=1;j++) {
            double x=j*.269;
            mesh.box(x,-.147,.133,.238,.46,.51,ink(0xe3488c,.64));
            mesh.box(x,-.19,.139,.245,.044,.53,ink(PINK,.92));
            mesh.box(x,-.31,.135,.225,.12,.42,ink(ROSE,.82));
        }
        mesh.box(0,.233,0,.89,.205,.76,ink(0xa42668,.79));
        mesh.box(0,.233,0,.908,.05,.774,ink(0xffc08c,.89));
        mesh.box(0,.352,0,.838,.045,.7,ink(PINK,.91));
        Vec3 key=new Vec3(0,.233,.402);
        mesh.quad(up(key,.166),key.add(-.166,0,0),up(key,-.166),key.add(.166,0,0),ink(MAGENTA,1));
        fx.glint(key,.111,WHITE,1);
        for(int j=-1;j<=1;j+=2) {
            Vec3 w=new Vec3(.306*j,.32,-.146*j);
            fx.line(w,up(w,.26+.54*u),.043,ROSE,.68);
        }
        mesh.p.popPose();
    }

    private void chainStrike(boolean after) {
        Vec3 end=FLOOR.add(fx.forward.scale(5.5));
        double u=after?1:unit((t-10)/18);
        if(!after) lane(FLOOR,end,.85,ROSE,u,t>=10);
        Vec3 start=up(fx.forward.scale(.54),1.17);
        Vec3 hook=up(FLOOR.lerp(end,.23+.77*u*u),.84);
        double alpha=after?unit(1-t/9):1;
        chain(start,hook,.17*(1-u),ROSE,PINK,alpha);
        for(int s=-1;s<=1;s+=2) {
            Vec3 outer=hook.add(fx.side.scale(.39*s));
            Vec3 back=outer.subtract(fx.forward.scale(.34));
            fx.line(hook,back,.089,PINK,alpha);
            fx.line(back,outer,.096,ROSE,alpha);
        }
        if(after) fx.burst(hook,.85,ROSE,t);
    }

    // Every knot moves continuously in a small envelope. The endpoints never jitter.
    private void arc(Vec3 a,Vec3 b,double width,double jag,double alpha) {
        if(alpha<=.01) return;
        int n=max(5,min(28,(int)ceil(a.distanceTo(b)*3.1)));
        Vec3 delta=b.subtract(a).normalize();
        Vec3 wing=delta.cross(abs(delta.y)>.94?fx.side:UP).normalize(), rise=wing.cross(delta);
        Vec3 prev=a;
        for(int i=1;i<=n;i++) {
            double u=(double)i/n, amp=sin(PI*u)*jag;
            Vec3 p=a.lerp(b,u).add(wing.scale(sin(i*8.13+t*.72)*amp))
                    .add(rise.scale(cos(i*17.21-t*.91)*amp*.86));
            fx.line(prev,p,width*3,BLUE,alpha*.28);
            fx.line(prev,p,width*1.6,BLUE,alpha*.94);
            fx.line(prev,p,width*.62,WHITE,alpha);
            if(i%5==3 && i<n) {
                Vec3 fork=p.add(wing.scale((i%2==1?-1:1)*amp*1.51)).add(delta.scale(.16));
                fx.line(p,fork,width*.56,ARC,alpha*.94);
                fx.line(fork,fork.add(delta.scale(.24)).add(rise.scale(amp*.9)),width*.32,BLUE,alpha);
            }
            prev=p;
        }
    }

    private void rift(Vec3 base,Vec3 right,double glow) {
        if(glow<=.01)return;
        Vec3 top=up(base,2.62), center=up(base,1.31);
        Vec3 left=center.subtract(right.scale(.59)), other=center.add(right.scale(.59));
        fx.mesh.quad(base,left,top,other,ink(INDIGO,.31*glow));
        for(Vec3 point:new Vec3[]{left,other}) {
            fx.line(top,point,.081,BLUE,.87*glow);
            fx.line(point,base,.081,ARC,.79*glow);
        }
        arc(base,top,.059,.24,.86*glow);
        fx.glint(top,.217,ARC,.88*glow);
    }

    private void blink(boolean after) {
        if(after) {
            if(mob.duration()==36)return; // A new obstruction canceled the teleport.
            fx.burst(mark,1.65,BLUE,t);
            arc(up(mark,3.47),mark,.16,.32,unit(1-t/7));
            return;
        }
        Vec3 a=mob.anchor(0).subtract(fx.feet).add(FLOOR);
        Vec3 b=mob.anchor(1).subtract(fx.feet).add(FLOOR);
        if(a.lengthSqr()>32*32 || b.lengthSqr()>32*32)return;
        Vec3 path=b.subtract(a).normalize(), cross=UP.cross(path);
        if(t<30) {
            lane(a,b,.85,BLUE,(t-14)/16,t>=14);
            double charge=unit((t-14)/8);
            rift(b,cross,.45+.5*charge);
            if(t>=22) {
                rift(a,cross,1-(t-22)/10);
                fx.burst(a,.88,BLUE,t-22);
                fx.burst(b,.88,BLUE,t-22);
            }
            for(int s=-1;s<=1;s+=2) {
                Vec3 off=cross.scale(.68*s).add(0,.34,0);
                arc(a.add(off),b.add(off),t>=22?.067:.038,.15,.46+charge*.54);
            }
            for(int i=0;i<4;i++) {
                Vec3 tip=a.lerp(b,cycle(t*(t>=22?.119:.047)+i*.25)).add(0,.12,0);
                for(int s=-1;s<=1;s+=2) {
                    Vec3 tail=tip.subtract(path.scale(.33)).add(cross.scale(.25*s));
                    fx.line(tip,tail,.057,ARC,t<14?.54:.96);
                }
            }
        } else {
            double flare=unit(1-(t-30)/7);
            fx.mesh.quad(a,b,up(b,1.96),up(a,1.96),ink(BLUE,.34*flare));
            arc(up(a,.96),up(b,.96),.19,.25,flare);
            fx.burst(mark,1.65,BLUE,(t-30)*1.33);
        }
        // A delayed circular blast stays at the old mark after the slash disappears.
        if(t>=14) {
            fx.clock(mark,1.65,ARC,(t-14)/30,true);
            fx.band(mark,.01,1.48,0,TURN,INDIGO,t>=30?.42:.12);
            if(t>=30) {
                double charge=unit((t-30)/14);
                for(int i=0;i<3;i++) {
                    Vec3 root=at(mark,TURN*i/3+t*.17,1.38,0);
                    arc(root,up(mark,2.63-charge*1.9),.043,.2,.86);
                }
                fx.glint(up(mark,2.63-charge*1.9),.25+.18*charge,WHITE,.96);
            }
        }
    }

    private void grid(boolean after) {
        double fade=after?unit(1-t/9):1;
        for(int axis=0;axis<2;axis++) {
            Vec3 dir=axis==0?new Vec3(1,0,0):new Vec3(0,0,1);
            Vec3 across=UP.cross(dir);
            Vec3 a=mark.subtract(dir.scale(4.5)), b=mark.add(dir.scale(4.5));
            if(!after)lane(a,b,.6,BLUE,(t-12)/26,t>=12);
            arc(up(a,.18),up(b,.18),after?.13:.055,.19,fade);
            for(int sign=-1;sign<=1;sign+=2) {
                Vec3 tip=mark.add(dir.scale(sign*4.5));
                fx.glint(up(tip,.18),.2,ARC,fade);
                if(!after) {
                    jump(mark.add(dir.scale(sign*2.8)),across,ARC,fade);
                    Vec3 p=mark.add(dir.scale(sign*4.5*cycle(t*.081)));
                    fx.line(p.add(across.scale(.53)),p.subtract(across.scale(.53)),.041,WHITE,.83);
                }
            }
        }
        if(after)fx.burst(mark,.76,BLUE,t);
    }

    // A tapered, crooked, two-tone spine. The tip bends toward the danger area.
    private void thorn(Vec3 p,Vec3 lean,double h,double w,double alpha) {
        if(h<=.02 || alpha<.01)return;
        Vec3 mid=p.add(lean.scale(.16)).add(0,h*.56,0), tip=p.add(lean).add(0,h,0);
        Vec3 x=UP.cross(lean).normalize().scale(w);
        Vec3 l=p.add(x), r=p.subtract(x), ridge=p.subtract(lean.normalize().scale(w));
        Vec3 a=mid.add(x.scale(.6)), b=mid.subtract(x.scale(.6));
        fx.mesh.quad(l,a,b,r,ink(MOSS,alpha));
        fx.mesh.quad(l,a,mid,ridge,ink(LEAF,alpha));
        fx.mesh.quad(r,b,mid,ridge,ink(0x31936b,alpha));
        fx.mesh.quad(a,b,tip,tip,ink(LEAF,alpha));
        fx.line(a,tip,.041,ACID,alpha);
        fx.line(b,tip,.033,0xe7ffb7,alpha);
    }

    private void brambles(boolean after) {
        double u=after?1:unit((t-10)/20), alpha=after?unit(1-t/9):1;
        Vec3 end=FLOOR.add(fx.forward.scale(6));
        if(!after)lane(FLOOR,end,1,LEAF,u,t>=10);
        for(int i=0;i<8;i++) {
            double f=(i+.58)/8;
            Vec3 p=FLOOR.lerp(end,f);
            double rise=after?.82*alpha:.16+.24*unit((u-f)*4);
            for(int s=-1;s<=1;s+=2) {
                Vec3 foot=p.add(fx.side.scale(s*.78));
                Vec3 lean=fx.forward.scale(.16).add(fx.side.scale(-s*.33));
                thorn(foot,lean,rise,.128,alpha);
            }
            if(!after && i%3==1)jump(up(p,.12),fx.side,ACID,.95);
        }
        if(after) {
            fx.line(up(FLOOR,.19),up(end,.19),.21,LEAF,alpha);
            fx.line(up(FLOOR,.19),up(end,.19),.074,ACID,alpha);
        }
    }

    private void mist() {
        // Low overlapping wisps. No opaque sphere or full-height obstruction.
        for(int i=0;i<18;i++) {
            double age=cycle(t*.021+i*.618);
            double a=i*2.4+t*.019, fade=sin(PI*age);
            double r=.43+1.72*cycle(i*.417);
            Vec3 center=at(mark,a,r,.088+age*1.06);
            Vec3 left=at(center,a+PI/2,.62*fade,0), right=at(center,a-PI/2,.62*fade,0);
            Vec3 tip=at(center,a+.61,.25,.36*fade);
            fx.mesh.quad(left,tip,right,up(center,-.26*fade),ink(LEAF,.18*fade));
            fx.mesh.quad(left,tip,right,up(center,.1),ink(ACID,.09*fade));
            fx.glint(up(center,.31),.052+.038*fade,ACID,.89*fade);
        }
    }

    private void spores(boolean after) {
        if(after) {fx.burst(mark,2.75,LEAF,t);return;}
        double last=t<26?14:t<46?26:46, next=t<26?26:t<46?46:64;
        fx.clock(mark,2.75,LEAF,(t-last)/(next-last),t>=14);
        fx.band(mark,0,2.59,0,TURN,0x54b82d,t<26?.14:.34);
        if(t<26) {
            Vec3 mouth=up(fx.forward.scale(1.05),.85);
            double u=unit((t-14)/12);
            Vec3 glob=mouth.lerp(mark,u).add(0,1.55*sin(PI*u),0);
            fx.glint(glob,.24,ACID,.98);
            for(int i=0;i<5;i++) {
                Vec3 p=at(glob,i*TURN/5+t*.21,.18,.075*sin(i+t*.32));
                fx.glint(p,.086,LEAF,.89);
            }
        } else {
            mist();
            fx.burst(mark,2.75,LEAF,t-last);
        }
        // Ground bite and poison circles have separate centers and separate clocks.
        if(t>=29 && t<54) {
            double fade=unit((54-t)/8);
            if(t<46)fx.clock(FLOOR,4.5,ACID,(t-29)/17,true);
            else fx.burst(FLOOR,4.5,ACID,t-46);
            for(int i=0;i<18;i++) {
                double a=i*TURN/18;
                Vec3 dir=new Vec3(cos(a),0,sin(a));
                Vec3 root=FLOOR.add(dir.scale(4.24));
                thorn(root,dir.scale(-.44),t<46?.21+.17*unit((t-29)/17):.96*fade,.17,fade);
                if(t<46 && i%3==0)jump(FLOOR.add(dir.scale(3.49)),UP.cross(dir),ACID,.96);
                if(t<46)fx.line(root,FLOOR.add(dir.scale(1.15)),.027,ACID,.4);
            }
        }
        if(t>=46 && mob.progress()>=1) {
            Vec3 source=up(mob.anchor(0).subtract(fx.feet),.91);
            if(source.lengthSqr()>32*32)return;
            Vec3 end=up(fx.forward.scale(1.05),.85);
            for(int i=0;i<3;i++) {
                double u=unit((t-46-i*2.4)/12);
                Vec3 prev=source;
                for(int k=0;k<=6;k++) {
                    double f=max(0,u-.04*(6-k));
                    Vec3 p=source.lerp(end,f).add(fx.side.scale((i-1)*.56*sin(f*PI))).add(0,.88*sin(f*PI),0);
                    if(k>0)fx.line(prev,p,.027+.011*k,RED,k*.16);
                    prev=p;
                }
                fx.glint(prev,.16,0xff7596,.95);
            }
        }
    }
}
