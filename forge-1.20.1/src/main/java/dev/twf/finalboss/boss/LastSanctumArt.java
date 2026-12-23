package dev.twf.finalboss.boss;

import java.util.ArrayList;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** The last ward is rebuilt from the rider's chest and the same clock as the live auroras. */
final class LastSanctumArt {
    private static final int ICE=0x62dfff, VIOLET=0xc180ff, WHITE=0xecffff;
    private static final int[] LIGHT={ICE,0xf175d5,0xffb641,VIOLET,0xff7540};
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final double TAU=2*PI;
    private static final Vec3[] SHELL;
    private static final int[][] EDGES;

    // Truncate the icosahedron at one third of each edge. The 12 pentagons lock the
    // 20 hexagonal panes together without poles, duplicate seams or a texture atlas.
    static {
        double phi=(1+sqrt(5))*.5;
        var ico=new ArrayList<Vec3>();
        for(int i=-1;i<=1;i+=2) for(int j=-1;j<=1;j+=2) {
            ico.add(new Vec3(0,i,j*phi));
            ico.add(new Vec3(i,j*phi,0));
            ico.add(new Vec3(j*phi,0,i));
        }
        var shell=new ArrayList<Vec3>();
        for(Vec3 a:ico) for(Vec3 b:ico)
            if(abs(a.distanceToSqr(b)-4)<1e-6) shell.add(a.lerp(b,1./3).normalize());
        SHELL=shell.toArray(Vec3[]::new);
        var edges=new ArrayList<int[]>();
        for(int i=0;i<SHELL.length;i++) for(int j=0;j<i;j++)
            if(SHELL[i].distanceToSqr(SHELL[j])<.18) edges.add(new int[]{i,j});
        EDGES=edges.toArray(int[][]::new);
    }
    private LastSanctumArt() {}

    private static double unit(double u) { return max(0,min(1,u)); }
    private static Vec3 spoke(Vec3 c,double a,double r,double y) {
        return c.add(cos(a)*r,y,sin(a)*r);
    }

    static void draw(KnightClient.Mesh m,Radiance g,Vec3 chest,Vec3 eye,double age,double opacity) {
        if(opacity<.01 || age>=600) return;
        Vec3 c=chest.subtract(eye);
        double d=c.length();
        int stage=age>=400?4:min(3,max(0,(int)(age/80)));
        int hue=LIGHT[stage];
        double beat=age-LastChorus.at((int)age).start();
        double shock=age<0?0:pow(unit(1-beat/14),2);
        double charge=unit((age-540)/60);
        double eclipse=unit((age-395)/13);
        double build=unit((age+40)/14);
        double breath=.5+.5*cos(age*.13+TAU*charge*charge);
        double r=(age<0?2.9+.8*unit((age+23)/23):3.7+.56*unit(age/5))+.10*breath+.24*shock+.5*eclipse-.8*charge*charge;
        double power=opacity*(.82+.12*breath+.12*shock+.12*charge);
        if(d<123 && c.dot(g.look)>-6) {
            double alpha=power*build*(.24+.76*unit((d-r+.25)/2.5))*unit((123-d)/35);
            shell(g,c,r,age,hue,alpha);
            if(d<78) {
                double spin=age*.045+max(0,age-400)*.034+charge*charge*TAU*.34;
                orbit(g,c,r+.54,spin,.34,hue,alpha);
                orbit(g,c,r+.25,-spin,-.36,hue==ICE?VIOLET:ICE,alpha*.77);
            }
            if(age>=0) {
                Vec3 foot=c.add(0,-1.91,0);
                double rim=sqrt(r*r-1.91*1.91);
                g.pool(foot,rim*1.5,hue,.46*alpha);
                g.ring(foot,rim,.29,hue,.83*alpha);
                g.ring(foot,rim*.91,.10,WHITE,.65*alpha);
            }
        }
        if(age<0) return;
        double grow=unit(age/14);
        Vec3 top=c.add(0,2.25+grow*(14.5-8*charge*charge+.46*sin(age*.11)),0);
        // With a pilot near the crown, keep the thin lethal edges legible.
        // Only the ornamental spire changes. The shield and blades keep full contrast.
        double clear=.19+.81*unit((top.length()-15)/20);
        LastEclipseArt.draw(m,g,c,top,age,stage,hue,opacity*(.45+.55*clear));
        power*=clear;
        Vec3 sky=c.add(0,3.4+unit(age/9)*150*(1-eclipse),0).lerp(top,eclipse);
        Vec3 throat=c.add(0,1.67,0);
        double w=.6+.9*shock+.27*eclipse+.35*charge+min(1,d/170);
        // The lance of light never crosses the rider's face.
        g.beam(throat,sky,w*4.4,hue,.27*power);
        g.beam(throat,sky,w*1.2,hue,.78*power);
        g.beam(throat,sky,w*.46,WHITE,.88*power);
        if(grow<.03 || d>420) return;
        double radius=grow*(8.1+2*eclipse-4.3*charge*charge+shock+.31*breath);
        if(d<122 && top.dot(g.look)>-16) {
            for(int side=-1;side<=1;side+=2) {
                Vec3 prev=throat;
                for(int j=1;j<=21;j++) {
                    double u=j/21.;
                    Vec3 p=spoke(throat.lerp(top,u),age*.077+u*4.5+(side>0?PI:0),
                            radius*(.54*sin(PI*u)+.4*u),0);
                    g.beam(prev,p,.23,side>0?VIOLET:ICE,.62*power);
                    prev=p;
                }
            }
        }
        if(top.dot(g.look)>-24) crown(m,g,top,radius,age,hue,power,charge);
    }

