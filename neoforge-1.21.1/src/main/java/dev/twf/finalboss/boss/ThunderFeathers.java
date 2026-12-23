package dev.twf.finalboss.boss;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Lightning chains through recorded positions, then the frozen projected endpoint.
 * The eclipse adds a second discharge across the banked flanks of the chain. */
final class ThunderFeathers {
    private static final int ICE=0x75eaff, GOLD=0xffc355, ROSE=0xff5999, VIOLET=0xc695ff;
    private static final Vec3 UP=new Vec3(0,1,0), X=new Vec3(1,0,0);
    private final AerialCast cast;
    private final ApocalypseKnight boss;
    private final boolean enhanced;
    private final Vec3[] nodes=new Vec3[7];
    private ServerPlayer pilot;
    private Vec3 origin,half,at,speed=Vec3.ZERO;

    ThunderFeathers(AerialCast cast,boolean enhanced) {
        this.cast=cast;
        boss=cast.boss;
        this.enhanced=enhanced;
    }
    private void demoTurn(boolean turn,int wave) {
        if(!boss.showing()) return;
        for(int i=0;i<8;i++) {
            double a=(i+wave)*PI/4;
            Vec3 d=new Vec3(cos(a),0,sin(a)).scale(turn?2.5:5);
            if(turn) d=d.add(0,(i%2==0?5:-5),0);
            if(cast.clearPath(pilot,d)) {
                boss.range.program.flyThrough(pilot,pilot.getBoundingBox().getCenter().add(d));
                return;
            }
        }
    }

