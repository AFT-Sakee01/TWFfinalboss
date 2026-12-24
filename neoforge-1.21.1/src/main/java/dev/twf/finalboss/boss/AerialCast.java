package dev.twf.finalboss.boss;

import dev.twf.finalboss.boss.armor.stars.StarCatch;
import dev.twf.finalboss.boss.armor.stars.StarWatch;
import dev.twf.finalboss.boss.armor.stars.StarVolley;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** The server owns every lock, swept volume and hit. All coordinates are in world space. */
final class AerialCast extends Cast {
    private static final int GOLD=0xffc355, ICE=0x75eaff, ROSE=0xff5999, LILAC=0xc695ff, MINT=0x51ffcf;
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final double SADDLE=1.15;
    private final TowerFlight sky;
    private final HunterSalvo salvo;
    private final HaloRush halo;
    private final ThunderFeathers feathers;
    private final RiftWall wall;
    private final RareAerial rare;
    private final Fx fx;
    private final Vec3 entry, axis;
    private final Map<UUID,Vec3> previous=new HashMap<>();
    private final Map<UUID,Integer> hits=new HashMap<>();
    private final Map<UUID,Ray> doors=new HashMap<>();
    private final Ray[] ghosts=new Ray[3];
    private Vec3 approach, retreat, rest, anchor;
    private Ray dash;
    private int returnTime, returnStart;
    boolean draw=true; // dense geometry is streamed once per server tick
    private record Ray(Vec3 from,Vec3 to) {
        Vec3 at(double u) { return from.lerp(to,Mth.clamp(u,0,1)); }
    }

    static boolean isAir(int id) { return id>=601 && id<=610 && id!=605 || id>=701 && id<=712 && id!=705; }
    static int phase(int id) { return id>=701?5:4; }
    static String title(int id) {
        return switch(id) {
            case 610,712 -> KnightRush.title(id);
            case 601 -> "贯日俯冲";
            case 602 -> "云海断层";
            case 603 -> "星矛齐射";
            case 604 -> "天轮回响";
            case 606 -> "猎星追矢";
            case 607 -> "星环穿梭";
            case 608 -> "雷羽连锁";
            case 609 -> "裂空鞭";
            case 701 -> "四骑星坠";
            case 702 -> "螺旋钟狱";
            case 703 -> "倒悬星雨";
            case 704 -> "日月归零";
            case 706 -> "蚀月围猎";
            case 707 -> "星环穿梭·逆流";
            case 708 -> "雷羽连锁·复鸣";
            case 709 -> "裂空鞭·错轴";
            case 710 -> "群星葬礼";
            case 711 -> "终焉审判";
            default -> throw new IllegalArgumentException("Unknown aerial move "+id);
        };
    }
    @Override String name() { return title(id); }
    AerialCast(ApocalypseKnight boss,int id) {
        super(boss,id);
        sky=boss.arena.flight;
        fx=boss.fx();
        salvo=HunterSalvo.skill(id)?new HunterSalvo(this,id==706):null;
        halo=id==607 || id==707?new HaloRush(this,id==707):null;
        feathers=id==608 || id==708?new ThunderFeathers(this,id==708):null;
        wall=id==609 || id==709?new RiftWall(this,id==709):null;
        rare=id==710 || id==711?new RareAerial(this):null;
        entry=boss.position();
        axis=sky.clamp(body(boss.focus()).add(0,8,0),6);
    }

    private static Vec3 body(ServerPlayer p) { return p.getBoundingBox().getCenter(); }
    private static double ease(double u) { u=Mth.clamp(u,0,1); return u*u*(3-2*u); }
    private static Vec3 radial(double a,double r) { return new Vec3(cos(a)*r,0,sin(a)*r); }
    private Vec3 lock(int slot,int duration) {
        var order=boss.aim.order();
        if(order.isEmpty()) return axis;
        var p=order.get(slot%order.size());
        boss.aim.mark(p,duration);
        return body(p);
    }
    private void tell(String action) {
        boss.hint((id<700?"§6":"§d")+name()+"   §f"+action);
        for(var p:boss.team()) boss.soundAtEar(p,SoundEvents.AMETHYST_BLOCK_CHIME,id<700?1.32f:.84f);
    }
    private void release(Vec3 point) {
        fx.burst(point,id<700?GOLD:ROSE);
        boss.sound(point,SoundEvents.TRIDENT_RIPTIDE_3.value(),1.33f);
        for(var p:boss.team()) boss.soundAtEar(p,SoundEvents.TRIDENT_THROW.value(),.88f);
    }

