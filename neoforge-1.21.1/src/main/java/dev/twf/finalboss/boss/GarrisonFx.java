package dev.twf.finalboss.boss;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Client-only telegraphs. All marks are server positions relative to the interpolated feet.
 * A fixed boundary shows reach. Only the inset clock and charge motes move during windup.
 * No particle setting, packet history or local target selection is required. */
final class GarrisonFx {
    private static final int ICE=0x8ee7ff, THORN=0xff5076, STAR=0xd28bff, SILK=0xffdf68,
            GOLD=0xffb348, FIRE=0xff7837, OPEN=0x66ffe8, WHITE=0xfff7e5, INK=0x261333;
    private static final double TURN=2*PI;
    private static final Vec3 UP=new Vec3(0,1,0), FLOOR=new Vec3(0,.058,0);

    /** Depth-test against masonry and the model, but never mask the mob or the next translucent layer. */
    private static final class Layer extends RenderType {
        private Layer() { super("twf_garrison", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
                65536,false,false,()->{},()->{}); }
        static final RenderType TYPE=create("twf_garrison",DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.QUADS,
                65536,false,false,CompositeState.builder().setShaderState(POSITION_COLOR_SHADER)
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setDepthTestState(LEQUAL_DEPTH_TEST)
                        .setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE).createCompositeState(false));
    }

    final GarrisonMob mob;
    final KnightClient.Mesh mesh;
    final Vec3 feet,mark,forward,side;
    final double t;

    static void render(GarrisonMob mob,float partial,PoseStack pose,MultiBufferSource buffers) {
        if(!mob.isAlive() || mob.isInvisible() || mob.action()==0 && !mob.coated() && !mob.sealed()) return;
        new GarrisonFx(mob,partial,RemixMaterial.WARD.mesh(pose,buffers,Layer.TYPE)).draw();
    }

    private GarrisonFx(GarrisonMob mob,float partial,KnightClient.Mesh mesh) {
        this.mob=mob;
        this.mesh=mesh;
        feet=mob.getPosition(partial);
        Vec3 delta=mob.mark().subtract(feet);
        mark=delta.lengthSqr()<32*32 ? delta : Vec3.ZERO;
        Vec3 aim=new Vec3(mark.x,0,mark.z);
        forward=aim.lengthSqr()<.0001 ? Vec3.directionFromRotation(0,mob.getYRot()) : aim.normalize();
        side=UP.cross(forward);
        t=mob.age()+partial;
    }

    private void draw() {
        if(mob.sealed()) { new GarrisonEliteFx(this).seal(); return; }
        if(mob.coated()) coat();
        if(mob.action()==0) return;
        boolean after=mob.action()>=3;
        if(mob.action()==3) opening();
        if(after && t>9) return;
        boolean main=(after?mob.lastAction():mob.action())==1;
        switch(mob.kind()) {
            case GUARD -> thrust(after);
            case HOUND -> { if(main) pounce(after); else rake(after); }
            case RAVEN -> shot(after,14,28,15,STAR);
            case MOTH -> { if(main) silk(after); else shot(after,10,22,8,FIRE); }
            case BEETLE -> {
                if(after) echo(FLOOR,3.5,.45,GOLD,t);
                else toll(3.5,.45,GOLD,t/26,t>=18);
            }
            case SPIDER -> { if(main) web(after); else shot(after,12,26,10,STAR); }
            case BELL -> bell(main,after);
            case FORGE -> { if(main) forge(after); else fan(after); }
            case GOLEM,JAILER,BEAST -> new GarrisonEliteFx(this).draw(main,after);
        }
    }

    static double unit(double x) { return max(0,min(1,x)); }
    static double cycle(double x) { return x-floor(x); }
    static int ink(int rgb,double opacity) { return rgb|((int)(255*unit(opacity))<<24); }
    static Vec3 at(Vec3 p,double a,double r,double h) { return p.add(cos(a)*r,h,sin(a)*r); }
    static Vec3 up(Vec3 p,double y) { return p.add(0,y,0); }

    void line(Vec3 a,Vec3 b,double w,int color,double alpha) {
        if(alpha>.005) mesh.beam(a,b,w,ink(color,alpha));
    }

    void glint(Vec3 p,double size,int rgb,double alpha) {
        if(alpha<.01 || size<=0) return;
        line(up(p,-size),up(p,size),size*.23,rgb,alpha);
        line(p.add(-size*.68,0,0),p.add(size*.68,0,0),size*.19,rgb,alpha);
        line(p.add(0,0,-size*.68),p.add(0,0,size*.68),size*.19,rgb,alpha);
        line(up(p,-size*.34),up(p,size*.34),size*.33,WHITE,alpha);
    }

    // A 2D path with a controlled radial span also doubles as a filled annular sector.
    void band(Vec3 p,double inner,double outer,double from,double sweep,int color,double opacity) {
        if(opacity<.005 || sweep<=.001 || outer<=inner) return;
        int steps=max(2,(int)ceil(sweep*min(11,4+outer*1.5)));
        int c=ink(color,opacity);
        Vec3 a=at(p,from,inner,0), b=at(p,from,outer,0);
        for(int i=1;i<=steps;i++) {
            double angle=from+sweep*i/steps;
            Vec3 x=at(p,angle,inner,0), y=at(p,angle,outer,0);
            mesh.quad(a,b,y,x,c);
            a=x;
            b=y;
        }
    }

    void clock(Vec3 p,double r,int color,double progress,boolean locked) {
        double u=unit(progress);
        band(p,r-.15,r,0,TURN,INK,locked?.67:.32);
        band(p,r-.066,r,0,TURN,color,locked?.96:.46);
        band(p,r-.14,r-.086,-PI*.5,TURN*u,WHITE,.89);
        int n=r<2?8:12;
        for(int i=0;i<n;i++) {
            double a=i*TURN/n-PI*.5;
            double len=i%(n/4)==0?.37:.23;
            line(at(p,a,r-len,.01),at(p,a,r-.085,.01),.047,i<n*u?WHITE:color,locked?.94:.58);
        }
        glint(at(p,TURN*u-PI*.5,r-.115,.06),.12,color,.93);
    }

    void burst(Vec3 p,double radius,int color,double time) {
        double u=unit(time/9), a=(1-u)*(1-u);
        if(a<.004) return;
        double reach=radius*(1-a);
        band(p,max(0,reach-.26),reach+.04,0,TURN,color,.79*a);
        for(int i=0;i<12;i++) {
            double angle=i*2.39996, d=reach*(.6+.37*cycle(i*.73));
            double height=(.24+cycle(i*.37))*sin(PI*pow(u,.74));
            Vec3 end=at(p,angle,d,height);
            line(at(p,angle,d*.68,height*.78),end,.035+.05*a,i%3==0?WHITE:color,a);
        }
    }

    // Keep the ray at its specified height and stop the warning at the first solid face.
    private Vec3 clipped(Vec3 start,Vec3 end) {
        var hit=mob.level().clip(new ClipContext(feet.add(start),feet.add(end),
                ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,mob));
        return hit.getLocation().subtract(feet);
    }

    private void thrust(boolean after) {
        Vec3 tip=clipped(up(FLOOR,.87),up(FLOOR,.87).add(forward.scale(3.5)));
        Vec3 end=up(tip,-.87);
        if(after) {
            double a=unit(1-t/6);
            Vec3 hilt=up(FLOOR,.87).add(forward.scale(.37));
            line(hilt,tip,.16,ICE,a);
            line(hilt,tip,.058,WHITE,a);
            for(int s=-1;s<=1;s+=2)
                line(tip,tip.add(side.scale(.19*s)).subtract(forward.scale(.55)),.08,ICE,a);
            burst(tip,.55,ICE,t);
            return;
        }
        boolean lock=t>=8;
        Vec3 width=side.scale(.45);
        mesh.quad(FLOOR.add(width),end.add(width),end.subtract(width),FLOOR.subtract(width),ink(ICE,lock?.18:.07));
        for(int s=-1;s<=1;s+=2) {
            Vec3 offset=width.scale(s);
            line(FLOOR.add(offset),end.add(offset),.053,ICE,lock?.97:.44);
            for(int i=0;i<3;i++) {
                Vec3 p=FLOOR.lerp(end,cycle(t*.055+i/3.));
                line(p,p.subtract(forward.scale(.24)).add(side.scale(.25*s)),.049,WHITE,lock?.84:.46);
            }
        }
        line(end.add(width),end.subtract(width),.051,WHITE,lock?.96:.32);
        Vec3 point=up(FLOOR,.87).add(forward.scale(.87));
        glint(point,.38-.22*unit(t/22),ICE,.94);
        if(lock) burst(FLOOR.add(side.scale(.36)),.46,ICE,t-8);
    }

    private void pounce(boolean after) {
        Vec3 p=mark.add(FLOOR);
        if(after) {
            burst(FLOOR,1.3,THORN,t);
            for(int i=-1;i<=1;i++) {
                Vec3 start=FLOOR.add(side.scale(.23*i));
                line(start.subtract(forward.scale(.52)),start.add(forward.scale(.82)),.084,THORN,1-t/9);
            }
            return;
        }
        clock(p,1.3,THORN,(t-10)/20,t>=10);
        double sink=unit((t-22)/8);
        for(int i=0;i<6;i++) {
            double a=i*TURN/6+(t<10?t*.1:1);
            Vec3 l=at(p,a-.115,1.17,.04), r=at(p,a+.115,1.17,.04);
            Vec3 tooth=at(p,a,.84,.04+.56*(1-sink));
            mesh.quad(l,r,tooth,tooth,ink(THORN,t>=10?.87:.3));
            line(at(p,a,1.16,.04),tooth,.032,WHITE,.68);
        }
        if(t>=22) for(int s=-1;s<=1;s+=2) {
            Vec3 start=side.scale(s*.24).add(0,.42,0);
            line(start,start.subtract(forward.scale(.83)).add(0,.11,0),.066,THORN,.66);
        }
    }

    private void rake(boolean after) {
        if(!after) { clock(FLOOR,1.5,THORN,t/16,true); return; }
        for(int i=-1;i<=1;i++) {
            Vec3 mid=forward.scale(.96).add(side.scale(i*.19));
            line(mid.add(0,.86,0),mid.add(forward.scale(.44)).add(0,.11,0),.067,THORN,1-t/6);
        }
    }

    private void shot(boolean after,int lock,int release,double range,int color) {
        Vec3 origin=new Vec3(0,1.1,0);
        Vec3 d=up(mark,.95).subtract(origin).normalize();
        if(after) { burst(origin.add(d.scale(.46)),.54,color,t); return; }
        Vec3 end=clipped(origin,origin.add(d.scale(range)));
        double f=unit(t/release);
        boolean fixed=t>=lock;
        int count=max(1,(int)ceil(end.distanceTo(origin)*1.8));
        for(int i=0;i<count;i++) {
            Vec3 a=origin.lerp(end,(double)i/count);
            Vec3 b=origin.lerp(end,(i+(fixed?1:.51))/count);
            line(a,b,fixed?.036:.021,color,fixed?.87:.48);
            if(fixed && i%3==0) line(a,a.lerp(b,.37),.05,WHITE,.8);
        }
        Vec3 muzzle=origin.add(d.scale(.83));
        glint(muzzle,.112+.17*f,color,.95);
        if(fixed) burst(muzzle,.35,color,t-lock);
        Vec3 y=d.cross(side).normalize();
        for(int i=0;i<4;i++) {
            double a=i*PI*.5+t*.16;
            Vec3 axis=side.scale(cos(a)).add(y.scale(sin(a)));
            Vec3 wing=muzzle.add(axis.scale(.59-.34*f)).subtract(d.scale(.22));
            line(wing,muzzle,.039,color,.8);
            line(muzzle.add(axis.scale(.11)),muzzle.add(axis.scale(.22)),.04,WHITE,.77);
        }
        glint(origin.lerp(end,cycle(t*.085)),.12,WHITE,.86);
    }

    private void silk(boolean after) {
        Vec3 start=new Vec3(0,.95,0), end=up(mark,.95);
        if(after) {
            if(mob.action()==3) burst(start,.7,SILK,t);
            else burst(end,.75,SILK,t);
            return;
        }
        glint(start,.23+.05*sin(t*.55),SILK,.84);
        if(t<8) {
            for(int i=0;i<4;i++) glint(at(start,i*PI*.5+t*.27,.48-.04*t,0),.135,SILK,.92);
            return;
        }
        // The straight white core is the cuttable line. Two fine strands wind around it.
        line(start,end,.091,SILK,.82);
        line(start,end,.033,WHITE,.95);
        for(int i=0;i<2;i++) {
            Vec3 prev=start;
            for(int j=1;j<=24;j++) {
                double u=j/24., angle=TURN*u*3-t*.48+i*PI, r=.098*sin(PI*u);
                Vec3 next=start.lerp(end,u).add(side.scale(r*cos(angle))).add(0,r*sin(angle),0);
                line(prev,next,.027,SILK,.83);
                prev=next;
            }
        }
        for(int j=0;j<4;j++) glint(start.lerp(end,cycle((t-8)*.051+j*.25)),.118,WHITE,.95);
        clock(mark.add(FLOOR),.82,SILK,(t-8)/32,true);
    }

    private void coat() {
        double age=mob.tickCount+(t-floor(t));
        double r=mob.getBbWidth()*.53+.13, h=mob.getBbHeight()*.58;
        for(int i=0;i<3;i++) {
            double a=i*TURN/3+age*.064;
            Vec3 center=at(Vec3.ZERO,a,r,h+.054*sin(age*.21+i));
            Vec3 top=up(center,.23), low=up(center,-.25);
            Vec3 l=at(center,a+PI/2,.16,0), b=at(center,a-PI/2,.16,0);
            mesh.quad(top,l,low,b,ink(SILK,.19));
            line(top,l,.028,SILK,.8);
            line(top,b,.028,SILK,.8);
            line(l,low,.028,SILK,.7);
            line(b,low,.028,SILK,.7);
            glint(center,.076,WHITE,.94);
        }
    }

    private void opening() {
        double r=switch(mob.kind()) {
            case GOLEM -> 1.95;
            case BEAST -> 1.82;
            case JAILER -> 1.3;
            default -> mob.getBbWidth()*.52+.26;
        };
        for(int i=0;i<3;i++) {
            double angle=i*TURN/3+t*.037;
            band(FLOOR,r-.07,r,angle-.54,1.08,OPEN,.64);
            glint(at(FLOOR,angle,r,.18+.062*sin(t*.34+i)),.118,OPEN,.91);
        }
        if(t<9) burst(up(FLOOR,.34),r,OPEN,t);
    }

    // The thrown shuttles land together. The server's break window is [16,56).
    private void web(boolean after) {
        Vec3[] pins=new Vec3[3];
        Vec3 center=Vec3.ZERO;
        for(int i=0;i<3;i++) {
            pins[i]=mob.anchor(i).subtract(feet);
            if(pins[i].lengthSqr()>32*32) return;
            center=center.add(pins[i]);
        }
        center=center.scale(1./3);
        if(after) { burst(up(center,.8),1.16,STAR,t); return; }
        double pull=unit((t-56)/16);
        int broken=mob.brokenMask();
        for(int i=0;i<3;i++) {
            Vec3 p=pins[i];
            if(t<i*4) continue;
            if((broken & 1<<i)!=0) {
                // Broken edges disappear entirely. A chevron points out through the gap.
                Vec3 out=p.subtract(center).normalize(), left=UP.cross(out);
                Vec3 tip=p.add(FLOOR).add(out.scale(.18+.14*sin(t*.3)));
                for(int s=-1;s<=1;s+=2)
                    line(tip,tip.subtract(out.scale(.51)).add(left.scale(s*.37)),.087,OPEN,.92);
                continue;
            }
            if(t<16) {
                Vec3 origin=side.scale((i-1)*.48).subtract(forward.scale(i==1?.36:.27))
                        .add(0,i==1?1.19:1.06,0);
                double u=(t-i*4)/(16-i*4);
                Vec3 shuttled=origin.lerp(up(p,.8),u).add(0,1.18*sin(PI*u),0);
                glint(shuttled,.28,STAR,.96);
                line(up(shuttled,-.37),up(shuttled,.37),.097,WHITE,.94);
                line(shuttled,shuttled.lerp(origin,.26),.079,STAR,.78);
                clock(p.add(FLOOR),.52,STAR,u,false);
            } else if(t<56) {
                spindle(p);
                if(t<23) burst(p.add(FLOOR),.73,STAR,t-16);
            } else glint(up(p.lerp(center,pull),.91),.27,WHITE,1);
        }
        if(t<16) return;
        for(int i=0;i<3;i++) {
            int j=(i+1)%3;
            if((broken & (1<<i | 1<<j))!=0) continue;
            Vec3 a=pins[i].lerp(center,pull), b=pins[j].lerp(center,pull);
            if(t<56) {
                Vec3 l=up(a,.92),r=up(b,.92);
                line(l,r,.04,0x8462d4,.74);
                line(up(a,.055),up(b,.055),.029,STAR,.51);
                for(int k=1;k<8;k++) {
                    Vec3 point=l.lerp(r,k/8.);
                    line(up(point,-.09),up(point,.09),.033,STAR,.43+.48*unit((t-40)/16));
                }
                continue;
            }
            // No fill inside the triangle. A single luminous ribbon spans the active height.
            Vec3 width=UP.cross(b.subtract(a)).normalize().scale(.2);
            Vec3 l=up(a,.92),r=up(b,.92);
            mesh.quad(up(a,.25),up(b,.25),up(b,1.6),up(a,1.6),ink(STAR,.25));
            mesh.quad(l.add(width),r.add(width),r.subtract(width),l.subtract(width),ink(STAR,.54));
            line(up(a,.25),up(b,.25),.064,STAR,.9);
            line(up(a,1.6),up(b,1.6),.064,STAR,.9);
            line(l,r,.19,0xba4eff,.93);
            line(l,r,.074,WHITE,1);
            glint(l.lerp(r,cycle(t*.12)),.173,WHITE,.86);
        }
    }

    private void spindle(Vec3 p) {
        clock(p.add(FLOOR),.56,STAR,(t-16)/40,true);
        Vec3 eye=up(p,.8);
        // Dark facets, an ivory spine, opposed arms and a suspended piercing needle.
        ForgeMesh.tube(mesh,up(p,.04),eye,.012,.19,5,0xff663ead);
        ForgeMesh.tube(mesh,eye,up(p,1.59),.19,.012,5,0xffdee2ff);
        for(int j=0;j<4;j++) {
            double a=t*.08+j*PI/2;
            Vec3 arm=at(eye,a,.4,0);
            line(arm,up(eye,.44),.065,STAR,.98);
            line(arm,up(eye,-.44),.065,STAR,.98);
            line(eye,arm,.081,WHITE,.96);
            glint(arm,.098,ICE,.92);
        }
        glint(up(p,1.57),.18+.044*cos(.47*t),STAR,.95);
    }

    // The high note carries downward arrows and the low note upward arrows,
    // so their counters remain distinct even without sound or color.
    private void toll(double r,double h,int rgb,double u,boolean ready) {
        clock(FLOOR,r,rgb,u,true);
        Vec3 level=new Vec3(0,h,0);
        mesh.ring(level,r,.051,rgb|0x9a000000);
        mesh.ring(level,.64+.26*unit(u),.059,rgb|0xee000000);
        int sign=h>1?-1:1;
        for(int i=0;i<8;i++) {
            double a=i*TURN/8;
            Vec3 head=at(level,a,r-.31,sign*(.044+.049*sin(t*.46)));
            line(at(level,a,.71,0),at(level,a,r-.15,0),.024,rgb,ready?.59:.27);
            for(int s=-1;s<=1;s+=2) {
                Vec3 tail=at(head,a+s*PI/2,.22,-.29*sign);
                line(head,tail,.063,ready?WHITE:rgb,.93);
            }
            if(ready) glint(at(level,a,r*(.78-.53*cycle(t*.13)),0),.12,rgb,.85);
        }
    }

    private void echo(Vec3 floor,double radius,double h,int color,double age) {
        if(age>=8) return;
        double fade=1-age/8;
        Vec3 p=up(floor,h-FLOOR.y);
        mesh.ring(p,radius,.1,ink(color,.88*fade));
        band(p,0,radius,0,TURN,color,.21*fade);
        for(int i=0;i<12;i++) {
            double a=i*TURN/12;
            line(at(p,a,.63,0),at(p,a,radius,0),.045,color,.57*fade);
        }
        burst(p,radius,color,age);
    }

    private void bell(boolean main,boolean after) {
        if(after) {
            if(main) echo(FLOOR,5,.45,GOLD,t);
            else band(FLOOR,2.5,5,0,TURN,STAR,.62*(1-t/8));
            return;
        }
        if(main) {
            if(t<26) toll(5,1.58,ICE,t/26,t>=16);
            else {
                echo(FLOOR,5,1.58,ICE,t-26);
                if(t>=29) toll(5,.45,GOLD,(t-29)/27,t>=48);
            }
        } else {
            boolean inner=t<30;
            double u=inner?t/30:(t-30)/26;
            double from=inner?0:2.5, to=inner?2.5:5;
            int color=inner?ICE:STAR;
            if(!inner) {
                band(FLOOR,0,2.5,0,TURN,ICE,.57*(1-(t-30)/6));
                band(FLOOR,2.5,2.57,0,TURN,OPEN,.95);
            }
            clock(FLOOR,to,color,u,true);
            band(FLOOR,from,to,0,TURN,color,.11+.13*u);
            for(int i=0;i<12;i++) {
                double a=i*TURN/12;
                band(FLOOR,from+.08,to-.17,a,.071,color,.48);
                double r=from+.12+(to-from-.3)*cycle(t*.083);
                glint(at(FLOOR,a,r,.083),.112,color,.87);
            }
        }
    }

    private void forge(boolean after) {
        Vec3 chest=new Vec3(0,1.18,0).add(Vec3.directionFromRotation(0,mob.getYRot()).scale(.61));
        if(after) {
            if(mob.progress()<1.999f) {
                line(chest,up(mark,.95),.126,GOLD,1-t/6);
                burst(up(mark,.74),1,FIRE,t);
            }
            return;
        }
        Vec3 p=mark.add(FLOOR);
        if(t<38) {
            boolean lock=t>=14;
            clock(p,2.5,FIRE,(t-14)/24,lock);
            band(p,.01,2.31,0,TURN,FIRE,lock?.15:.05);
            double a=lock?.56:t*.04;
            for(int i=0;i<8;i++) {
                double angle=a+i*TURN/8;
                Vec3 rim=at(p,angle,2.25,0);
                Vec3 inside=at(p,angle,1.73-.44*unit((t-14)/24),.02);
                for(int s=-1;s<=1;s+=2) line(at(rim,angle+s*PI/2,.22,0),inside,.071,GOLD,lock?.9:.36);
            }
            if(t>=31) {
                // Twin descending stamps inside the boundary, never two separate danger zones.
                double h=2.25*(1-pow((t-31)/7,2));
                for(int s=-1;s<=1;s+=2) {
                    Vec3 hand=p.add(side.scale(.54*s)).add(0,h,0);
                    mesh.box(hand.x,hand.y,hand.z,.72,.46,.72,ink(FIRE,.47));
                    mesh.ring(hand,.56,.075,ink(GOLD,.84));
                    for(int i=0;i<4;i++) {
                        Vec3 v=at(hand,i*PI/2,.37,0);
                        line(v,up(v,.75),.064,GOLD,.72);
                    }
                }
            }
            return;
        }
        if(t<42) {
            burst(p,2.5,FIRE,(t-38)*1.8);
            band(p,0,2.5,0,TURN,GOLD,(42-t)*.1);
            return;
        }
        // The second beat follows the marked player. Filled teeth are based solely
        // on credited steps, so reversing direction still lights the second one.
        boolean safe=mob.progress()>=1.999f;
        int color=safe?OPEN:GOLD;
        glint(chest,.21+.06*sin(.7*t),color,.92);
        line(chest,up(mark,.16),.036,color,safe?.32:.79);
        clock(p,.91,color,(t-42)/28,true);
        for(int s=-1;s<=1;s+=2) {
            boolean lit=s<0?mob.progress()>=1:safe;
            Vec3 center=p.subtract(forward.scale(.49)).add(side.scale(s*.223));
            Vec3 x=side.scale(.174), z=forward.scale(.241);
            Vec3 top=center.add(z), bottom=center.subtract(z);
            Vec3 l=center.add(x), r=center.subtract(x);
            mesh.quad(top,l,bottom,r,ink(lit?color:INK,.95));
            line(top,l,.048,color,1); line(top,r,.048,color,1);
            line(bottom,l,.048,color,1); line(bottom,r,.048,color,1);
            if(lit) glint(up(center,.08),.145,WHITE,.99);
        }
    }

    private void fan(boolean after) {
        double span=toRadians(100), start=atan2(forward.z,forward.x)-span/2;
        if(after) {
            double fade=1-t/8;
            band(up(FLOOR,.82),.78,4,start,span,FIRE,.27*fade);
            band(up(FLOOR,.82),3.75,4,start,span,GOLD,.96*fade);
            for(int i=0;i<=10;i++) {
                double a=start+i*span/10;
                Vec3 end=at(FLOOR,a,4,.82);
                line(at(FLOOR,a,3,.55),end,.062,FIRE,fade);
                glint(end,.17,WHITE,fade);
            }
            return;
        }
        boolean fixed=t>=12;
        band(FLOOR,0,4,start,span,FIRE,fixed?.21:.09);
        band(FLOOR,3.88,4,start,span,FIRE,fixed?.96:.53);
        band(FLOOR,3.75,3.83,start,span*unit((t-12)/20),WHITE,.94);
        for(int i=0;i<=6;i++) {
            double a=start+i*span/6;
            boolean edge=i==0 || i==6;
            line(FLOOR,at(FLOOR,a,4,0),edge?.077:.038,GOLD,edge?.98:.41);
            if(fixed) glint(at(FLOOR,a,1+2.86*cycle(t*.075),.14),.133,GOLD,.96);
        }
    }
}
