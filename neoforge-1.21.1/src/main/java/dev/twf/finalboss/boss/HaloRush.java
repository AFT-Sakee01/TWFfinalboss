package dev.twf.finalboss.boss;

import dev.twf.finalboss.boss.armor.stars.StarCatch;

import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** A labelled aperture is shared by all ranks. In phase five a second,
 * counter-rotating disc dives through the same point from the opposite bank. */
final class HaloRush {
    private static final int MINT=0x51ffcf, GOLD=0xffc355, ICE=0x70eaff, ROSE=0xff5999, IRIS=0xbf8aff;
    private static final Vec3 UP=new Vec3(0,1,0), X=new Vec3(1,0,0);
    private final AerialCast cast;
    private final ApocalypseKnight boss;
    private final boolean enhanced;
    private Vec3 origin,gate,radial,side;
    private ServerPlayer pilot;
    private record Pilot(ServerPlayer player,Vec3 before,Vec3 now) {}

    HaloRush(AerialCast cast,boolean enhanced) {
        this.cast=cast;
        boss=cast.boss;
        this.enhanced=enhanced;
    }

    private void bank(int wave,int duration) {
        var order=boss.aim.order();
        gate=null;
        if(order.isEmpty()) return;
        pilot=order.get(boss.showing()?0:wave%order.size());
        origin=pilot.getBoundingBox().getCenter();
        double hand=(wave&1)==0?1:-1;
        double angle=toRadians(pilot.getYRot())+wave*PI*.5;
        // Place the opening only where the pilot can physically fly to it.
        for(double pitch:new double[]{hand*.75,-hand*.75,.0,PI/2,-PI/2}) {
            for(int j=0;j<(abs(pitch)>1?1:8);j++) {
                double a=angle+j*PI*.25;
                Vec3 d=new Vec3(cos(a)*cos(pitch),sin(pitch),sin(a)*cos(pitch));
                Vec3 offset=d.scale(5.4);
                if(!cast.clearPath(pilot,offset)) continue;
                radial=d;
                side=d.cross(abs(d.y)>.96?X:UP).normalize();
                gate=origin.add(offset);
                boss.aim.mark(pilot,duration);
                if(boss.showing()) boss.range.program.flyThrough(pilot,gate);
                boss.hint(enhanced?"§d双环交错  ·  穿过青环，等回旋弹":"§6星环穿梭  ·  斜飞到青色环心");
                for(var p:boss.team()) boss.soundAtEar(p,SoundEvents.AMETHYST_BLOCK_CHIME,enhanced?.85f:1.3f);
                return;
            }
        }
    }
    void tick(int t) {
        int period=enhanced?36:46, wave=t/period, n=t%period;
        int wind=enhanced?18:23, pass=enhanced?24:34;
        if(n==0) bank(wave,period);
        if(gate==null) return;
        var targets=boss.targets().stream().map(p->new Pilot(p,cast.before(p),p.getBoundingBox().getCenter())).toList();
        var fx=boss.fx();
        if(cast.draw && n<=(enhanced?32:35)) {
            if(!boss.showing() && boss.targets().contains(pilot))
                boss.personalFx(pilot).shape(Fx.Kind.SKY_GATE,origin,gate,MINT,max(0,(n<=pass?pass:31)-n));
            double r=enhanced?1.75:2.15;
            Vec3 last=gate.add(radial.scale(r));
            for(int j=1;j<=16;j++) {
                Vec3 next=gate.add(radial.scale(r*cos(j*PI/8))).add(side.scale(r*sin(j*PI/8)));
                fx.line(last,next,MINT,.15);
                last=next;
            }
            if(n<wind) fx.dot(origin.lerp(gate,n%10*.1),.20,MINT);
        }
        disc(fx,targets,n,wave,wind,pass,false);
        if(enhanced) disc(fx,targets,n,wave,wind+6,31,true);
    }

    private void disc(Fx fx,List<Pilot> targets,int n,int wave,int wind,int pass,boolean returning) {
        if(n==wind)
            for(var p:boss.team()) boss.soundAtEar(p,SoundEvents.TRIDENT_THROW.value(),returning?.79f:1.3f);
        int[] id={returning?1024:0};
        ranks(gate,radial,side,enhanced,returning,wave,n,pass,(start,end,rgb,j)->{
            if(n==wind && j==0) fx.burst(end,enhanced?IRIS:GOLD);
            if(cast.draw) fx.dot(end,n>=wind?.46:.255,rgb);
            if(n<wind) return false;
            if(cast.draw && j%10==0) fx.line(start,end,rgb,.17);
            double radius=enhanced?1.38:1.31;
            for(var p:targets) {
                if(cast.struck(p.player,wave)) continue;
                if(AerialCast.crosses(p.before,p.now,start,end,radius))
                    cast.projectile(p.player,wave,enhanced?20:18);
                else {
                    var watch=StarCatch.watch(p.player,boss);
                    if(watch!=null) {
                        watch.sphere(cast.group(wave),id[0],p.before,p.now,start,end,radius);
                        watch.line(end,end.subtract(start).scale(AerialCast.rate(cast.id)),p.now,radius,12,null);
                    }
                }
            }
            id[0]++;
            return false;
        });
        if(n==(enhanced?35:45))
            boss.airborne.launch(cast,null,wave,enhanced?20:18,returning?1:0,gate,gate.add(radial));
    }
    static void ranks(Vec3 gate,Vec3 radial,Vec3 side,boolean enhanced,boolean returning,
                      int wave,int n,int pass,Starfall.Visitor out) {
        int wind=(enhanced?18:23)+(returning?6:0);
        double sign=returning?-1:1;
        double tilt=returning?-.72:.54;
        Vec3 axis=side.scale(cos(tilt)).add(radial.cross(side).scale(sin(tilt))).scale(sign);
        Vec3 across=axis.cross(radial);
        double velocity=enhanced?1.72:1.26;
        Vec3 center=gate.add(axis.scale(velocity*(max(wind-1,n)-pass)));
        // Two or three staggered ranks. Both the trajectory and the collision
        // use the same tick endpoints and include motion of the pilot.
        for(int ring=0;ring<(enhanced?2:3);ring++) {
            int count=enhanced?20+ring*4:18+ring*6;
            double radius=(enhanced?4.38:4.58)+ring*1.72;
            double spin=(ring%2==0?1:-1)*(enhanced?.105:.068);
            int rgb=enhanced?(returning?IRIS:ROSE):ring%2==0?GOLD:ICE;
            for(int j=0;j<count;j++) {
                double a=j*PI*2/count+n*spin+wave*.41;
                Vec3 end=center.add(radial.scale(radius*cos(a))).add(across.scale(radius*sin(a)));
                Vec3 start=center.subtract(axis.scale(velocity))
                        .add(radial.scale(radius*cos(a-spin))).add(across.scale(radius*sin(a-spin)));
                if(out.bullet(start,end,rgb,j)) return;
            }
        }
    }
}
