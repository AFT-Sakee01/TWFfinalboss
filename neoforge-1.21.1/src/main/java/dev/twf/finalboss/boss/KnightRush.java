package dev.twf.finalboss.boss;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Two committed attacks. Sidestepping the charge escapes the cut, then the rider
 * gets one turn to line up a thrust before the crescent leaves the lance. */
final class KnightRush extends Cast {
    static final int SWING=22, RELEASE=34, END=49;
    private static final double REACH=4.4, ARC=PI*.38;
    private static final Vec3 UP=new Vec3(0,1,0);
    private final boolean air;
    private final int color;
    private final Fx fx;
    private final Vec3 entry;
    private final Set<UUID> struck=new HashSet<>();
    private final Map<UUID,Vec3> previous=new HashMap<>();
    private Vec3 lock, start, stop, face, tip, wave, side, exit;
    private double drawBack;

    static boolean skill(int id) { return id==19 || id==610 || id==712; }
    static String title(int id) {
        return switch(id) {
            case 19 -> "破阵回锋";
            case 610 -> "掠空截击";
            case 712 -> "蚀月掠锋";
            default -> throw new IllegalArgumentException("Unknown rush "+id);
        };
    }
    @Override String name() { return title(id); }
    KnightRush(ApocalypseKnight boss,int id) {
        super(boss,id);
        air=id!=19;
        color=id==712?0xc08aff:id==610?0xffcb76:0x75eaff;
        fx=boss.fx();
        entry=boss.position();
    }

    private static double ease(double u) { return u*u*(3-2*u); }
    private Vec3 bound(Vec3 p) {
        return air?boss.arena.flight.clamp(p,.2):boss.arena.nearestDeck(boss.clamp(p,1.025),1.025);
    }
    private Vec3 bearing() {
        double a=toRadians(boss.getYRot());
        return new Vec3(-sin(a),0,cos(a));
    }
    private void turn(Vec3 feet) {
        Vec3 d=lock.subtract(feet);
        float yaw=boss.getYRot();
        if(d.horizontalDistanceSqr()>.01)
            yaw=Mth.approachDegrees(yaw,(float)toDegrees(atan2(-d.x,d.z)),30);
        boss.travel(feet,yaw,air,false);
    }

    private void charge() {
        if(t<=6) {
            var p=boss.focus();
            if(t==0) {
                boss.aim.mark(p,SWING+1);
                boss.sound(entry,SoundEvents.HORSE_ANGRY,.83f);
                face=PatternGeometry.direction(entry,p.position());
                // A plunge can finish directly on top of its target. Make room
                // for a real run, even if the target hasn't moved during the rest.
                double distance=p.position().subtract(entry).horizontalDistance();
                drawBack=air?3.6:max(2,7-distance);
                if(!air && distance<4 && bound(entry.subtract(face.scale(drawBack))).distanceTo(entry)<3)
                    face=PatternGeometry.direction(boss.center(),p.position());
            }
            lock=air?p.position():boss.aim.predict(p,5,1);
            double u=ease(t/6.);
            turn(bound(entry.subtract(face.scale(drawBack*u)).add(0,air?2.3*u:0,0)));
            if(t==6) {
                start=boss.position();
                face=bearing();
                stop=bound(lock.subtract(face.scale(2.45)));
            }
            return;
        }
        Vec3 before=boss.position();
        double u=ease((t-6)/11.);
        Vec3 path=start.lerp(stop,u);
        // The moon rider banks around the lock, then cuts in from the side.
        if(id==712) path=path.add(face.cross(UP).scale(5*sin(PI*u))).add(0,2*sin(PI*u),0);
        Vec3 goal=bound(path);
        boss.pose(goal,id==712?lock:goal.add(face),air,air?5.3:3.3);
        Vec3 step=boss.position().subtract(before);
        if(air) boss.setXRot((float)(-toDegrees(atan2(step.y,step.horizontalDistance()))*sin(PI*u)));
        if(t==7) boss.sound(before,air?SoundEvents.TRIDENT_RIPTIDE_2.value():SoundEvents.HORSE_GALLOP,1.1f);
        if(!air && (t==8 || t==17)) fx.crash(before.add(0,.55,0),boss.position(),color,12);
        if(step.lengthSqr()>.03) {
            fx.line(before.add(0,.6,0),boss.position().add(0,.6,0),color,.21);
            if(t==11) fx.cue(Fx.Cue.DRAW,start.add(0,1,0),boss.position().add(0,1,0),color,3);
        }
    }