    void tick(int t) {
        int period=enhanced?36:48, wave=t/period, n=t%period;
        int lock=enhanced?12:16, fire=enhanced?23:28, end=enhanced?34:40;
        if(n>end) return;
        if(n==0) {
            var order=boss.aim.order();
            if(order.isEmpty()) { pilot=null; return; }
            pilot=order.get(boss.showing()?0:wave%order.size());
            boss.aim.mark(pilot,end);
            origin=half=at=pilot.getBoundingBox().getCenter();
            speed=Vec3.ZERO;
            boss.hint(enhanced?"§d雷羽交织  ·  先横飞，再换层":"§6雷羽连锁  ·  横飞引雷，亮起后转向");
            for(var p:boss.team()) boss.soundAtEar(p,SoundEvents.AMETHYST_BLOCK_CHIME,1.5f);
            demoTurn(false,wave);
        }
        if(pilot==null || !boss.targets().contains(pilot)) return;
        if(n<=lock) {
            Vec3 pos=pilot.getBoundingBox().getCenter();
            Vec3 move=pos.subtract(at);
            speed=move.lengthSqr()>4?Vec3.ZERO:speed.lerp(move,.56);
            at=pos;
            if(n<=lock/2) half=at;
            layOut(n,wave,fire);
            if(n==lock) {
                boss.hint(enhanced?"§d雷羽定轨  ·  立即升降，躲开侧翼":"§b雷羽定轨  ·  立即变向");
                for(var p:boss.team()) boss.soundAtEar(p,SoundEvents.TRIDENT_THROW.value(),1.57f);
                demoTurn(true,wave);
            }
        }
        boolean live=n>=fire;
        Fx fx=boss.fx();
        if(n==fire || enhanced && n==29) {
            fx.burst(at,enhanced?ROSE:ICE);
            for(var p:boss.team()) boss.soundAtEar(p,SoundEvents.TRIDENT_THUNDER.value(),1.55f);
        }
        int color=enhanced?ROSE:ICE;
        if(n==end) {
            // Once the chain breaks, its charged quills fly away from the lock.
            for(int i=0;i<(enhanced?7:5);i++) {
                Vec3 p=nodes[i];
                if(i>0 && i<4 && p.distanceToSqr(nodes[i-1])<.7) continue;
                double angle=(n+i*7)*.12;
                Vec3 dir=new Vec3(cos(angle),1.45,sin(angle)).normalize().scale(enhanced?1.75:1.5);
                boss.airborne.launch(cast,null,wave,enhanced?20:18,i>=5?1:0,p,p.add(dir));
            }
        }
        for(int i=0;i<=4;i++) {
            if(i>0 && i<4 && nodes[i].distanceToSqr(nodes[i-1])<.7) continue;
            if(cast.draw) feather(fx,nodes[i],color,n+i*7,live);
        }
        for(int i=1;i<=4;i++) discharge(fx,nodes[i-1],nodes[i],color,n,wave,live);
        if(enhanced && n>=lock) {
            if(cast.draw) {
                feather(fx,nodes[5],VIOLET,n,n>=29);
                feather(fx,nodes[6],VIOLET,n+7,n>=29);
            }
            // The two late arms cross the first chain at different angles,
            // forcing a change in altitude rather than a level sidestep.
            discharge(fx,nodes[5],at,VIOLET,n,wave,n>=29);
            discharge(fx,at,nodes[6],VIOLET,n,wave,n>=29);
            discharge(fx,nodes[5],nodes[3],VIOLET,n,wave,n>=29);
            discharge(fx,nodes[3],nodes[6],VIOLET,n,wave,n>=29);
        }
    }
    private void layOut(int n,int wave,int fire) {
        Vec3 forward=speed.lengthSqr()>.0025?speed.normalize():X;
        Vec3 side=forward.cross(abs(forward.y)>.95?X:UP).normalize();
        Vec3 vertical=side.cross(forward);
        double tilt=(wave%2==0?.19:-.19);
        Vec3 flank=side.scale(cos(tilt)).add(vertical.scale(sin(tilt)));
        // The near and far feathers span a short line even if the pilot sits still.
        nodes[0]=origin.subtract(forward.scale(3));
        nodes[1]=half;
        nodes[2]=at;
        nodes[3]=at.add(speed.scale(fire-n)).add(forward.scale(1));
        nodes[4]=nodes[3].add(forward.scale(3));
        nodes[5]=at.add(flank.scale(9));
        nodes[6]=at.subtract(flank.scale(9));
    }
    static void feather(Fx fx,Vec3 p,int color,int t,boolean live) {
        double a=t*.12;
        Vec3 tip=p.add(cos(a),1.45,sin(a));
        fx.shape(Fx.Kind.SKY_LANCE,tip,p,color,live?1:-1);
        fx.line(p,tip,color,live?.16:.066);
        fx.dot(p,live?.47:.28,live?0xfff4d5:GOLD);
    }
    private void discharge(Fx fx,Vec3 a,Vec3 b,int color,int tick,int wave,boolean live) {
        if(a.distanceToSqr(b)<1e-5) return;
        if(cast.draw) fx.line(a,b,color,live?.28:.063);
        if(!live) {
            if(cast.draw) fx.dot(a.lerp(b,(tick%9)/9.),.18,color);
            return;
        }
        Vec3 dir=b.subtract(a).normalize(), side=dir.cross(abs(dir.y)>.95?X:UP).normalize(), v=dir.cross(side);
        Vec3 prev=a;
        int segments=Mth.clamp((int)ceil(a.distanceTo(b)),3,9);
        for(int i=1;i<=segments;i++) {
            double angle=i*2.49+tick*1.54;
            Vec3 p=i==segments?b:a.lerp(b,i/(double)segments).add(side.scale(.48*cos(angle))).add(v.scale(.48*sin(angle)));
            if(cast.draw) fx.line(prev,p,i%2==0?0xfffaff:color,.14);
            prev=p;
        }
        for(var p:boss.targets()) {
            if(crosses(cast.before(p),p.getBoundingBox().getCenter(),a,b,enhanced?1.82:1.57))
                cast.hit(p,wave,enhanced?20:18);
        }
    }

    // Segment against a static capsule. First check each cap. For the barrel,
    // clip the motion to the interval for which its projection is inside [a,b].
    static boolean crosses(Vec3 last,Vec3 now,Vec3 a,Vec3 b,double r) {
        if(AerialCast.crosses(last,now,a,a,r) || AerialCast.crosses(last,now,b,b,r)) return true;
        Vec3 d=b.subtract(a);
        double x=last.subtract(a).dot(d)/d.lengthSqr(), y=now.subtract(a).dot(d)/d.lengthSqr();
        if(min(x,y)>1 || max(x,y)<0) return false;
        double lo=0,hi=1;
        if(abs(y-x)>1e-8) {
            double entry=-x/(y-x),exit=(1-x)/(y-x);
            lo=max(0,min(entry,exit));
            hi=min(1,max(entry,exit));
        }
        return AerialCast.crosses(last.lerp(now,lo),last.lerp(now,hi),
                a.add(d.scale(x+lo*(y-x))),a.add(d.scale(x+hi*(y-x))),r);
    }
}