    private static void shell(Radiance g,Vec3 c,double r,double age,int hue,double alpha) {
        Vec3[] v=new Vec3[SHELL.length];
        float tilt=(float)(.33+.17*sin(age*.03)), turn=(float)(age*.018);
        for(int i=0;i<v.length;i++) v[i]=SHELL[i].xRot(tilt).yRot(turn).scale(r);
        double sweep=(age+40)%41/41*2.8-1.4;
        for(int[] edge:EDGES) {
            Vec3 a=v[edge[0]], b=v[edge[1]], n=a.add(b).normalize();
            Vec3 mid=c.add(a.lerp(b,.5));
            if(mid.dot(g.look)<-.9) continue;
            // Fresnel rim, nearly clear centre. Darkening nearby panels keeps the
            // shell transparent to a player flying through it.
            double rim=1-min(1,abs(n.dot(mid.normalize())));
            double scan=unit(1-abs(n.y-sweep)*4);
            double light=alpha*(.063+.76*rim*rim+.28*scan)*unit((mid.length()-.45)/1.7);
            Vec3 cross=b.subtract(a).cross(n).scale(.41);
            a=c.add(a);
            b=c.add(b);
            g.stroke(a,b,cross,cross,hue,hue,.31*light,.31*light);
            g.beam(a,b,.117,scan>.65?WHITE:hue,light);
        }
    }

    private static void orbit(Radiance g,Vec3 c,double r,double phase,double slope,int hue,double power) {
        for(int arm=0;arm<3;arm++) {
            double angle=phase+arm*TAU/3;
            Vec3 a=spoke(c,angle,r,r*slope*sin(angle));
            g.star(a,.37,hue,power);
            for(int j=1;j<=13;j++) {
                double u=j/13.;
                double t=angle-copySign(1.84*u,slope);
                Vec3 b=spoke(c,t,r,r*slope*sin(t));
                g.beam(a,b,.056+.19*(1-u),hue,power*(.84-.69*u));
                a=b;
            }
        }
    }

    private static void crown(KnightClient.Mesh m,Radiance g,Vec3 c,double r,double age,
                              int hue,double power,double charge) {
        g.star(c,r*.32,hue,power);
        double alpha=power*unit((c.length()-3)/9);
        if(alpha<.01) return;
        double turn=age*.018;
        for(int i=0;i<12;i++) {
            double t=turn+TAU*i/12;
            boolean major=(i&1)==0;
            int tint=major?hue:hue==VIOLET?ICE:VIOLET;
            double lift=major?.79:.39;
            double pulse=1+.13*sin(i*PI/3+age*.15)+charge*.43;
            Vec3 base=spoke(c,t,r*.72,-r*.16);
            Vec3 left=spoke(c,t-.099,r,.1*r), right=spoke(c,t+.099,r,.1*r);
            Vec3 tip=spoke(c,t,r*1.14,r*lift*pulse);
            Vec3 next=spoke(c,t+TAU/12,r*.72,-r*.16);
            Vec3 root=spoke(c,t,r*.38,0);
            // The six longer rays carry the tower stones up into the crown.
            if(major && base.dot(g.look)>0) {
                Vec3 n=new Vec3(cos(t),0,sin(t));
                double s=r*.118, light=alpha*unit((base.length()-5)/10);
                TowerMasonry.brick(m,base,UP.cross(n).scale(s),UP.scale(s*.87),n.scale(s*.47),i/2,tint,light);
            }
            // Faceted dark tips provide contrast against the additive light column.
            if(tip.dot(g.look)>0 && tip.length()>3)
                m.quad(base,left,tip,right,((int)(alpha*164)<<24)|(major?0x5331b8:0x2051ab));
            g.beam(base,next,.20,tint,.87*alpha);
            g.beam(root,base,.21,tint,.72*alpha);
            g.beam(base,tip,.33,tint,.99*alpha);
            g.beam(left,tip,.18,WHITE,.68*alpha);
            g.beam(right,tip,.18,tint,.95*alpha);
            g.beam(right,spoke(c,t+TAU/12-.099,r,.1*r),.19,tint,.74*alpha);
            if(major && age<400) {
                g.star(tip,.89,tint,alpha);
            }
        }
    }
}
