package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Draw a personal echo from one server lock. Geometry stays relative to the viewer, including far from the tower. */
final class EchoVisions {
    private static final EchoPattern[] TYPES=EchoPattern.values();
    private static final int GOLD=0xffc350, IVORY=0xfff8d6, RED=0xff532a, ICE=0x76edff, VIOLET=0xba76ff;
    private static final int[] SIDES={-1,1};
    private final KnightClient.Mesh m;
    private final Radiance g;
    private final double time,opacity;
    private EchoVisions(KnightClient.Mesh m,Radiance g,double t,double opacity) {
        this.m=m;this.g=g;this.time=t;this.opacity=opacity;
    }

    static void draw(KnightClient.Mesh mesh,Radiance glow,int index,int tick,Vec3 center,float time,double opacity) {
        if (index<0 || index>=TYPES.length || center.lengthSqr()>96*96) return;
        new EchoVisions(mesh,glow,time,opacity).render(TYPES[index],tick,center);
    }

    private void edge(Vec3 a,Vec3 b,double width,int color) {
        m.beam(a,b,width*.54,((int)(219*opacity)<<24)|color);
        g.beam(a,b,width*1.72,color,.68*opacity);
    }
    private Vec3 direction(double angle) { return new Vec3(sin(angle),0,cos(angle)); }

    private void axe(Vec3 p,double size,double angle) {
        Vec3 d=direction(angle),right=direction(angle+PI/2);
        Vec3 head=p.add(d.scale(size*.34));
        edge(p.subtract(d.scale(size)),head,.135,GOLD);
        for(int s:SIDES) {
            Vec3 blade=head.add(right.scale(s*size*.74));
            Vec3 horn=blade.add(d.scale(size*.31));
            Vec3 back=blade.subtract(d.scale(size*.42)).add(right.scale(-s*size*.12));
            edge(head,blade,.265,RED);
            edge(horn,back,.092,IVORY);
            g.beam(head,back,.27,RED,opacity);
            g.star(horn,.19,GOLD,opacity);
        }
    }

    private void flame(Vec3 throat,double angle,double growth,boolean live) {
        Vec3 forward=direction(angle),side=direction(angle+PI/2);
        // Three branching throats. The luminous rims of the flame use the hit test's half angle.
        Vec3 end=throat.add(forward.scale(.87*growth));
        edge(throat,end,.37,RED);
        for(int s:SIDES) {
            Vec3 jaw=end.add(side.scale(s*.235)).add(0,.18,0);
            edge(throat.add(0,.12,0),jaw,.19,GOLD);
            edge(jaw,jaw.subtract(forward.scale(.24)).add(0,.34,0),.09,IVORY);
            g.star(jaw,.29,GOLD,opacity);
        }
        for(int strand=-3;strand<=3;strand++) {
            boolean rim=abs(strand)==3;
            Vec3 ray=direction(angle+toRadians(strand*4));
            Vec3 last=end;
            for(int i=1;i<=16;i++) {
                double f=i/16., r=18*f*growth;
                double pulse=.5+.5*cos(2.55*i-time*.92+strand*1.85);
                Vec3 p=throat.add(ray.scale(r)).add(0,.13*sin(time*.39+i+strand)+
                        pulse*(live?.6:.25)-.19,0);
                int rgb=rim?GOLD:strand==0?0xff8733:RED;
                double brightness=(rim?.78:live?.31+.24*pulse:.08+.19*pulse)*min(1,.31+f*1.65);
                g.beam(last,p,rim?.18:live?.64:.30,rgb,brightness*opacity);
                if (pulse>.79) {
                    Vec3 tip=p.subtract(ray.scale(.39)).add(0,(live?1.15:.41)*pulse,0);
                    g.beam(p,tip,.25,RED,brightness*opacity);
                    g.star(tip,live?.17:.095,GOLD,.5*opacity);
                }
                last=p;
            }
        }
    }

