package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

import static dev.twf.finalboss.boss.CastleBarrage.*;
import static java.lang.Math.*;

/** Shared outer spears retain a visible core even with distant decoration disabled. Reserve the white target line for the real pin. */
final class CastleRain {
    private CastleRain() {}
    private static final int FROST=0xd2f4ff, LILAC=0xc1a3ff;
    private static double sat(double x) { return max(0,min(1,x)); }

    static void draw(Radiance g,Plan plan,double age) {
        Vec3 c=plan.c().subtract(g.eye);
        if (age<0 || c.lengthSqr()>144*144) return;
        int hue=plan.cue().color();
        boolean full=KnightVisuals.CASTLE.get();
        if(age<OPEN+TURN+7) {
            double end=min(OPEN+TURN,age), first=max(0,age-7);
            for(int arm=0;arm<plan.arms();arm++) {
                Vec3 tip=plan.rail(arm,end).subtract(g.eye),last=tip;
                double power=.76*sat((OPEN+TURN+7-age)/7)*sat(age/4);
                for(int j=1;j<=15;j++) {
                    double f=j/15.;
                    Vec3 a=plan.rail(arm,end-(end-first)*f).subtract(g.eye);
                    g.beam(last,a,.55-.37*f,hue,power*(1-f*f));
                    g.beam(last,a,.099,FROST,power*(1-f));
                    last=a;
                }
                g.star(tip,1.58,hue,.94*power);
                g.disc(tip,2.7,LILAC,.48*power);
                if (age>OPEN && age<OPEN+TURN) {
                    Vec3 n=tip.subtract(c).multiply(1,0,1).normalize();
                    Vec3 cross=new Vec3(n.z,0,-n.x);
                    for(int s=-1;s<=1;s+=2) {
                        Vec3 wing=tip.add(cross.scale(s*1.12)).add(0,1.32,0);
                        g.beam(wing,tip.add(0,-1.28,0),.22,hue,power);
                        g.beam(wing,tip.add(0,.66,0),.12,FROST,.72*power);
                    }
                }
            }
        }
        for(var lance:plan.lances()) {
            double elapsed=age-lance.fired(), hit=elapsed-lance.travel();
            if(elapsed<0 || hit>=8) continue;
            Vec3 head=lance.point(min(1,elapsed/lance.travel())).subtract(g.eye);
            if(head.dot(g.look)<-13) continue;
            // Suppress background glare behind whatever the player is actually aiming at.
            double visibility=.5+.5*sat((.998-head.normalize().dot(g.look))*24);
            double scale=lance.large()?1.46:1;
            if(hit<2.8) trail(g,lance,head,elapsed,scale,visibility*sat(1-hit/2.8));
            if(full && hit>=0) impact(g,head,lance,hit,scale,visibility);
        }
    }

    private static void trail(Radiance g,Lance l,Vec3 tip,double age,double scale,double light) {
        double u=min(1,age/l.travel());
        Vec3 axis=tip.subtract(l.point(max(0,u-.03)).subtract(g.eye)).normalize();
        if(axis.lengthSqr()<.1) return;
        Vec3 side=axis.cross(tip).normalize();
        if(side.lengthSqr()<.1) side=g.left;
        double reach=min(4.6*scale,age*3.1);
        Vec3 base=tip.subtract(axis.scale(reach)), shoulder=tip.lerp(base,.41);
        double power=light*sat(age*1.6);
        for(int s=-1;s<=1;s+=2) {
            Vec3 blade=shoulder.add(side.scale(s*.32*scale));
            g.beam(tip,blade,.20*scale,FROST,.9*power);
            g.beam(blade,shoulder.lerp(base,.4),.18*scale,l.tint(),.85*power);
        }
        g.beam(tip,base,.43*scale,l.tint(),.61*power);
        g.beam(tip,base,.111*scale,FROST,.97*power);
        g.disc(tip,1.02*scale,l.tint(),.78*power);
        if(!KnightVisuals.CASTLE.get()) return;
        double width=.24*scale;
        for(int i=0;i<5;i++) {
            double v=(i+1)/5.;
            Vec3 p=l.point(max(0,u-v*min(u,5.8/l.travel()))).subtract(g.eye).subtract(axis.scale(reach*(1-v*v)));
            g.stroke(base,p,side.scale(width*(1.2-v)),side.scale(width*(1-v)),
                    l.tint(),l.tint(),power*(1.2-v),power*(1-v));
            g.beam(base,p,.64*scale*(1-v*.86),l.tint(),.45*power*(1-v));
            base=p;
        }
    }

    private static void impact(Radiance g,Vec3 hit,Lance l,double t,double scale,double light) {
        double u=t/8, fade=light*(1-u)*(1-u);
        g.star(hit,scale*(1.15+1.6*u),l.tint(),.93*fade);
        Vec3 drift=l.end().subtract(l.root()).multiply(1,0,1).normalize();
        Vec3 normal=new Vec3(-drift.z,0,drift.x);
        for(int i=-1;i<=1;i++) {
            Vec3 tip=hit.add(normal.scale(i*scale*1.55*sqrt(u))).add(drift.scale(2.7*u))
                    .add(0,scale*(i==0?6.7:3.9)*sin(PI*u*.85),0);
            g.beam(hit.lerp(tip,u),tip,scale*.42,l.tint(),fade);
            g.disc(tip,scale*.6,i==0?FROST:l.tint(),fade);
        }
    }
}