    // Work in relative coordinates so even a fast pass between samples cannot skip a player.
    static boolean crosses(Vec3 p0,Vec3 p1,Vec3 start,Vec3 end,double radius) {
        double x=start.x-p0.x, y=start.y-p0.y, z=start.z-p0.z;
        double dx=end.x-p1.x-x, dy=end.y-p1.y-y, dz=end.z-p1.z-z;
        double u=Mth.clamp(-(x*dx+y*dy+z*dz)/max(1e-9,dx*dx+dy*dy+dz*dz),0,1);
        x+=dx*u;
        y+=dy*u;
        z+=dz*u;
        return x*x+y*y+z*z<=radius*radius;
    }
    Vec3 before(ServerPlayer p) {
        Vec3 current=body(p), last=previous.get(p.getUUID());
        return last!=null && last.distanceToSqr(current)<16?last:current;
    }
    boolean struck(ServerPlayer p,int wave) {
        return (hits.getOrDefault(p.getUUID(),0)&(1<<wave))!=0;
    }
    private final Map<Integer,StarVolley> groups=new HashMap<>();
    StarVolley group(int wave) { return groups.computeIfAbsent(wave,n->new StarVolley()); }
    private Starfall.Pilot pilot(ServerPlayer p,int wave,Vec3 last,Vec3 now,double r) {
        return new Starfall.Pilot(last,now,r,StarCatch.watch(p,boss),group(wave),rate(id));
    }
    void projectile(ServerPlayer p,int wave,float amount) { damage(p,wave,amount,true); }
    void hit(ServerPlayer p,int wave,float amount) { damage(p,wave,amount,false); }

    private void damage(ServerPlayer p,int wave,float amount,boolean projectile) {
        if(boss.inFinale()) return;
        int flags=hits.getOrDefault(p.getUUID(),0), bit=1<<wave;
        if((flags&bit)!=0) return;
        hits.put(p.getUUID(),flags|bit);
        // A body strike that shares the wave cap also vetoes a pending near miss.
        var watch=StarCatch.watch(p,boss);
        if(watch!=null) watch.hit(group(wave));
        if(projectile) boss.hurtProjectile(p,amount);
        else boss.hurtPlayer(p,amount);
    }
    private void sweep(Vec3 start,Vec3 end,double radius,int wave,float damage) {
        for(var p:boss.targets()) if(crosses(before(p),body(p),start,end,radius)) hit(p,wave,damage);
    }

    static int duration(int id) {
        return switch(id) {
            case 610,712 -> KnightRush.END+1;
            case 601 -> 108;
            case 602,701 -> 128;
            case 603 -> 132;
            case 604 -> 96;
            case 702 -> 120;
            case 703 -> 138;
            case 704 -> 114;
            case 606 -> 154;
            case 706 -> 146;
            case 607 -> 138;
            case 707,608,708 -> 144;
            case 609 -> 128;
            case 709 -> 156;
            case 710 -> 160;
            case 711 -> 164;
            default -> throw new IllegalArgumentException("Unknown aerial move "+id);
        };
    }

    // Time zero is the lock. Sample every intervening collision frame, including
    // odd-numbered release frames. Return flights and detached missiles run in world ticks.
    static float rate(int id) { return id<700?2f:1.5f; }
    static int frames(int id,int t) {
        if(t==0 || t>=duration(id)) return 1;
        return Math.min(duration(id)-t,id<700 || t%3==2?2:1);
    }
    private int realTicks(int frames) {
        return boss.rapid()?(int)ceil(frames/rate(id)):frames;
    }

