package dev.twf.finalboss.boss;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Dimension-wide afterimages. Reads only loaded heightmaps. No particles, collision, or chunk tickets. */
final class ForestStorm {
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final int WHITE=0xfff7ff, ICE=0x7befff, BLUE=0x4f62ff, FIRE=0xff582b, AMBER=0xffc348;
    private final Radiance g;
    private final EchoFront front;
    private final EchoPattern pattern;
    private final int hue;
    private final double t, brightness;
    private final int wave;

    private ForestStorm(Radiance g,EchoNetwork.Frame frame,double clock) {
        this.g=g;
        front=frame.front();
        pattern=frame.pattern();
        hue=front.tint(pattern);
        wave=EchoPattern.wave((int)clock);
        t=clock-wave*120;
        brightness=smooth(clock/9)*smooth((EchoPattern.END-clock)/9)*(front.finalPhase()?.94:.82);
    }

    private static double sat(double x) { return min(1,max(0,x)); }
    private static double smooth(double x) { x=sat(x);return x*x*(3-2*x); }
    private static Vec3 dir(double a) { return new Vec3(cos(a),0,sin(a)); }
    static void draw(Radiance g,EchoNetwork.Frame frame,float clock,float partial) {
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null) return;
        var storm=new ForestStorm(g,frame,clock);
        Vec3 from=frame.rift()==null?storm.front.muzzle():
                mc.player.getEyePosition(partial).add(frame.rift().scale(EchoThrows.DEPTH));
        if(from.distanceToSqr(g.eye)<80*80) storm.open(from.subtract(g.eye));
        // The server pose defines the same lattice even for viewers thousands of blocks apart.
        // Only the drawing window follows the camera. A remote change of position cannot drag a strike.
        int x=(int)floor(g.eye.x/EchoFront.STEP), z=(int)floor(g.eye.z/EchoFront.STEP);
        int r=EchoFront.RADIUS;
        for(int i=-r;i<=r;i++) for(int j=-r;j<=r;j++)
            storm.cell(storm.front.cell(x+i,z+j,storm.wave));
    }

    private void open(Vec3 socket) {
        double u=t/(wave==0?17:10);
        if(u>=1.6) return;
        Vec3 top=socket.add(0,47,0);
        int rays=front.finalPhase()?6:4;
        for(int i=0;i<rays;i++) {
            double az=2*PI*i/rays+toRadians(front.yaw());
            Vec3 last=socket;
            for(int step=1;step<=15;step++) {
                double p=step/15.*sat(u);
                Vec3 pt=socket.lerp(top,p).add(dir(az+p*1.6).scale(2.6*sin(PI*p)+32*pow(p,3)));
                double power=brightness*smooth((1.6-u)/.88)*(.15+.64*sin(p*PI));
                g.beam(last,pt,.32+p*.49,hue,power);
                if(step==15) g.star(pt,p*2,hue,power);
                last=pt;
            }
        }
    }

    private void cell(EchoFront.Cell cell) {
        double x=cell.x()+.5-g.eye.x,z=cell.z()+.5-g.eye.z;
        double d2=x*x+z*z;
        if(d2<32*32 || d2>147*147 || x*g.look.x+z*g.look.z< -28) return;
        if(!front.finalPhase() && cell.variant()%4==0) return;
        double dist=sqrt(d2);
        double light=brightness*smooth((dist-32)/20)*smooth((147-dist)/52);
        // Leave the castle and all six decks to the real attack. All secondary weapons travel
        // high overhead until their last approach to the treetops.
        double radius=hypot(cell.x()-front.muzzle().x,cell.z()-front.muzzle().z);
        if(radius<53) return;
        double elapsed=t-(wave==0?12:3)-cell.delay()*(wave==0?1:.46);
        if(elapsed<0) return;
        double period=wave==0?(front.finalPhase()?35:40):30;
        int cycle=(int)(elapsed/period);
        double age=elapsed/period-cycle;
        light*=smooth((1-age)/.15)*smooth((wave==0?120-t:58-t)/8);
        if(light<.012) return;
        var level=Minecraft.getInstance().level;
        var chunk=level.getChunkSource().getChunkNow(cell.x()>>4,cell.z()>>4);
        if(chunk==null) return;
        int height=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,cell.x()&15,cell.z()&15)+1;
        if(height<=level.getMinBuildHeight()) return;
        Vec3 ground=new Vec3(x,height-g.eye.y+.4,z);
        double angle=cell.angle()+cycle*.83;
        // The castle rises well above the canopy. Start the inner rows above the battlements
        // and taper down to forest level by distance from the caster, never from the camera.
        double rise=42+cell.variant()%20;
        rise+=smooth((110-radius)/25)*max(0,front.muzzle().y-height-6);
        Vec3 roof=ground.subtract(dir(angle).scale(10+cell.variant()%11)).add(0,rise,0);
        if(ground.dot(g.look)<-19 && roof.dot(g.look)<-19) return;
        // A descending crack links each weapon back to the breach, then sheds it at the lower tip.
        Vec3 tip=roof.add(0,21,0).subtract(dir(angle).scale(14));
        double charge=sat(age/.13), glow=light*smooth((.49-age)/.24);
        if(glow>.005) {
            Vec3 last=tip;
            for(int i=1;i<=6;i++) {
                double f=charge*i/6.;
                Vec3 p=tip.lerp(roof,f).add(dir(angle+PI*.5).scale(1.6*sin(f*PI)*sin(i*29.13)));
                g.beam(last,p,.67,hue,glow*.68);
                g.beam(last,p,.137,WHITE,glow*.72);
                last=p;
            }
            g.star(last,1.75+2.3*charge,hue,glow);
            g.disc(last,5.5,hue,glow*.38);
        }
        if(charge<1) return;
        double u=(age-.13)/.87;
        double focus=sat((.9995-ground.normalize().dot(g.look))*50);
        light*=.48+.52*focus;
        switch(pattern) {
            case NAGA, LICH, MINO, PHANTOM -> EchoArmory.draw(g,pattern,roof,ground,u,angle,light,cell.variant());
            case HYDRA -> hydra(roof,ground,u,angle,light);
            case GHAST -> tears(roof,ground,u,angle,light);
            case YETI -> avalanche(roof,ground,u,angle,light);
            case QUEEN -> queen(roof,ground,u,angle,light);
        }
        if(u>.72) flare(ground,angle,(u-.72)/.28,light);
    }

    private void flare(Vec3 base,double angle,double age,double alpha) {
        double fade=alpha*(1-age);
        g.star(base.add(0,1.7,0),6+age*6,hue,fade);
        g.disc(base,15,hue,.46*fade);
        for(int j=0;j<9;j++) {
            Vec3 jet=base.add(dir(angle+j*2.39996).scale((4+j*.71)*sqrt(age)))
                    .add(0,(6+2*(j%5))*sin(2.22*age),0);
            g.beam(base.lerp(jet,age),jet,1.19,hue,fade);
            g.disc(jet,1.46,j%3==1?WHITE:hue,fade*.88);
        }
    }

    private void hydra(Vec3 a,Vec3 b,double age,double angle,double alpha) {
        // Three lengths of writhing flame share one throat. Only the wake persists after impact.
        for(int j=-1;j<=1;j++) {
            Vec3 spread=dir(angle+PI*.5);
            Vec3 end=b.add(spread.scale(10.8*j));
            double head=sat(age/.72), tail=sat((age-.51)/.49);
            Vec3 last=null;
            for(int i=0;i<=15;i++) {
                double f=tail+(head-tail)*i/15.;
                Vec3 p=a.lerp(end,f).add(spread.scale((j*5.3+2.3*sin(f*11-age*10+j))*sin(PI*f)));
                double heat=alpha*(.3+.7*i/15.);
                if(last!=null) {
                    g.beam(last,p,2.24+1.04*sin(f*18-age*25),FIRE,heat*.92);
                    g.beam(last,p,.69,AMBER,heat);
                    if(i%3==0) {
                        Vec3 lick=p.add(spread.scale(2.15*cos(i+j+age*8))).add(0,4,0);
                        g.beam(p,lick,.89,FIRE,heat*.94);
                        g.disc(p,3.21,FIRE,heat*.43);
                    }
                }
                last=p;
            }
            g.star(last,3,AMBER,alpha);
            if(age>.72) g.disc(end,7.3,FIRE,alpha);
        }
    }

    private void tears(Vec3 a,Vec3 b,double age,double angle,double alpha) {
        Vec3 p=a.lerp(b,sat(age/.72)*sat(age/.72));
        g.disc(p,6.6,hue,alpha);
        g.star(p,3.8,0xff7b56,alpha);
        for(int j=0;j<7;j++) {
            Vec3 offset=dir(angle+j*2*PI/7);
            Vec3 tear=p.add(offset.scale(2.9*sin(PI*sat(age/.72))));
            if(age<.72) {
                Vec3 last=tear;
                for(int i=1;i<=5;i++) {
                    double u=i/5., f=sat(age/.72-u*.41);
                    Vec3 next=a.lerp(b,f*f).add(offset.scale(4.1*sin(PI*f)*(1+.35*cos(i+age*14+j))));
                    g.beam(last,next,1.16-.7*u,j%2==0?0xa978ff:hue,alpha*(1-u*.84));
                    last=next;
                }
            } else {
                double u=(age-.72)/.28;
                tear=p.add(offset.scale(u*13)).add(0,8*sin(u*PI),0);
                g.beam(p.lerp(tear,.48),tear,.61,hue,alpha);
            }
            g.disc(tear,1.84,0xffb59a,alpha);
        }
    }

    private void avalanche(Vec3 a,Vec3 b,double age,double angle,double alpha) {
        for(int i=-2;i<=2;i++) {
            double u=sat((age-.042*abs(i))/(.72-.042*abs(i)));
            Vec3 arm=dir(angle).scale(i*5.7);
            Vec3 p=a.lerp(b,u*u).add(arm.scale(smooth(u*2)));
            Vec3 back=a.lerp(b,sat(u-.4)*sat(u-.4)).add(arm.scale(smooth(u*2)));
            double size=2.15-.43*abs(i);
            g.beam(back,p,size*.92,BLUE,alpha*.72);
            for(int j=0;j<4;j++) {
                Vec3 edge=p.add(dir(angle+j*PI/2).scale(size)).add(0,size*3.12,0);
                g.beam(p,edge,.57,ICE,alpha);
                g.beam(edge,p.add(0,size*5.2,0),.54,j%2==0?WHITE:BLUE,alpha);
            }
            g.disc(p,size*1.72,ICE,alpha);
            g.star(p.add(0,size*3,0),size*1.38,WHITE,alpha*.91);
        }
    }

    private void queen(Vec3 a,Vec3 b,double age,double angle,double alpha) {
        Vec3 center=a.lerp(b,.33*smooth(age/.64));
        Vec3 side=dir(angle+PI/2);
        double size=(6+sin(age*5.8))*smooth(age*6);
        for(int i=0;i<6;i++) {
            double spin=angle+i*PI/3+age*1.42;
            Vec3 spoke=side.scale(cos(spin)).add(UP.scale(sin(spin)));
            Vec3 tip=center.add(spoke.scale(size));
            g.beam(center,tip,.53,ICE,alpha);
            g.star(tip,1.1,WHITE,.81*alpha);
            for(int s=-1;s<=1;s+=2) {
                Vec3 rib=side.scale(cos(spin+s*.93)).add(UP.scale(sin(spin+s*.93)));
                Vec3 base=center.lerp(tip,.56);
                g.beam(base,base.add(rib.scale(size*.36)),.38,ICE,alpha);
            }
        }
        Vec3 across=dir(angle);
        for(int i=-3;i<=3;i++) {
            Vec3 last=center;
            double lead=sat((age-.14)/.58);
            for(int j=1;j<=9;j++) {
                double f=lead*j/9.;
                Vec3 p=center.lerp(b,f).add(side.scale(i*f*4.7))
                        .add(across.scale(sin(f*7+age*6+i*.34)*7*sin(PI*f)));
                g.beam(last,p,1.12,i%2==0?ICE:BLUE,alpha*(.22+.57*f));
                last=p;
            }
            if(age>.72) g.beam(last,last.add(0,10*sqrt((age-.72)/.28),0),1.3,ICE,alpha*.81);
            if(lead>0) g.star(last,2.09,ICE,alpha*.92);
        }
    }
}