    private void render(EchoPattern pattern,int tick,Vec3 c) {
        int wave=EchoPattern.wave(tick), age=tick-EchoPattern.impact(wave);
        boolean turn=wave==1,warn=age<0;
        double growth=min(1,(tick-120*wave-4+(time-floor(time)))/10.);
        Vec3 hub=EchoEffects.crown(pattern,c,turn);
        int tint=EchoEffects.color(pattern);
        if (warn) g.star(hub,.38+.28*growth,tint,opacity);
        if (growth<=0) return;
        int heat=tick<pattern.lock(wave)?VIOLET:warn?GOLD:RED;
        for (var shape:pattern.shapes(wave,age)) {
            if (shape instanceof EchoPattern.Fan fan) {
                flame(hub,toRadians(fan.angle()),growth,!warn);
            } else if (shape instanceof EchoPattern.Ring ring) {
                if (ring.inner()>0) {
                    if (warn) axe(hub.add(0,-max(0,12+age)*.33,0),1.76,time*.16);
                    double r=warn?3+((tick-120)%16)*.5:ring.outer();
                    g.ring(c,ring.inner()*growth,.28,GOLD,opacity);
                    g.ring(c.add(0,.19,0),r*growth,.35,RED,opacity*.87);
                    for(int j=0;j<18;j++) {
                        Vec3 tooth=c.add(direction(j*PI/9+time*.03).scale(r*growth));
                        edge(tooth,tooth.add(0,warn?.27:.95,0),.11,GOLD);
                    }
                } else {
                    Vec3 head=c.add(0,min(4.,max(0,-age)/3.)+.19,0);
                    if (warn && pattern==EchoPattern.MINO) axe(head,1.9,time*.10);
                    else g.star(head,1.21,RED,opacity);
                    g.beam(head,c,.24,heat,opacity*.55);
                    g.ring(c,ring.outer()*growth,.24,heat,opacity);
                }
            } else if (shape instanceof EchoPattern.Lane lane) {
                Vec3 start=c.add(lane.x(),0,lane.z()),end=c.add(lane.toX(),0,lane.toZ());
                Vec3 a=hub.lerp(start,growth),b=hub.lerp(end,growth);
                if (warn && growth<1) g.beam(hub,a,.12,tint,.73*opacity);
                switch(pattern) {
                    case NAGA -> {
                        Vec3 crest=a.lerp(b,.5).add(0,.29+.13*cos(lane.x()*.7+time*.3),0);
                        edge(a,crest,warn?.15:.39,heat);
                        edge(crest,b,warn?.13:.35,GOLD);
                        g.star(crest,warn?.16:lane.r()*.72,GOLD,opacity);
                        if (!warn) g.disc(crest,lane.r(),RED,opacity);
                    }
                    case GHAST,YETI -> {
                        boolean ice=pattern==EchoPattern.YETI;
                        double height=ice?max(0,min(5.,-age*.42)):warn?1.07:.09;
                        Vec3 p=a.add(0,height+.08,0);
                        if (warn && !ice) g.beam(hub,p,.145,VIOLET,.69*opacity);
                        for(int j=0;j<4;j++) {
                            Vec3 rib=p.add(direction(j*PI/2+time*.12).scale(ice?.38:.21));
                            edge(p.add(0,ice?1.48:.51,0),rib,.18,tint);
                            edge(rib,p.add(0,ice?-.74:-.18,0),.115,IVORY);
                        }
                        g.beam(a,p,.21,tint,.48*opacity);
                        g.star(p,.54,tint,opacity);
                        g.ring(a,lane.r()*growth,.21,tint,opacity);
                    }
                    case PHANTOM -> {
                        if (warn) g.beam(a.add(0,.58,0),b.add(0,.58,0),.19,GOLD,.47*opacity);
                        axe((warn?a:b).add(0,.66,0),.92,time*(warn?.11:.72));
                    }
                    case LICH -> {
                        if (!warn) break;
                        Vec3 side=turn?new Vec3(3.5,0,0):new Vec3(0,0,3.5);
                        for(int i=-1;i<=1;i++) {
                            Vec3 off=side.scale(i*growth).add(0,.86,0);
                            Vec3 p=(i==0?a:b).add(off),q=(i==0?b:a).add(off);
                            int color=i==0?GOLD:VIOLET;
                            if (i==0) edge(p,q,.098,color);
                            else for(int j=0;j<18;j+=2) g.beam(p.lerp(q,j/18.),p.lerp(q,(j+1)/18.),.18,color,opacity);
                            Conjuration.draw(m,g,new Fx.Shape(Fx.Kind.ORB,p,null,color,.79),p,null,(float)time,opacity);
                        }
                    }
                    case QUEEN -> {
                        if (warn && (turn?lane.x():lane.z())> -8) break;
                        edge(a.add(0,.21,0),b.add(0,.21,0),warn?.23:.65,ICE);
                        int count=max(2,(int)(a.distanceTo(b)*1.2));
                        for(int j=0;j<=count;j++) {
                            Vec3 root=a.lerp(b,j/(double)count);
                            Vec3 tip=root.add(0,.86+.45*cos(j+time*.28),0);
                            edge(root,tip,.145,ICE);
                            g.star(tip,.17,IVORY,opacity);
                        }
                    }
                    default -> {}
                }
            }
        }
    }
}