    @Override void tick() {
        int duration=duration(id);
        if(t>=duration) {
            if(boss.linkFlight(this) && !fractured()) finish(boss.position(),0,false);
            else returnFlight(t-duration);
            return;
        }
        if(salvo==null && id!=601 && id!=602 && (id!=701 || t<78)) orbit();
        switch(id) {
            case 601 -> charge(t%54,t/54,false);
            case 602 -> wing(t%64,t/64);
            case 603 -> volley(t%44,t/44,false);
            case 606,706 -> salvo.tick(t);
            case 607,707 -> halo.tick(t);
            case 608,708 -> feathers.tick(t);
            case 609,709 -> wall.tick(t);
            case 710,711 -> rare.tick(t);
            case 604,704 -> pulse(id==704);
            case 701 -> riders();
            case 702 -> clock();
            case 703 -> volley(t%46,t/46,true);
        }
        for(var p:boss.targets()) previous.put(p.getUUID(),body(p));
    }

    private void orbit() {
        double angle=(id==704 && t>60?120-t:t)*.043-PI*.6;
        Vec3 movingAxis=axis.lerp(sky.clamp(body(boss.focus()).add(0,8,0),6),ease(t/35.));
        Vec3 pos=movingAxis.add(radial(angle,15)).add(0,4*sin(angle*1.6),0);
        boss.pose(sky.clamp(entry.lerp(pos,ease(t/23.)),0),movingAxis,true);
    }

    // Keep the full melee window after the approach. Choose a point on the inward side
    // of the target so an edge-of-tower player can reach the rider without leaving flight.
    private void returnFlight(int tick) {
        if(salvo!=null && salvo.ward.descend(tick)) return;
        if(boss.needsApproach()) {
            boss.setXRot(0);
            boss.closeIn();
            retreat=null;
            return;
        }
        if(boss.distanceToSqr(boss.focus())>36*36) {
            // A sealed room stopped the approach. Recover on this side of the wall.
            hover();
            return;
        }
        if(retreat==null) {
            boss.setXRot(0);
            retreat=boss.position();
            Vec3 pilot=boss.focus().position(), inward=boss.center().subtract(pilot).multiply(1,0,1).normalize();
            if(inward.lengthSqr()<.1) inward=new Vec3(0,0,-1);
            rest=sky.clamp(pilot,0);
            for(int i=0;i<8;i++) {
                Vec3 step=inward.yRot((float)(i*PI/4)).scale(2.6);
                Vec3 test=sky.clamp(pilot.add(step).add(0,.45,0),.15);
                if(!boss.level().getBlockCollisions(boss,boss.getBoundingBox().move(test.subtract(retreat))).iterator().hasNext()) {
                    rest=test;
                    break;
                }
            }
            returnTime=max(14,(int)ceil(retreat.distanceTo(rest)*.55));
            returnStart=tick;
        }
        double u=(tick-returnStart)/(double)returnTime;
        boss.pose(sky.clamp(retreat.lerp(rest,ease(u)).add(0,3*sin(PI*u),0),0),boss.focus().position(),true);
        if(tick-returnStart>=returnTime) hover();
    }
    private boolean fractured() { return id==604 || id==704 || salvo!=null && salvo.ward.charged(); }
    void hover() {
        boolean broken=fractured();
        if(!boss.showing()) boss.hint(broken?"§a双翼破碎  ·  破甲 ×1.5":"§b骑士悬停  ·  贴身反击");
        fx.burst(boss.position().add(0,SADDLE,0),MINT);
        finish(boss.position(),broken?80:60,broken);
    }

    // The old deck elevation has no special meaning when fighting above a bridge or underground.
    private Ray dive(Vec3 target,double angle) {
        double x=target.x-(sky.minX()+sky.maxX())*.5,z=target.z-(sky.minZ()+sky.maxZ())*.5;
        Vec3 offset=radial(angle,19);
        if(abs(x)>(sky.maxX()-sky.minX())*.5-20) offset=new Vec3(-copySign(abs(offset.x),x),0,offset.z);
        if(abs(z)>(sky.maxZ()-sky.minZ())*.5-20) offset=new Vec3(offset.x,0,-copySign(abs(offset.z),z));
        Vec3 from=sky.clamp(target.add(offset).add(0,target.y>sky.maxY()-8?-13:14,0),1.3);
        Vec3 tail=target.subtract(from).normalize().scale(8);
        double fraction=1;
        for(int i=1;i<=16;i++) {
            Vec3 pos=target.add(tail.scale(i/16.));
            if(!sky.contains(pos) || !boss.level().getBlockState(net.minecraft.core.BlockPos.containing(pos)).isAir()) {
                fraction=(i-1)/16.; break;
            }
        }
        return new Ray(from,target.add(tail.scale(fraction)));
    }

