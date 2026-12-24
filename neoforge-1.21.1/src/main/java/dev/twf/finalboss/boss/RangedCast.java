package dev.twf.finalboss.boss;

import dev.twf.finalboss.boss.armor.stars.StarCatch;
import dev.twf.finalboss.boss.armor.stars.StarVolley;

import java.util.*;
import dev.twf.finalboss.boss.Barrage.Moon;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

/** Ballistic positions are evaluated at both ends of each server tick, including fast bolts. */
final class RangedCast extends Cast {
    private static final int GOLD=0xffc553, VIOLET=0xc074ff, RED=0xff513b;
    private static final String[] NAMES={"弦月连斩","黑羽连弩","棱镜折光","铁蹄跳弹","星冕轮舞","丧钟霰弹"};
    private final Vec3[] locks=new Vec3[3], launches=new Vec3[6], landings=new Vec3[6];
    private final Map<Integer,StarVolley> volleys=new HashMap<>();
    private StarVolley group(int i) { return volleys.computeIfAbsent(i,k->new StarVolley()); }
    private Moon moon;
    private final ArrowBloom archer;
    private final PrismCast prism;
    private final Map<UUID,Integer> hits=new HashMap<>(), cooldown=new HashMap<>();
    private final Vec3 c;
    private final int r;
    private final int shardTicks;
    static final double STAR_SPEED=.5, SHARD_SPEED=.9;
    static final int BOUNCE_TICKS=10, SHELL_TICKS=13, BURST_TICK=SHELL_TICKS+20;
    private final Fx fx;
    RangedCast(ApocalypseKnight boss,int id) {
        super(boss,id);
        c=boss.center(); r=boss.radius(); fx=boss.fx();
        shardTicks=Barrage.shardLife(r);
        archer=id==302?new ArrowBloom(boss):null;
        prism=id==303?new PrismCast(boss):null;
    }
    @Override String name() { return NAMES[id-301]; }
    private Vec3 point(boolean across,double d,double lane) { return c.add(across?d:lane,0,across?lane:d); }
    private static Vec3 radial(double a,double r) { return new Vec3(Math.cos(a)*r,0,Math.sin(a)*r); }
    private void hit(ServerPlayer p,int group,int amount) {
        int mask=hits.getOrDefault(p.getUUID(),0);
        if ((mask & 1<<group)==0) {
            hits.put(p.getUUID(),mask | 1<<group);
            if(id==301 || id==306 && (group&1)!=0) {
                var watch=StarCatch.watch(p,boss);
                if(watch!=null) watch.hit(group(group));
                boss.hurtProjectile(p,amount);
            } else boss.hurtPlayer(p,amount);
        }
    }
    private static double distance(Vec3 a,Vec3 b) { return Math.hypot(a.x-b.x,a.z-b.z); }
    @Override void tick() {
        if (!KnightOrbit.fly(boss,id,t) && t==0) {
            boss.pose(c.add(0,11,-r-14),c,true);
        }
        switch (id) {
            case 301 -> crescent();
            case 302 -> { if(archer.step(t)) finish(); }
            case 303 -> { if(prism.step(t)) finish(); }
            case 304 -> {
                for (int i=0;i<6;i++) bounce(i);
                if (t>=bounceEnd(r)) finish();
            }
            case 305 -> spiral();
            case 306 -> {
                for (int i=0;i<3;i++) shell(i,t-i*53);
                if (t>=2*53+BURST_TICK+Barrage.ECHO_DELAY+shardTicks) finish();
            }
        }
    }
    private void crescent() {
        int age=t-Moon.LEAD, flight=Moon.flight(r);
        if(t==0) {
            double lane=boss.aim.lock(0,5,.4,Moon.LEAD).x-c.x;
            Vec3 muzzle=c.add(lane,.85,-r-1);
            moon=new Moon(boss.origin(),muzzle,lane,Moon.sides(r+lane),Moon.sides(r-lane));
            fx.cue(Fx.Cue.WAVE,moon.origin(),muzzle,Moon.TINT,Moon.LEAD);
        }
        if(age>flight) { finish(); return; }
        moon.show(fx,age);
        if(age<0) return;
        if(age==0) boss.sound(moon.muzzle(),SoundEvents.TRIDENT_THROW.value(),1.12f);
        Vec3 front=moon.muzzle().add(0,0,age*Moon.SPEED);
        for(int sign:new int[]{-1,1})
            fx.shape(Fx.Kind.WING,front,front.add(sign*Moon.WIDTH,0,0),Moon.TINT,age<flight?1+Moon.SPEED:1);
        for(var p:boss.targets()) {
            double dz=p.getZ()-front.z;
            if(dz>=-Moon.SPEED-.22 && dz<=.22 && moon.covers(p.getX()-c.x)) hit(p,0,16);
            else if(!hits.containsKey(p.getUUID())) {
                var watch=StarCatch.watch(p,boss);
                if(watch==null) continue;
                var box=new net.minecraft.world.phys.AABB(p.getX()-Moon.WIDTH,front.y-1,p.getZ()-.22,
                        p.getX()+Moon.WIDTH,front.y+1,p.getZ()+.22);
                Vec3 v=new Vec3(0,0,Moon.SPEED);
                for(int i=-moon.left();i<=moon.right();i++) {
                    Vec3 head=front.add(i*Moon.PITCH,0,0);
                    watch.box(group(0),i,box,head.subtract(v),head);
                    watch.straightBox(box,head,v,flight-age,null);
                }
            }
        }
        if(age==flight) group(0).finish();
    }
    private Vec3 landing(int i,Vec3 track) {
        boolean across=i>=3;
        int index=i%3-1;
        double along=across?track.x:track.z;
        // Keep the original three impacts per pass. On wide roofs move the nearest
        // beat to the locked coordinate so a fixed seven-block stride cannot miss
        // the outer apron. The other two remain well separated and avoidable.
        double beat=r<=10?7:r-1;
        double d=r>10 && Math.round(along/beat)==index?along:index*beat;
        return boss.arena.nearestDeck(point(across,d,across?track.z:track.x));
    }
    static int bounceStart(int i) { return 5+16*i; }
    static int bounceEnd(int radius) { return bounceStart(5)+BOUNCE_TICKS+HoofQuake.life(radius); }
    private void bounce(int i) {
        int age=t-bounceStart(i);
        if (age<0 || age>BOUNCE_TICKS+HoofQuake.life(r)) return;
        if (age==0 && i%3==0) {
            locks[i/3]=boss.aim.lock(i/3,6,.5,BOUNCE_TICKS);
            for(int j=i;j<i+3;j++) landings[j]=landing(j,locks[i/3].subtract(c));
        }
        Vec3 pos=landings[i];
        if(age>=BOUNCE_TICKS) {
            int elapsed=age-BOUNCE_TICKS;
            int fork=i%3==2?HoofQuake.fork(pos,landings[i-1]):0;
            fx.shape(Fx.Kind.QUAKE,pos,null,(fork<<8)|r,elapsed);
            for(var p:boss.targets()) if(HoofQuake.hits(p.position(),pos,r,elapsed,fork)) hit(p,i/3,20);
            if(fork!=0 && elapsed==HoofQuake.SPLIT) boss.sound(pos,SoundEvents.STONE_BREAK,.68f);
        }
        if (t>=bounceStart(i+1)) return;

        if (age>BOUNCE_TICKS) {
            // The next hop launches from this same shell on the original beat.
            if (i%3!=2) fx.dot(pos.add(0,.38,0),.32,GOLD);
            return;
        }
        if (age==0) {
            Vec3 from=i%3==0?boss.origin():landings[i-1].add(0,.38,0);
            launches[i]=from;
            fx.cue(Fx.Cue.BOUNCE,from,pos.add(0,.38,0),GOLD,BOUNCE_TICKS);
        }
        if (age==BOUNCE_TICKS) {
            fx.crash(PatternGeometry.trajectory(Fx.Cue.BOUNCE,launches[i],pos.add(0,.38,0),1-1./BOUNCE_TICKS),pos,GOLD,18);
            boss.sound(pos,SoundEvents.ANVIL_LAND,1.3f);
            for (var p:boss.targets()) if (distance(p.position(),pos)<=1.8) hit(p,i/3,20);
        }
    }
    // Each charge reaches the hub as the even-numbered wave it feeds leaves it.
    static final int STAR_WAVES=37, STAR_INTERVAL=3, FIRST_STAR=10;
    static final int FEED=2*STAR_INTERVAL, LAST_FEED=(STAR_WAVES-1)*STAR_INTERVAL;
    static int starLanes(int r) { return r>18?24:r>10?16:12; }
    static double starAngle(int wave,int lane,int radius) {
        // 19 is coprime with both 16 and 24. Once the entire circle has been covered,
        // wind back through the same openings, one wave at a time.
        int turn=Math.min(wave,STAR_WAVES-1-wave);
        return turn*(radius<=10?Math.PI/54:2*Math.PI/19)+lane*(2*Math.PI/starLanes(radius));
    }
    static boolean reverse(int wave) { return wave>STAR_WAVES/2; }
    // The six lobes bend only outside the walking lane. The shared function also supplies
    // the last tangent of the trail as the projectile leaves the stone parapet.
    static double petalAngle(int wave,int lane,int r,double age) {
        double a=starAngle(wave,lane,r);
        double inner=Math.min(9.5,r*.6),out=STAR_SPEED*age-inner;
        if(out<=0) return a;
        double u=out/(1.5*r-inner);
        double curl=.30*Math.sin(4.4*u)+.065*Math.sin(6*a-7*u)*Math.sin(Math.PI*u);
        return a+(reverse(wave)?-curl:curl);
    }
    static Vec3 starPoint(int wave,int lane,int r,double age) {
        return radial(petalAngle(wave,lane,r,age),age*STAR_SPEED);
    }
    static int starLaunch(int wave) { return FIRST_STAR+wave*STAR_INTERVAL; }
    static int spiralEnd(int r) { return Math.max(180,starLaunch(STAR_WAVES-1)+1+3*r); }
    private void spiral() {
        if(t<=LAST_FEED && t%FEED==0)
            fx.cue(t==0?Fx.Cue.ARC:Fx.Cue.BOLT,boss.origin(),c.add(0,1.3,0),
                    (t/FEED&1)==0?0x89daff:0x9c80ff,FIRST_STAR);
        if (t>=FIRST_STAR) fx.shape(Fx.Kind.SPIRAL,c,null,r,t);
        var targets=boss.targets();
        for (int i=0;i<STAR_WAVES;i++) {
            int age=t-starLaunch(i);
            if (age<0 || age>r*3) continue;
            if (age==0 && i%2==0) boss.sound(c,SoundEvents.AMETHYST_BLOCK_CHIME,reverse(i)?.97f:1.5f);
            for (int j=0;j<starLanes(r);j++) {
                Vec3 pos=c.add(starPoint(i,j,r,age));
                Vec3 prev=age==0?pos:c.add(starPoint(i,j,r,age-1));
                for (var p:targets) {
                    int count=hits.getOrDefault(p.getUUID(),0);
                    if(count>=3 || t<cooldown.getOrDefault(p.getUUID(),0)) continue;
                    var watch=StarCatch.watch(p,boss);
                    if(PatternGeometry.segment(p.position(),prev,pos)<.55) {
                        if(watch!=null) watch.hit(group(i));
                        boss.hurtProjectile(p,14);
                        hits.put(p.getUUID(),count+1);
                        cooldown.put(p.getUUID(),t+17);
                    } else if(watch!=null) watch.flat(group(i),j,prev,pos,.55,3*r-age);
                }
            }
            if(age==3*r) group(i).finish();
        }
        if (t>=spiralEnd(r)) finish();
    }
    private void shell(int i,int age) {
        if (age<0 || age>BURST_TICK+Barrage.ECHO_DELAY+shardTicks) return;
        if (age==0) {
            locks[i]=boss.aim.lock(i,7,r>16?-.5:.15,SHELL_TICKS);
            launches[i]=boss.origin();
            fx.cue(Fx.Cue.SHELL,launches[i],locks[i].add(0,.48,0),0xff9f55,SHELL_TICKS);
        }
        Vec3 pos=locks[i];
        if (age>=SHELL_TICKS && age<=BURST_TICK) {
            fx.ring(pos,2,GOLD);
            fx.ring(pos,2*(BURST_TICK-age)/20d,GOLD);
        }
        if (age==SHELL_TICKS || age==BURST_TICK) {
            fx.crash(age==SHELL_TICKS?launches[i].lerp(pos.add(0,.48,0),1-1./SHELL_TICKS):pos.add(0,.48,0),
                    pos,age==SHELL_TICKS?GOLD:0xff853c,age==SHELL_TICKS?18:25);
            boss.sound(pos,SoundEvents.GENERIC_EXPLODE.value(),1.4f);
            if (age==SHELL_TICKS) for (var p:boss.targets()) if (distance(p.position(),pos)<=2) hit(p,i*2,24);
        }
        if (age<SHELL_TICKS) return;
        int burst=age-BURST_TICK;
        if(burst<=shardTicks) fragments(pos,burst,Barrage.PRIMARY,i*2+1,16);
        if(burst>=0) fragments(pos,burst-Barrage.ECHO_DELAY,Barrage.SECONDARY,i*2+1,16);
        if(burst==Barrage.ECHO_DELAY) {
            fx.crash(pos.add(0,1,0),pos,0xc798ff,14);
            boss.sound(pos,SoundEvents.AMETHYST_BLOCK_CHIME,.72f);
        }
    }
    private void fragments(Vec3 pos,int age,int mode,int group,int damage) {
        int count=Barrage.shardCount(r);
        fx.shape(Fx.Kind.FAN,pos,null,(mode<<8)|count,age);
        if(age<0) return;
        var targets=boss.targets();
        for(int j=0;j<count;j++) {
            Vec3 step=radial(Barrage.shardAngle(count,j,mode==Barrage.SECONDARY),SHARD_SPEED);
            Vec3 fragment=pos.add(step.scale(age)),prev=age==0?pos:fragment.subtract(step);
            for(var p:targets) {
                if((hits.getOrDefault(p.getUUID(),0)&1<<group)!=0) continue;
                if(PatternGeometry.segment(p.position(),prev,fragment)<.53) hit(p,group,damage);
                else {
                    var watch=StarCatch.watch(p,boss);
                    if(watch!=null) watch.flat(group(group),mode*count+j,prev,fragment,.53,shardTicks-age);
                }
            }
        }
        if(mode==Barrage.SECONDARY && age==shardTicks) group(group).finish();
    }
}