    private void slash() {
        Vec3 center=boss.position().add(0,1.55,0);
        Vec3 front=bearing();
        boss.sound(center,SoundEvents.PLAYER_ATTACK_SWEEP,.76f);
        Vec3 last=center.add(front.yRot((float)-ARC).scale(REACH)).add(0,-.48,0);
        for(int i=-5;i<=6;i++) {
            Vec3 next=center.add(front.yRot((float)(i*ARC/6)).scale(REACH)).add(0,i*.08,0);
            fx.line(last,next,color,.48-.057*abs(i-.5));
            fx.line(last,next,0xeffaff,.10);
            last=next;
        }
        fx.line(center,boss.origin(),color,.21);
        fx.burst(boss.origin(),color);
        for(var p:boss.targets()) {
            Vec3 d=p.getBoundingBox().getCenter().subtract(center);
            double r=d.horizontalDistance();
            if(abs(d.y)<=1.45 && r<=REACH && d.dot(front)>=r*cos(ARC))
                boss.hurtPlayer(p,id==712?18:air?16:14);
        }
    }

    private void release() {
        tip=boss.origin();
        face=bearing();
        Vec3 to=lock.subtract(tip);
        // Keep the point moving forward even if the target slipped under the shaft.
        Vec3 dir=to.dot(face)>1.2?to.normalize():face;
        if(!air) dir=dir.multiply(1,0,1).normalize();
        wave=dir.scale(id==712?3:air?2.6:2.1);
        side=dir.cross(UP).normalize();
        exit=boss.position();
        boss.sound(tip,SoundEvents.TRIDENT_THROW.value(),.72f);
        fx.cue(Fx.Cue.LINK,exit.add(0,1.2,0),tip,color,4);
        int flight=boss.rapid()?(int)ceil((END-RELEASE)/AerialCast.rate(id)):END-RELEASE;
        fx.cue(Fx.Cue.WAVE,tip,tip.add(wave.scale(END-RELEASE)),color,flight);
        fx.burst(tip,color);
    }

    // Same curved edge as SpiritTrail's WAVE. Sweep in the player's moving frame.
    // The rising shaft and the projectile share one hit allowance per target.
    private void crescent() {
        int age=t-RELEASE;
        Vec3 head=tip.add(wave.scale(age)), dir=wave.normalize();
        for(var p:boss.targets()) {
            UUID key=p.getUUID();
            if(struck.contains(key)) continue;
            Vec3 now=p.getBoundingBox().getCenter(), last=previous.put(key,now);
            if(last==null || last.distanceToSqr(now)>16) last=now;
            boolean hit=age==0 && AerialCast.crosses(now,now,exit.add(0,1.2,0),tip,1.02);
            for(int i=-8;i<=8 && !hit;i++) {
                Vec3 point=head.add(side.scale(.28*i)).subtract(dir.scale(.014*i*i)).add(0,.004*i*i,0);
                hit=AerialCast.crosses(last,now,age==0?point:point.subtract(wave),point,.96);
            }
            if(hit) {
                struck.add(key);
                boss.hurtPlayer(p,id==712?16:air?14:12);
            }
        }
    }

    @Override void tick() {
        if(t<=17) charge();
        if(t==SWING) slash();
        if(t>=25 && t<=30) {
            lock=boss.focus().getBoundingBox().getCenter();
            turn(boss.position());
        }
        if(t==RELEASE) release();
        if(t>=RELEASE) {
            crescent();
            double u=ease((t-RELEASE)/(double)(END-RELEASE));
            Vec3 goal=air?exit.add(face.scale(9*u)).add(side.scale((id==712?-6:5)*sin(PI*u))).add(0,4*u,0)
                    :exit.subtract(face.scale(.95*u));
            turn(bound(goal));
        }
        if(t==END) finish(boss.position(),0,false);
    }

    @Override void close() { boss.setXRot(0); }
}