    private final CometVolley[] comets=new CometVolley[4];
    private final UUID[] marked=new UUID[4];

    private Ray cometDive(int wave,int warn,double angle,CometVolley.Flight flight) {
        var order=boss.aim.order();
        if(order.isEmpty()) return dive(axis,angle);
        var pilot=order.get(wave%order.size());
        marked[wave]=pilot.getUUID();
        boss.aim.mark(pilot,warn+flight.ticks);
        Vec3 target=body(pilot);
        Ray line=dive(target,angle);
        int turn=wave%2==0?1:-1;
        // Prefer a diagonal opening. If a wall cuts across it, rotate the entire
        // formation before telegraphing so the marked gap is reachable.
        for(int slot:new int[]{turn,turn+4,-turn,4-turn,0,4,2,6}) {
            var salvo=new CometVolley(line.from,target,flight,turn,slot);
            if(clearGap(salvo)) {
                comets[wave]=salvo;
                break;
            }
        }
        return line;
    }

    private boolean clearGap(CometVolley salvo) {
        Vec3 step=salvo.gap.scale(.5);
        var box=net.minecraft.world.phys.AABB.ofSize(salvo.target,.6,1.79,.6);
        for(int i=0;i<10;i++) {
            if(!sky.contains(box.getCenter().add(step).add(0,-.9,0)) ||
                    boss.level().getBlockCollisions(null,box.expandTowards(step)).iterator().hasNext()) return false;
            box=box.move(step);
        }
        return true;
    }

    private void comets(int wave,int age,int rgb,float damage) {
        var salvo=comets[wave];
        if(salvo==null || age>salvo.flight.ticks) return;
        fx.shape(Fx.Kind.COMET,salvo.from,salvo.target,salvo.color(rgb),age);
        if(!boss.showing() && age<=0) for(var p:boss.targets()) {
            if(p.getUUID().equals(marked[wave]))
                boss.personalFx(p).shape(Fx.Kind.SKY_GATE,salvo.target,salvo.target.add(salvo.gap.scale(5)),MINT,1-age);
        }
        if(age<=0) return;
        if(age==salvo.flight.ticks)
            boss.airborne.launch(this,null,wave,damage,salvo.color(rgb)>>>24,salvo.from,salvo.target);
        for(var p:boss.targets())
            if(!struck(p,wave) && salvo.intersects(before(p),body(p),age,
                    StarCatch.watch(p,boss),group(wave),rate(id))) projectile(p,wave,damage);
    }

