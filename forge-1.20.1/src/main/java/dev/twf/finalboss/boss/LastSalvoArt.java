package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import static java.lang.Math.*;

/** One crown and a clock describe the entire barrage. Draw only visible
 * crystals, using the same two endpoints the server swept this tick. */
final class LastSalvoArt {
    private static final int[] FACE={0x50dfff,0xc383ff,0xffc34c,0xff5c36};
    private static final int[] SHADE={0x2548aa,0x50269d,0xb14b18,0x981b42};
    private static final int[] TAIL={0x305bff,0x7436ff,0xff6324,0xef2269};
    private static final int[] HOT={0xc5ffff,0xffd9ff,0xfff3bd,0xffd782};
    private LastSalvoArt() {}
    private static double unit(double x) { return max(0,min(1,x)); }

    static void draw(KnightClient.Mesh m,Radiance g,Vec3 crown,Vec3 eye,double age,double opacity,Fx.Frame frame) {
        int tick=(int)ceil(age);
        if(tick<0 || tick>=LastSky.END || opacity<=0) return;
        double partial=1+age-tick;
        Vec3 offset=crown.subtract(eye);
        AABB bounds=null;
        for(var s:frame.shapes()) if(s.kind()==Fx.Kind.LAST_FIELD) {
            bounds=new AABB(s.a(),s.b()).move(crown.reverse());
            break;
        }
        if(bounds==null) return;
        if(g.gpu!=null && g.gpu.salvo(offset,bounds,tick,partial,opacity)) return;
        LastSalvo.visit(tick,bounds,(before,now,kind,alpha)->{
            if(alpha*opacity<.015) return;
            double dx=now.x-before.x,dy=now.y-before.y,dz=now.z-before.z;
            Vec3 head=offset.add(before.x+partial*dx,before.y+partial*dy,before.z+partial*dz);
            // Fade only by distance from the observer, never from the tower.
            if(head.lengthSqr()>182*182 || !visible(g,head,4)) return;
            alpha*=unit((182-head.length())/52);
            // Limit the wake to a short flame, even at maximum tangential speed.
            double lag=min(1.92,3.15/sqrt(max(.0001,dx*dx+dy*dy+dz*dz)));
            // The diverging streams share a single bright focus. Keep the
            // opaque facets there but reduce their additive contribution.
            double glow=.24+.76*unit(head.distanceToSqr(offset)/36);
            if(age>=576 && head.lengthSqr()>36) {
                // Preserve all near-player shots. Lower the overlapping
                // additive wakes behind the failing breastplate only.
                double weight=unit((age-576)/7)*unit((196-head.distanceToSqr(offset))/136);
                glow*=1-.96*weight;
                alpha*=1-.72*weight;
            }
            crystal(m,g,head.add(-dx*lag,-dy*lag,-dz*lag),head,kind,opacity*alpha,false,glow);
        });
    }

    /** Peripheral pursuit volleys are sparser and faster. Give them a larger
     * silhouette, reinforced with two fins and a tapered exhaust. */
    static void dart(KnightClient.Mesh m,Radiance g,Vec3 from,Vec3 to,int kind,double opacity) {
        if(opacity>.01 && visible(g,to,10)) crystal(m,g,from,to,kind,opacity,true,1);
    }

    private static boolean visible(Radiance g,Vec3 p,double extra) {
        double z=p.dot(g.look);
        return z>.14 && abs(p.dot(g.up))<1.52*z+extra && abs(p.dot(g.left))<3.5*z+extra;
    }

    private static void crystal(KnightClient.Mesh m,Radiance g,Vec3 tail,Vec3 p,int kind,double opacity,
                                boolean outer,double focusGlow) {
        double range=p.length();
        double light=unit(opacity)*unit((range-.39)/1.13)*unit((p.dot(g.look)-.14)*2.6);
        if(light<.012) return;
        boolean far=range>(outer?85:48);
        double r=min(range*.126,outer?.54:.382);
        Vec3 flight=p.subtract(tail);
        double len=flight.length();
        // The crystal keeps its full cross section when aimed straight at the eye.
        Vec3 side=flight.cross(p);
        double width=side.length(), broadside=width/max(.0001,len*range);
        side=width<.0001?g.left:side.scale(1/width);
        Vec3 wing=side.scale(r);
        Vec3 axis=p.cross(side).scale(r*(1+broadside*(outer?.84:.45))/range);
        Vec3 nose=p.add(axis), base=p.subtract(axis.scale(.83));
        Vec3 left=p.add(wing),right=p.subtract(wing);
        int i=kind&3, face=FACE[i],shade=SHADE[i],hot=HOT[i];
        if(!far) g.veiled(p,flight,r*1.6,face,light,outer?52:28);
        int alpha=(int)(light*244)<<24;
        // A faceted body remains readable in bright skies. Distant volleys
        // need just one solid quad and two triangles of coloured wake.
        if(far) m.quad(nose,left,base,right,face|alpha);
        else {
            m.quad(nose,left,base,base,shade|alpha);
            m.quad(nose,base,right,right,face|alpha);
        }

        light*=focusGlow;
        if(len>.05 && broadside>.035) {
            // Clip exhaust before the camera and limit its apparent width at close range.
            double span=min(len,min(outer?7.5:3.15,range*.76));
            Vec3 end=p.subtract(flight.scale(span/len));
            double z=end.dot(g.look);
            if(z<.14) end=p.lerp(end,(p.dot(g.look)-.14)/(p.dot(g.look)-z));
            double glow=light*min(1,24/range);
            g.stroke(p,end,wing.scale(.91),wing.scale(.055),face,TAIL[i],glow*.77,0);
            if(!far) g.stroke(p,p.lerp(end,.74),wing.scale(.30),Vec3.ZERO,hot,face,glow*.79,0);
            if(outer && !far) {
                Vec3 joint=p.lerp(end,.31);
                g.stroke(left,joint.add(wing.scale(1.32)),wing.scale(.25),Vec3.ZERO,face,shade,glow*.75,0);
                g.stroke(right,joint.subtract(wing.scale(1.32)),wing.scale(.25),Vec3.ZERO,face,shade,glow*.75,0);
            }
        }
        if(far) return;
        // Thin incandescent ridge and one soft falloff. Avoid per-shot discs
        // and lens stars, which would wash out the centre when paths overlap.
        Vec3 front=nose.scale(.999), heel=base.scale(.999), core=p.scale(.999);
        Vec3 ridge=wing.scale(.49);
        g.stroke(front,core,Vec3.ZERO,ridge,hot,hot,light*.89,light*.76);
        g.stroke(core,heel,ridge,Vec3.ZERO,hot,face,light*.76,light*.39);
        if(g.intensity>0 && g.spread>0) {
            Vec3 edge=wing.scale(1.85*g.spread);
            double haze=light*.28*g.intensity*min(1,18/range);
            g.stroke(front,heel,edge,edge,face,TAIL[i],haze,haze*.60);
        }
    }
}
