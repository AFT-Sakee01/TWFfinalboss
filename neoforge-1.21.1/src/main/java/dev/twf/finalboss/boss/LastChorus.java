package dev.twf.finalboss.boss;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** One pilot's immutable starting lock. The whole castle follows the same score,
 * but no two players are required to reach one another's openings. */
final class LastChorus {
    private enum Lead { RIDERS, CUT, CLOCK, KNOT, SUN, VERDICT }
    record Beat(int start,Lead lead,int wave,String hint) {}
    private static final Beat[] SCORE={
        new Beat(0,Lead.RIDERS,0,"§b星流散射  ·  远离塔心，升高绕过马队"),
        new Beat(80,Lead.CUT,1,"§d光网齐射  ·  远离发亮网结，斜穿双弦"),
        new Beat(160,Lead.CLOCK,0,"§6螺旋钟狱  ·  追踪弹变红时急转"),
        new Beat(240,Lead.KNOT,0,"§d日冕双索  ·  蓝弹封路时切换高度"),
        new Beat(320,Lead.SUN,1,"§6日月归零 × 雷羽  ·  穿过涡心，继续横移"),
        new Beat(400,Lead.CUT,2,"§c日月合蚀  ·  光网加速，沿外圈斜飞！"),
        new Beat(456,Lead.KNOT,1,"§d雷羽封路  ·  闪过雷枝，冲出双索"),
        new Beat(512,Lead.CLOCK,1,"§6四骑过境  ·  换层飞过双钟和骑阵"),
        new Beat(566,Lead.VERDICT,1,"§c终焉审判  ·  绕过雷枝，高速穿过涡心！")
    };
    static Beat at(int age) {
        for(int j=SCORE.length-1;j>0;j--) if(age>=SCORE[j].start) return SCORE[j];
        return SCORE[0];
    }
    private static final Vec3 UP=new Vec3(0,1,0), X=new Vec3(1,0,0), Z=new Vec3(0,0,1);
    static final int GUIDE_TICKS=24;
    static final int MINT=0x54ffd2, VIOLET=0xb67bff, ICE=0x64e9ff, RED=0xff456f;
    private final ApocalypseKnight k;
    private final ServerPlayer p;
    private final Fx fx;
    private final Beat beat;
    private final Vec3 crown,lock,goal;
    private final int wave;
    private final boolean hard,overRoof;
    private final LastRide ride;
    private final LastThread primary,secondary,spark;
    private Vec3 trace,mid,speed=Vec3.ZERO;
    private boolean leadHit,arcHit;
    private int damage;

    LastChorus(ApocalypseKnight knight,ServerPlayer pilot,Vec3 crown,Beat beat,Vec3 motion) {
        k=knight;
        p=pilot;
        fx=k.personalFx(p);
        this.crown=crown;
        this.beat=beat;
        hard=beat.start>=400;
        wave=beat.wave;
        trace=mid=lock=p.getBoundingBox().getCenter();
        overRoof=lock.subtract(crown).horizontalDistanceSqr()<42*42;
        goal=chooseGoal(motion);
        boolean riders=beat.lead==Lead.RIDERS || hard && (beat.lead==Lead.CUT || beat.lead==Lead.CLOCK);
        ride=riders?new LastRide(k,p,crown,wave,hard):null;
        // The empty axis is chosen once. A cramped corridor gets a local
        // crossing rather than an unreachable destination inside the stone.
        Vec3 end=goal!=null?goal:lock.add(0,5,0);
        int kind=switch(beat.lead) {
            case RIDERS -> LastThread.WAKE;
            case CUT -> LastThread.SCISSORS;
            case CLOCK -> LastThread.CLOCK;
            case KNOT -> LastThread.NOOSE;
            case SUN, VERDICT -> LastThread.VERDICT;
        };
        primary=new LastThread(kind,wave,hard,lock,kind==LastThread.WAKE?lock.add(ride.heading()):end);
        secondary=switch(beat.lead) {
            case CUT -> hard?null:new LastThread(LastThread.BRANCH,wave,false,lock,end);
            case KNOT -> hard?new LastThread(LastThread.BRANCH,wave,true,lock,end):null;
            case VERDICT -> new LastThread(LastThread.SCISSORS,wave,true,lock,end);
            default -> null;
        };
        spark=hard && beat.lead==Lead.VERDICT?new LastThread(LastThread.BRANCH,wave,true,lock,end):null;
    }