    private void charge(int tick,int wave,boolean last) {
        int wind=last?34:30, time=last?16:14;
        if(tick==0) {
            approach=boss.position();
            dash=cometDive(wave,wind,last?-.8:wave==0?-2.74:1.22,
                    last?CometVolley.Flight.RIDER:CometVolley.Flight.SUN);
            tell(comets[wave]==null?"离开冲锋线":last?"真身锁定  ·  斜飞进青环":"斜飞进青环，等弹群掠过");
        }
        Vec3 direction=dash.to.subtract(dash.from).normalize();
        int color=last?ROSE:GOLD;
        comets(wave,tick-wind+1,color,last?30:22);
        if(tick<wind) {
            if(tick>=wind-6) boss.setXRot((float)-toDegrees(asin(direction.y)));
            Vec3 feet=approach.lerp(dash.from.add(0,-SADDLE,0),ease(tick/(wind-1.)));
            boss.pose(feet,feet.add(direction),true);
            fx.shape(Fx.Kind.SKY_PATH,dash.from,dash.to,color,last?2.4:1.8);
        } else {
            Vec3 a=boss.position().add(0,SADDLE,0), b=dash.at((tick-wind+1.)/time);
            if(tick==wind) release(a);
            double exit=max(0,tick-wind-time+1)*.22;
            Vec3 feet=sky.clamp(b.add(0,-SADDLE+exit,0),0);
            boss.pose(feet,feet.add(direction),true);
            if(tick<wind+time) {
                boss.setXRot((float)-toDegrees(asin(direction.y)));
                Vec3 tip=boss.position().add(0,SADDLE,0);
                fx.shape(Fx.Kind.SKY_PATH,a,tip,color,-1.6);
                for(var p:boss.targets())
                    if(crosses(before(p),body(p),a,tip,last?2.4:1.8) && boss.hasLineOfSight(p))
                        hit(p,wave,last?30:22);
            } else boss.setXRot(0);
        }
    }
    private void riders() {
        for(int i=0;i<3;i++) {
            int n=t-26*i;
            if(n<0 || n>=40) continue;
            if(n==0) {
                ghosts[i]=cometDive(i,24,i*2*PI/3+.4,CometVolley.Flight.SHADE);
                tell("残骑 "+(i+1)+" / 3  ·  "+(comets[i]==null?"侧飞避开紫线":"穿过弹群再换青环"));
            }
            Ray line=ghosts[i];
            comets(i,n-24+1,LILAC,16);
            if(n==0 || n==24) fx.cue(n==0?Fx.Cue.STAMP:Fx.Cue.HORSE,
                    line.from.add(0,-1,0),line.to.add(0,-1,0),LILAC,realTicks(n==0?24:16));
            if(n<24) fx.shape(Fx.Kind.SKY_PATH,line.from,line.to,LILAC,1.6);
            else sweep(line.at((n-24)/16.),line.at((n-23)/16.),1.6,i,16);
        }
        if(t>=78) charge(t-78,3,true);
    }

    private void wing(int tick,int wave) {
        if(tick==0) {
            approach=boss.position();
            anchor=lock(wave,59);
            tell(wave==0?"向南北斜飞  ·  穿过光翼弹流":"转向东西斜飞  ·  再次换层");
        }
        Vec3 dir=wave==0?new Vec3(1,0,0):new Vec3(0,0,1);
        // The rider crosses the pilot's route. The two light wings span the entire
        // castle perpendicular to the run, including asymmetric outer towers.
        Ray runway=new Ray(sky.clamp(anchor.subtract(dir.scale(32)),0),sky.clamp(anchor.add(dir.scale(32)),0));
        Vec3 a=runway.at((tick-30)/29.), b=runway.at((tick-29)/29.);
        Vec3 left=wave==0?new Vec3(b.x,b.y,sky.minZ()):new Vec3(sky.minX(),b.y,b.z);
        Vec3 right=wave==0?new Vec3(b.x,b.y,sky.maxZ()):new Vec3(sky.maxX(),b.y,b.z);
        Vec3 feet=sky.clamp(b.add(0,-SADDLE,0),0);
        if(tick<30) {
            feet=approach.lerp(feet,ease(tick/29.));
            for(int i=-2;i<=2;i++) {
                Vec3 rail=dir.cross(UP).scale(i*10);
                fx.line(runway.from.add(rail),runway.to.add(rail),ICE,.065);
            }
        }
        boss.pose(feet,feet.add(dir),true);
        if(tick>58) return;
        fx.shape(Fx.Kind.SKY_BLADE,left,right,ICE,tick<30?-1.6:1.6);
        if(tick==30) release(a);
        sweepWing(a,b,dir,tick,wave,false);
    }

    private void sweepWing(Vec3 a,Vec3 b,Vec3 dir,int tick,int wave,boolean clock) {
        fx.shape(Fx.Kind.SKY_WEAVE,a,b,clock?ROSE:GOLD,tick+64*wave);
        if(tick>=30) for(var p:boss.targets()) {
            if(struck(p,wave)) continue;
            Vec3 last=before(p), now=body(p), d=last.subtract(a), e=now.subtract(b);
            if(!clock && crosses(new Vec3(d.dot(dir),d.y,0),new Vec3(e.dot(dir),e.y,0),Vec3.ZERO,Vec3.ZERO,1.6))
                hit(p,wave,20);
            else if(min(abs(d.dot(dir)),abs(e.dot(dir)))<=4+StarWatch.MARGIN+now.distanceTo(last)
                    && Starfall.weave(a,b,wave,tick,pilot(p,wave,last,now,Starfall.THREAD_HIT)))
                projectile(p,wave,clock?22:20);
        }
        if(tick==58) {
            boss.airborne.launch(this,null,wave,clock?22:20,0,a,b);
            if(!clock) BladeFlight.launch(this,wave,ICE,b,dir.cross(UP),b.subtract(a));
        }
    }

