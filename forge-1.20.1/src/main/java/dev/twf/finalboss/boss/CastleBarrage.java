package dev.twf.finalboss.boss;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

import static dev.twf.finalboss.boss.PatternGeometry.*;
import static java.lang.Math.*;

/** A single authoritative direction and crown height per pin. Both sides expand the same salvo. */
final class CastleBarrage {
    private CastleBarrage() {}
    static final int LIFE=45;
    static final double OPEN=6, TURN=16;

    static java.util.Set<java.util.UUID> send(ApocalypseKnight boss, Vec3 muzzle, int wave, boolean thunder) {
        Vec3 c=boss.center();
        double reach=51, roof=c.y+22;
        for(int i=1;i<=4;i++) {
            Vec3 p=boss.site(i);
            reach=max(reach,distance(p,c)+14);
            roof=max(roof,p.y+13);
        }
        double angle=-PI*.55+wave*PI*.73;
        Vec3 horizon=c.add(radial(angle,reach)).add(0,roof-c.y,0);
        return boss.spears.fire(new Fx.Path(thunder?Fx.Cue.THUNDER_SWEEP:Fx.Cue.SWEEP,muzzle,horizon,thunder?0x64cbff:0x9e7aff,LIFE));
    }

    record Lance(Vec3 root,Vec3 end,double fired,double travel,double bow,boolean large,int tint) {
        Vec3 point(double u) { return root.lerp(end,u).add(0,bow*u*(1-u)*4,0); }
    }
    record Plan(Fx.Path cue,Vec3 c,double angle,int arms,List<Lance> lances) {
        Vec3 rail(int arm,double at) { return node(c,cue,angle,arms,arm,at); }
    }
    private static Vec3 node(Vec3 c,Fx.Path cue,double angle,int arms,int arm,double t) {
        double sweep=max(0,min(1,(t-OPEN)/TURN));
        double spin=angle+2*PI*(arm+sweep)/arms;
        double rise=cue.to().y-c.y;
        Vec3 p=c.add(radial(spin,13.5+3*sin(PI*sweep))).add(0,rise+2.6*sin(2*PI*sweep+arm),0);
        if(t>=OPEN) return p;
        double u=max(0,t/OPEN);
        return cue.from().lerp(p,u).add(0,3.5*sin(u*PI),0);
    }

    static Plan plan(Fx.Scene stage,Fx.Path cue) {
        Vec3 c=stage.sites().get(0), dir=cue.to().subtract(c);
        double angle=atan2(dir.z,dir.x);
        boolean thunder=cue.kind()==Fx.Cue.THUNDER_SWEEP;
        int arms=thunder?4:3, steps=thunder?11:10;
        List<Lance> rain=new ArrayList<>(arms*steps*2);
        for(int arm=0;arm<arms;arm++) for(int i=0;i<steps;i++) for(int band=0;band<2;band++) {
            double f=(i+band*.47)/steps;
            double start=OPEN+TURN*f;
            Vec3 root=node(c,cue,angle,arms,arm,start);
            double seed=(i+arm*steps)*2.399963;
            double a=angle+2*PI*(arm+f)/arms+.19+.093*sin(seed);
            Vec3 unit=radial(a,1);
            // Keep the inner arc beyond the corners even on the largest configured square.
            double inner=(stage.radius()+7.2)/max(abs(unit.x),abs(unit.z));
            // The southern relay is flush with the masonry deck now. Carry the inner arc
            // beyond its back edge so the shaft and its impact sparks clear the players.
            if((stage.occupied()&Fx.Scene.CASTLE_ROOF)!=0 && stage.sites().size()>5 && unit.z>.75) {
                double back=stage.sites().get(5).z-c.z+stage.radius(5);
                inner=max(inner,(back+7.2)/unit.z);
            }
            double r=band==0?inner+2.6*(1+cos(seed)):dir.horizontalDistance()+5*sin(seed);
            Vec3 dest=c.add(unit.scale(r)).add(0,band==0?.7+sin(seed)*1.7:-6+cos(seed)*3,0);
            // A projected line over a corner tower breaks above its cage. The entire arc
            // (not just the point of impact) must clear the roof and its players.
            for(int j=1;j<stage.sites().size() && j<=4;j++) {
                Vec3 site=stage.sites().get(j);
                if(segment(site,root,dest)<11.5 && dest.y<site.y+10)
                    dest=new Vec3(dest.x,site.y+10,dest.z);
            }
            boolean large=i%3==0 && band==0;
            int tint=large?0xc4abff:band==0?cue.color():thunder?0x8380ff:0x709dff;
            rain.add(new Lance(root,dest,start,(band==0?8.5+1.3*sin(seed):12+1.2*sin(seed))*.5,
                    band==0?1.8:3.7,large,tint));
        }
        return new Plan(cue,c,angle,arms,List.copyOf(rain));
    }
}