    private Vec3 chooseGoal(Vec3 motion) {
        if(beat.lead==Lead.RIDERS) return null;
        // Align the opening with a pilot already banking around the tower.
        // Never suggest stopping over the deck or reversing into its spray.
        if(!overRoof && motion.lengthSqr()>.15*.15 && motion.lengthSqr()<4) {
            Vec3 out=lock.subtract(crown).multiply(1,0,1).normalize();
            Vec3 forward=motion.normalize();
            if(forward.dot(out)<-.18) forward=forward.subtract(out.scale(forward.dot(out))).normalize();
            if(forward.lengthSqr()<.5) forward=out.cross(UP);
            for(double dist:new double[]{15,10,7}) {
                Vec3 off=forward.scale(dist);
                if(AerialCast.clearPath(k,p,off) && lock.add(off).subtract(crown).horizontalDistanceSqr()>=42*42)
                    return lock.add(off);
            }
        }
        if(beat.lead==Lead.CLOCK) {
            Vec3 side=wave==0?Z:X;
            for(int j=0;j<4;j++) {
                Vec3 off=side.scale((j&1)==0?5:-5).add(0,((j&2)==0?1:-1)*(wave==0?4.4:-4.4),0);
                if(AerialCast.clearPath(k,p,off)) return lock.add(off);
            }
            return null;
        }
        double hand=wave==1?-1:1;
        double az=toRadians(p.getYRot())+PI/2+hand*.94;
        for(double distance:new double[]{beat.lead==Lead.SUN?9:7,5,3.3}) {
            for(double pitch:new double[]{hand*.69,-hand*.69,0,PI/2,-PI/2}) {
                for(int i=0;i<(abs(pitch)>1?1:8);i++) {
                    double a=az+i*PI/4;
                    Vec3 d=new Vec3(cos(a)*cos(pitch),sin(pitch),sin(a)*cos(pitch)).scale(distance);
                    if(AerialCast.clearPath(k,p,d)) return lock.add(d);
                }
            }
        }
        return null;
    }

    private double refuge() {
        return beat.lead==Lead.SUN?3.6:2.15;
    }
    private boolean inside(Vec3 pos) { return goal!=null && pos.distanceToSqr(goal)<=refuge()*refuge(); }
    // Give the pilot half a second to read a new opening before an
    // ambient strand can cross the starting point. Main attacks stay live.
    static boolean passage(Vec3 start,Vec3 end,Vec3 pos,int t) {
        Vec3 path=end.subtract(start), rel=pos.subtract(start);
        if(t<=10 && rel.lengthSqr()<=2.15*2.15) return true;
        double u=path.dot(rel)/max(1.e-6,path.lengthSqr());
        return u>0 && u<=1 && u*u*path.lengthSqr()>=1.6*1.6 && rel.subtract(path.scale(u)).lengthSqr()<1.35*1.35;
    }
    boolean sheltered(Vec3 pos,int t) {
        return !overRoof && (inside(pos) || goal!=null && t<=GUIDE_TICKS && passage(lock,goal,pos,t));
    }
    private void connect(Vec3 at,int color) {
        fx.cue(Fx.Cue.BOLT,crown,at,color,7);
    }
    int step(int t,Vec3 last,Vec3 now) {
        damage=0;
        if(t==0) {
            connect(lock,hard?RED:ICE);
            if(goal!=null && !overRoof) connect(goal,MINT);
            k.soundAtEar(p,SoundEvents.AMETHYST_BLOCK_CHIME,hard?1.82f:1.15f);
        }
        if(goal!=null && !overRoof) {
            // The passage is optional. Touching a marked point is never required.
            if(t<=GUIDE_TICKS) fx.shape(Fx.Kind.SKY_GATE,lock,goal,MINT,GUIDE_TICKS-t);
            fx.shape(Fx.Kind.SKY_SPHERE,goal,null,MINT,refuge());
        }
        if(ride!=null) {
            ride.emit(fx,t);
            if(ride.struck(last,now,t)) damage=hard?18:12;
        }
        if(beat.lead==Lead.RIDERS || beat.lead==Lead.SUN)
            feathers(t,last,now);
        if(secondary!=null && secondary.step(fx,beat.lead==Lead.VERDICT?t-10:t,last,now))
            damage=max(damage,hard?18:12);
        if(spark!=null && spark.step(fx,t,last,now)) damage=max(damage,16);
        if(t==(hard?13:19) && (spark!=null || secondary!=null && beat.lead!=Lead.VERDICT))
            k.soundAtEar(p,SoundEvents.TRIDENT_THUNDER.value(),1.84f);
        if(t==(hard?16:22) && beat.lead!=Lead.RIDERS)
            k.soundAtEar(p,SoundEvents.TRIDENT_RIPTIDE_3.value(),hard?1.26f:.87f);
        if(!overRoof && inside(now)) damage=0;
        if(beat.lead==Lead.CLOCK) clock(t,last,now);
        if(primary.step(fx,t,last,now)) damage=max(damage,hard?20:14);
        if(t==33 && beat.lead==Lead.VERDICT || t==44 && beat.lead==Lead.SUN) {
            Vec3 at=goal==null?lock:goal;
            fx.cue(Fx.Cue.SHOCK,crown,at,VIOLET,12);
            fx.burst(at,ICE);
            k.soundAtEar(p,SoundEvents.TRIDENT_THUNDER.value(),hard?.87f:1.36f);
        }
        return damage;
    }