    void freeShell(ServerPlayer p,Vec3 center,Vec3 goal,boolean twin,int wave,int tick,float damage) {
        for(int i=0;i<=(twin?1:0);i++) if(tick==Starfall.end(twin,i))
            boss.airborne.launch(this,p,wave,damage,i,center,goal);
    }

    // Each player gets an independent, stationary lock. Only the selected
    // demonstration target projects its shell to the camera.
    private void volley(int tick,int wave,boolean twin) {
        int finish=Starfall.end(twin,twin?1:0);
        if(tick==0) {
            doors.clear();
            tell(twin?"双层倒旋  ·  沿青门飞出两层":"全向合围  ·  斜穿青门");
            var pilots=boss.showing()?List.of(boss.targets().get(0)):boss.targets();
            for(var p:pilots) {
                boss.aim.mark(p,finish);
                Vec3 center=body(p), door=escape(p,wave,twin,false);
                if(door==null) continue; // sealed pocket with no physically reachable route
                doors.put(p.getUUID(),new Ray(center,door));
                if(boss.showing()) boss.range.program.flyThrough(p,door);
            }
        }
        if(tick>finish) return;
        if(tick==Starfall.ARM || twin && tick==22) release(boss.origin());
        for(var p:boss.targets()) {
            var ray=doors.get(p.getUUID());
            if(ray==null) continue;
            var view=boss.personalFx(p);
            view.shape(Fx.Kind.SKY_SHELL,ray.from,ray.to,twin?Starfall.ROSE:Starfall.GOLD,tick+64*wave);
            freeShell(p,ray.from,ray.to,twin,wave,tick,twin?18:14);
            Vec3 now=body(p), last=before(p);
            double dist=now.distanceTo(ray.from);
            double r=Starfall.radius(twin,twin?1:0,tick);
            if(!boss.showing() && dist<r*1.055+Starfall.HIT)
                view.shape(Fx.Kind.SKY_GATE,ray.from,ray.to,MINT,finish-tick);
            if(tick<Starfall.ARM || struck(p,wave)) continue;
            // The shell is hollow. Never treat a missed bullet as a hit on a solid wall.
            if(dist+now.distanceTo(last)+Starfall.HIT+StarWatch.MARGIN<Starfall.radius(twin,0,tick)*.945) continue;
            if(Starfall.shell(ray.from,ray.to,twin,wave,tick,pilot(p,wave,last,now,Starfall.HIT)))
                projectile(p,wave,twin?18:14);
        }
    }

    private Vec3 escape(ServerPlayer p,int wave,boolean twin,boolean pulse) {
        // Bank left and right relative to the pilot at lock time. Try other
        // slants, then level/vertical passages in dense castle interiors.
        double sign=(wave==1?-1:1)*(twin?-1:1);
        double bearing=toRadians(p.getYRot())+PI/2+sign*(wave==2?1.1:.73);
        double[] lengths=pulse?new double[]{9,7}:new double[]{Starfall.GATE_DISTANCE,4,2.8};
        for(double length:lengths) {
            for(double pitch:new double[]{sign*.73,-sign*.73,0,PI/2,-PI/2}) {
                for(int i=0;i<(abs(pitch)>1?1:8);i++) {
                    double angle=bearing+PI/4*(i%2==0?i/2:-(i+1)/2);
                    Vec3 off=radial(angle,cos(pitch)*length).add(0,length*sin(pitch),0);
                    if(clearPath(p,off)) return body(p).add(off);
                }
            }
        }
        return null;
    }
    boolean clearPath(ServerPlayer p,Vec3 delta) { return clearPath(boss,p,delta); }
    static boolean clearPath(ApocalypseKnight boss,ServerPlayer p,Vec3 delta) {
        // The demonstration's temporary deck has spectators underneath it.
        if(boss.showing() && !boss.arena.natural && p.getY()+delta.y<boss.center().y+3) return false;
        if(!boss.arena.flight.contains(p.position().add(delta),0)) return false;
        // Sweep short pieces, so a wall beside a diagonal route does not
        // incorrectly invalidate the entire enclosing box.
        int steps=(int)ceil(delta.length()*2);
        Vec3 step=delta.scale(1./steps);
        var box=p.getBoundingBox().expandTowards(step);
        for(int i=0;i<steps;i++)
            if(boss.level().getBlockCollisions(p,box.move(step.scale(i))).iterator().hasNext()) return false;
        return true;
    }

