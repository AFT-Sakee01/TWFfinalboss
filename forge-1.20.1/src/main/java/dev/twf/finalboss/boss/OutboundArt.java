package dev.twf.finalboss.boss;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Rebuild every group once, then sample only the current frame. No entity,
 * timer or per-tip network stream is needed for the thousands of flying tips. */
final class OutboundArt {
    private record Key(Vec3 a,Vec3 b,int code,AABB bounds) {}
    private static final Map<Key,Outbound> current=new HashMap<>();
    private OutboundArt() {}
    static void clear() { current.clear(); }

    static void draw(KnightClient.Mesh mesh,Radiance g,Fx.Frame frame,Vec3 eye,double partial) {
        AABB box=null;
        for(var s:frame.shapes()) if(s.kind()==Fx.Kind.AIRSPACE) {
            box=new AABB(s.a(),s.b());
            break;
        }
        if(box==null) { clear(); return; }
        var visible=new HashMap<Key,Outbound>();
        for(var s:frame.shapes()) {
            if(s.kind()!=Fx.Kind.OUTBOUND) continue;
            var key=new Key(s.a(),s.b(),s.color(),box);
            var salvo=current.get(key);
            if(salvo==null) salvo=new Outbound(box,s.a(),s.b(),s.color());
            visible.put(key,salvo);
            double time=s.width()-1+partial;
            if(salvo.whips!=null) {
                RiftWallArt.lash(mesh,g,salvo.whips,eye,box,salvo.releaseAge+time,.96);
                continue;
            }
            int id=key.code>>>16;
            boolean shell=id==603 || id==703 || id==710;
            double light=shell?min(.94,time*time*.014):.88;
            if(light<.01) continue;
            for(var tip:salvo.shots) {
                if(time>=tip.exit()) continue;
                Vec3 v=tip.step(), a=tip.at();
                double x=a.x+v.x*time-eye.x, y=a.y+v.y*time-eye.y, z=a.z+v.z*time-eye.z;
                if(x*g.look.x+y*g.look.y+z*g.look.z<.12) continue;
                double d=x*x+y*y+z*z;
                if(d<.12) continue;
                Vec3 p=new Vec3(x,y,z);
                int rgb=tip.rgb();
                // Distant ranks keep a single coloured, tapered glint. As the pilot
                // catches up, reveal the white core and the true direction of travel.
                if(d>72*72) {
                    Vec3 across=g.left.scale(min(.48,.14+.00065*sqrt(d)));
                    Vec3 end=p.subtract(v);
                    mesh.quad(p.add(across),p.add(g.up.scale(.21)),p.subtract(across),end,0xb5000000|rgb);
                    continue;
                }
                double alpha=light*min(1,(d-.12)*.36);
                Vec3 tail=p.subtract(v.scale(min(1.65,2.7/v.length())));
                g.beam(tail,p,.30,rgb,.87*alpha);
                mesh.beam(tail,p,.097,((int)(alpha*220)<<24)|rgb);
                if(d>42*42) continue;
                g.disc(p,.81,rgb,.77*alpha);
                g.disc(p,.29,0xfff7df,alpha);
            }
        }
        current.clear();
        current.putAll(visible);
    }
}
