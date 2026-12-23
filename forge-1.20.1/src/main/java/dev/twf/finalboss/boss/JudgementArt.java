package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** A single, already connected strike. Both ends are the server's world-space contact points. */
final class JudgementArt {
    private static final Vec3 UP=new Vec3(0,1,0), X=new Vec3(1,0,0);
    private static final int INK=0x190d35, VIOLET=0x8540ef, WHITE=0xfff4ff;
    private JudgementArt() {}

    static void draw(KnightClient.Mesh m,Radiance g,Fx.Path hit,double age) {
        if(age<0 || age>=hit.duration()) return;
        Vec3 a=hit.from().subtract(g.eye), b=hit.to().subtract(g.eye);
        if(min(a.lengthSqr(),b.lengthSqr())>180*180) return;
        int color=hit.color()&0xffffff;
        boolean lethal=color==0xff3859;
        double t=age/hit.duration(), fade=min(1,(1-t)*2.6);
        Vec3 ray=b.subtract(a);
        double length=ray.length();
        Vec3 axis=length<.001?UP:ray.scale(1/length);
        Vec3 side=axis.cross(abs(axis.y)>.94?X:UP).normalize(), up=axis.cross(side);
        double split=lethal?max(0,(t-.16)/.84):0;
        double bind=1-pow(1-min(1,t*1.55),3);
        double light=fade*(1-split);
        g.star(a,lethal?1.13:.72,color,light);
        g.beam(a,b,lethal?.48:.17,lethal?VIOLET:color,.72*light);
        g.beam(a,b,lethal?.15:.043,color,light);

        // Every other link turns a quarter turn. A pulse runs down the taut chain after impact.
        int count=min(32,(int)ceil(length/.93));
        for(int i=0;i<count;i++) {
            double f=(i+.5)/count;
            Vec3 c=a.lerp(b,f);
            double arc=.43+.48*bind+i*PI/2;
            Vec3 across=side.scale(cos(arc)).add(up.scale(sin(arc)));
            double spark=max(0,1-abs(f-t*1.85)*6);
            double width=(.18-.075*bind)*min(length/count,1.4);
            link(m,g,c,axis.scale(.56*length/count),across.scale(width),spark>.54?WHITE:color,
                    light*(.54+.4*spark));
        }

        // The cuff closes around the strike axis. On execution its links break apart and
        // tumble outwards with a short streak in the same direction as the penetrating core.
        double radius=lethal?.54+split*(2.85-1.38*split):1.06-.62*bind;
        for(int i=0;i<10;i++) {
            double angle=i*PI/5+bind*.83;
            Vec3 normal=side.scale(cos(angle)).add(up.scale(sin(angle)));
            Vec3 tangent=axis.cross(normal);
            double drift=split*(.84+.62*sin(i*2.4));
            Vec3 c=b.add(normal.scale(radius)).add(axis.scale(.13*sin(2*angle)+drift))
                    .add(0,-.66*split*split,0);
            double spin=split*(4+cos(i*2.4));
            Vec3 along=tangent.scale(cos(spin)).add(axis.scale(sin(spin)));
            Vec3 across=normal.cross(along);
            link(m,g,c,along.scale(.36*min(1,radius)),across.scale(.118),color,fade);
            if(split>0) {
                Vec3 trail=c.subtract(normal.scale(.55*split)).subtract(axis.scale(.64*drift));
                g.beam(c,trail,.14,i%2==0?VIOLET:color,fade);
                g.star(c,.145,color,fade);
            }
        }
        if(lethal) {
            Vec3 start=b.subtract(axis.scale(min(3,length))), tip=b.add(axis.scale(1.65+split));
            if(b.lengthSqr()>2.25) m.beam(start,tip,.26,ink(fade));
            g.beam(start,tip,.38,color,light);
            g.beam(start,tip,.064,WHITE,light);
            g.star(tip,.6,color,light);
        }
        g.star(b,lethal?1.06:.4,color,light);
    }

    private static int ink(double light) { return ((int)(232*light)<<24)|INK; }

    private static void link(KnightClient.Mesh m,Radiance g,Vec3 c,Vec3 half,Vec3 width,int color,double light) {
        // Keep the player's own shackle away from the near plane.
        light*=min(1,max(0,(c.length()-.32)*1.85));
        if(light<.015) return;
        Vec3 a=c.subtract(half), b=c.add(half), left=c.add(width), right=c.subtract(width);
        int dark=ink(light);
        m.beam(a,left,.077,dark); m.beam(left,b,.077,dark);
        m.beam(b,right,.077,dark); m.beam(right,a,.077,dark);
        g.beam(a,left,.064,color,light); g.beam(left,b,.064,color,light);
        g.beam(b,right,.064,color,light); g.beam(right,a,.064,color,light);
    }
}