    // Sample the pilot's wake for half a second, then project a fixed line.
    // Flying straight into the prediction and reversing through the wake both hurt.
    private void feathers(int t,Vec3 last,Vec3 now) {
        int stop=11, fire=22;
        if(t>fire+5) return;
        if(t<=stop) {
            Vec3 v=now.subtract(trace);
            speed=v.lengthSqr()>4?Vec3.ZERO:speed.lerp(v,.58);
            trace=now;
            if(t<=stop/2) mid=trace;
            if(t==stop) k.soundAtEar(p,SoundEvents.TRIDENT_THROW.value(),1.72f);
        }
        boolean live=t>=fire;
        Vec3 dir=speed.lengthSqr()<.003?(wave==0?X:Z):speed.normalize();
        Vec3 tip=trace.add(speed.scale(fire-stop)).add(dir.scale(4));
        Vec3[] points={lock.subtract(dir.scale(3)),mid,trace,tip};
        if(t==fire) {
            k.soundAtEar(p,SoundEvents.TRIDENT_THUNDER.value(),1.67f);
            fx.burst(trace,VIOLET);
        }
        for(int j=0;j<points.length;j++) {
            Vec3 b=points[j];
            if(j>0 && b.distanceToSqr(points[j-1])<.01) continue;
            ThunderFeathers.feather(fx,b,ICE,t+j*6,live);
            if(j==0) continue;
            Vec3 a=points[j-1];
            fx.line(a,b,VIOLET,live?.36:.09);
            if(!live) {
                fx.dot(a.lerp(b,t%7/7.),.26,ICE);
                continue;
            }
            Vec3 u=a;
            for(int i=1;i<=7;i++) {
                double theta=i*2.4+t*1.89;
                Vec3 next=i==7?b:a.lerp(b,i/7.).add(.53*cos(theta),.63*sin(theta),.39*cos(theta*2));
                fx.line(u,next,i%2==0?0xfffaff:ICE,.16);
                u=next;
            }
            if(!arcHit && ThunderFeathers.crosses(last,now,a,b,1.53)) {
                damage=max(damage,10);
                arcHit=true;
            }
        }
    }

    // The eclipse adds a counter-rotating blade. Both share one flexible lash.
    private void clock(int t,Vec3 last,Vec3 now) {
        int wind=LastThread.clockWind(hard), elapsed=t-wind, spin=hard?30:33;
        double step=(wave==0?1:-1)*PI/spin;
        Vec3 axis=wave==0?X:Z, side=wave==0?Z:X;
        if(t==wind) k.soundAtEar(p,SoundEvents.TRIDENT_RIPTIDE_3.value(),.82f);
        if(elapsed>=spin) return;
        for(int i=0;i<(hard?2:1);i++) {
            Vec3 u=i==0?axis:side, v=i==0?UP:axis.scale(cos(PI/8)).add(0,(wave==0?1:-1)*sin(PI/8),0);
            double da=i==0?step:-step, angle=da*max(0,elapsed+1);
            Vec3 arm=Starfall.radial(u,v,angle,76);
            fx.shape(Fx.Kind.SKY_BLADE,lock.subtract(arm),lock.add(arm),i==0?Starfall.ROSE:VIOLET,elapsed<0?-1.65:1.65);
            if(elapsed>=0 && !leadHit && AerialCast.clockCrosses(last.subtract(lock),now.subtract(lock),u,v,
                    u.cross(v),angle-da,da)) {
                leadHit=true;
                damage=max(damage,hard?20:14);
            }
        }
    }
}