    private void clock() {
        int wave=t<66?0:1, n=wave==0?t:t-66, wind=wave==0?32:18;
        if(n==0) {
            anchor=sky.clamp(lock(wave,wind+34),0);
            tell(wave==0?"双钟交错  ·  向南北斜飞穿过青菱":"钟刃换轴  ·  转向东西斜飞");
        }
        if(n>=wind+34) return;
        if(n==wind) release(anchor);
        Vec3 x=new Vec3(1,0,0), z=new Vec3(0,0,1);
        Vec3 across=wave==0?x:z, side=wave==0?z:x;
        // Phase five keeps the old braided columns. Both rotating hands now
        // share their damage cap, and replace the old horizontal blade.
        int elapsed=n-wind;
        if(elapsed<29) {
            Vec3 a=anchor.add(across.scale(-32+64*max(0,elapsed)/29.));
            Vec3 b=anchor.add(across.scale(-32+64*max(0,elapsed+1)/29.));
            sweepWing(a,b,across,max(0,30+elapsed),wave,true);
        }
        double tilt=wave==0?PI/8:-PI/8;
        Vec3 slope=across.scale(cos(tilt)).add(UP.scale(sin(tilt)));
        double step=(wave==0?1:-1)*PI/34;
        // Each diameter sweeps a half turn on its own plane. The red hand passes
        // through both poles while the violet one cuts through a banked equator.
        clockHand(across,UP,step,n,wind,wave,ROSE);
        clockHand(side,slope,-step,n,wind,wave,LILAC);
        if(n<wind) for(int i=0;i<4;i++) {
            Vec3 lateral=side.scale((i&1)==0?1:-1), rise=UP.scale(i<2?1:-1);
            Vec3 gap=anchor.add(lateral.add(rise).scale(3.5));
            if(!sky.contains(gap.add(0,-.9,0))) continue;
            Vec3 top=rise.subtract(lateral).scale(.72);
            for(int sign:new int[]{-1,1}) {
                Vec3 corner=gap.add(across.scale(sign*.9));
                fx.line(corner,gap.add(top),MINT,.105);
                fx.line(corner,gap.subtract(top),MINT,.105);
            }
            fx.dot(anchor.lerp(gap,.46+.47*(n%10)/10.),.19,MINT);
        }
    }

    private void clockHand(Vec3 u,Vec3 v,double step,int n,int wind,int wave,int color) {
        double angle=step*max(0,n-wind+1);
        Vec3 arm=n==wind+33?u.reverse():u.scale(cos(angle)).add(v.scale(sin(angle)));
        BladeFlight.draw(fx,sky.bounds(),anchor,arm,false,color,n<wind?-1.65:1.65);
        if(n<wind) {
            // Tracer pairs preview the full swept plane, including its direction of rotation.
            for(int j=0;j<4;j++) {
                double a=step*34*(n-j)/(double)wind;
                Vec3 offset=u.scale(7*cos(a)).add(v.scale(7*sin(a)));
                fx.dot(anchor.add(offset),.26-j*.05,color);
                fx.dot(anchor.subtract(offset),.26-j*.05,color);
            }
            return;
        }
        Vec3 normal=u.cross(v);
        for(var p:boss.targets()) {
            Vec3 start=before(p).subtract(anchor), end=body(p).subtract(anchor);
            if(clockCrosses(start,end,u,v,normal,angle-step,step)) hit(p,wave,22);
        }
        if(n==wind+33) {
            // Break the axle after the half-turn. Each hand keeps a tangential
            // component and travels outwards, leaving a widening lane at the hub.
            Vec3 velocity=u.scale(1.8).add(v.scale(copySign(1.1,step)));
            BladeFlight.launch(this,wave,color,anchor,u,velocity);
            BladeFlight.launch(this,wave,color,anchor,u.reverse(),velocity.reverse());
        }
    }

    // In the moving frame the blade is the origin in (side, altitude). Sweep a
    // chord of that projected path, not just the two instantaneous blade poses.
    // Bound its deviation by max |side''| / (8 * subdivisions²) even at far towers.
    static boolean clockCrosses(Vec3 a,Vec3 b,Vec3 u,Vec3 v,Vec3 normal,double from,double step) {
        double error=(step*step*max(a.length(),b.length())+2*abs(step)*a.distanceTo(b))/8;
        int count=max(1,(int)ceil(sqrt(error/.01)));
        double radius=1.65+error/(count*count);
        Vec3 last=null;
        for(int j=0;j<=count;j++) {
            double f=j/(double)count, angle=from+step*f;
            Vec3 p=a.lerp(b,f);
            Vec3 next=new Vec3(p.dot(v)*cos(angle)-p.dot(u)*sin(angle),p.dot(normal),0);
            if(j>0 && crosses(last,next,Vec3.ZERO,Vec3.ZERO,radius)) return true;
            last=next;
        }
        return false;
    }

    private void pulse(boolean finalBell) {
        int first=finalBell?60:44, second=finalBell?106:88;
        if(t>second) return;
        boolean inside=(t<=first)==finalBell;
        int end=t<=first?first:second;
        double radius=finalBell?6:5;
        if(t==0 || t==first+1) tell(inside?"穿过星带  ·  飞入球心":"沿青环飞出星带");
        var pilots=boss.showing()?List.of(boss.targets().get(0)):boss.targets();
        for(var p:pilots) {
            if(t==0) {
                Vec3 goal=escape(p,0,finalBell,true);
                if(goal==null) continue;
                Ray route=finalBell?new Ray(goal,body(p)):new Ray(body(p),goal);
                doors.put(p.getUUID(),route);
                boss.aim.mark(p,first);
            }
            Ray route=doors.get(p.getUUID());
            if(route==null) continue;
            Vec3 center=route.from, target=inside?center:route.to;
            if(boss.showing() && (t==0 || t==first+1)) boss.range.program.flyThrough(p,target);
            double distance=body(p).distanceTo(center);
            Fx view=boss.personalFx(p);
            int color=inside?MINT:finalBell?ROSE:GOLD;
            view.shape(Fx.Kind.SKY_BELT,center,route.to,finalBell?ROSE:GOLD,t);
            if(t==second) boss.airborne.launch(this,p,1,finalBell?28:22,0,center,route.to);
            if(!boss.showing() && (inside?distance>radius-1.5:distance<radius+1.5))
                view.shape(Fx.Kind.SKY_GATE,inside?route.to:center,target,MINT,end-t);
            int wave=t<=first?0:1;
            if(t>=Starfall.ARM && !struck(p,wave)) {
                Vec3 last=before(p), now=body(p);
                if(abs(distance-radius)<=1.6+StarWatch.MARGIN+last.distanceTo(now)
                        && Starfall.belts(center,route.to,finalBell,t,pilot(p,wave,last,now,1.16)))
                    projectile(p,wave,finalBell?28:22);
            }
            view.shape(Fx.Kind.SKY_SPHERE,center,null,color,radius);
            view.shape(Fx.Kind.SKY_SPHERE,center,null,inside?LILAC:color,
                    inside?radius+(end-t)*.27:max(.1,radius*(1-(end-t)/(double)(end==first?first:second-first))));
            if((end-t)%5==0 && !boss.showing()) {
                boolean safe=inside?distance<=radius:distance>radius;
                double delta=center.y-body(p).y;
                String arrow=inside && !safe && abs(delta)>3?(delta>0?"↑ 上升  ":"↓ 下降  "):"";
                boss.hint(p,(safe?"§a✓ ":"§c⚠ ")+arrow+(inside?"飞入青色球心":"飞离光球")+"   "+(realTicks(end-t)/20.)+"s");
            }
            if(t==end) {
                view.burst(center,color);
                if(inside?distance>radius:distance<=radius) hit(p,t==first?0:1,finalBell?28:22);
            }
        }
        if(t==first) group(0).finish();
        if(t==end) release(boss.origin());
    }
}
