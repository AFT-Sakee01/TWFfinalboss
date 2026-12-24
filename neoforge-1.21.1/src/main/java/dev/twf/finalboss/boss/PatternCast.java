package dev.twf.finalboss.boss;

import dev.twf.finalboss.boss.armor.stars.StarCatch;
import dev.twf.finalboss.boss.armor.stars.StarVolley;

import static dev.twf.finalboss.boss.PatternGeometry.*;
import static java.lang.Math.PI;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.registries.BuiltInRegistries;

/** All of one move's tell, impact and interactive state live for exactly the lifetime of its cast. */
final class PatternCast extends Cast {
    static final int WALL_DAMAGE=20, PIN_DAMAGE=18;
    private static final int GOLD = 0xffbc39, ICE = 0x8aecff, RED = 0xff493b,
            GREEN = 0x6aff93, PURPLE = 0xca74ff, WHITE = 0xfff5db;
    private final Map<UUID, Integer> contacts = new HashMap<>();
    private final Vec3 center;
    private final int r;
    private final Move move;
    private Fx fx;
    private boolean draw;

    private interface Move {
        void step();
        default void strike(ServerPlayer player, int key) {}
        default boolean block(ServerPlayer player) { return false; }
    }

    PatternCast(ApocalypseKnight boss, int id) {
        super(boss, id);
        center = boss.center();
        r = boss.radius();
        move = switch (id) {
            case 1, 2, 101 -> new Wall();
            case 3 -> new Shield();
            case 4, 104 -> new Plunge();
            case 5, 6 -> new Guard();
            case 7, 107 -> new Pins();
            case 8, 108 -> new Eclipse();
            case 9 -> new Reins();
            case 10 -> this::wind;
            case 11 -> new Flag();
            case 12 -> this::tremor;
            case 13 -> new Stars();
            case 14 -> this::clock;
            case 15 -> new Hooves();
            case 16 -> new Thorns();
            case 17 -> new Silence();
            case 18 -> new Riders();
            default -> throw new IllegalArgumentException("No tower pattern " + id);
        };
    }

    @Override String name() {
        return switch (id) {
            case 1 -> "金枪铁幕";
            case 2 -> "踏夜奔袭";
            case 3 -> "回旋刃盾";
            case 4 -> "终钟坠击";
            case 5 -> "拔枪横扫";
            case 6 -> "铁壁反刺";
            case 7 -> "暮色钉枪";
            case 8 -> "黑日巡天";
            case 9 -> "断缰";
            case 10 -> "北风号角";
            case 11 -> "血誓军旗";
            case 12 -> "空心钟震";
            case 13 -> "灾星回礼";
            case 14 -> "黄昏钟盘";
            case 15 -> "旧路索命";
            case 16 -> "荆棘冠冕";
            case 17 -> "王令肃静";
            case 18 -> "天启·四骑同征";
            case 101 -> "十字铁幕";
            case 104 -> "裂钟坠击";
            case 107 -> "三角雷牢";
            case 108 -> "双蚀交替";
            default -> throw new IllegalStateException();
        };
    }

    @Override void tick() {
        fx = boss.fx();
        draw = t % 2 == 0;
        KnightOrbit.fly(boss,id,t);
        move.step();
    }

    @Override boolean impact(ServerPlayer p,int key,DamageSource source,float amount) {
        if(t==0 || boss.siteOf(p)!=0) return false;
        if(move instanceof Flag flag && (key==RIDER || key==0) && flag.remaining>0
                && flag.fire.add(t,p,source,amount)) {
            fx.burst(flag.stake.add(0,1,0),RED);
            if(flag.fire.ready()) {
                flag.remaining=0;
                flag.last=p;
                boss.hint("§a血旗已焚 · 反噬骑士");
            }
            // A weak burning arrow can still cut the flag like a normal hit.
            return key==0 && flag.remaining==0;
        }
        if(move instanceof Reins reins && key==RIDER && t<100 && reins.blast.add(t,p,source,amount)) {
            fx.burst(boss.origin(),GOLD);
            if(reins.blast.ready()) boss.hint("§a爆炸崩缰 · 即将破甲");
        }
        return false;
    }
    @Override boolean block(ServerPlayer p, DamageSource source) { return move.block(p); }
    @Override void strike(ServerPlayer p, int key) { move.strike(p, key); }

    private Vec3 foot() { return boss.clamp(boss.focus().position(), 0); }
    private Vec3 at(double x, double z) { return center.add(x, 0, z); }
    private void fly(Vec3 pos) { boss.pose(pos, foot(), true); }
    private void stand() { boss.pose(boss.position(), foot(), false); }
    private void leave() { finish(boss.position(), 0, false); }
    private void chime(Vec3 point, float pitch) { boss.sound(point, SoundEvents.BELL_BLOCK, pitch); }
    private void cast(Fx.Cue kind,Vec3 destination,int rgb,int duration) {
        fx.cue(kind,boss.origin(),destination,rgb,duration);
    }

    private void hit(ServerPlayer p, int group, int damage) {
        hit(p,group,damage,null);
    }

    private void hit(ServerPlayer p,int group,int damage,StarVolley volley) {
        int bit = 1 << group;
        int mask = contacts.getOrDefault(p.getUUID(), 0);
        if ((mask & bit) == 0 && damage > 0) {
            contacts.put(p.getUUID(), mask | bit);
            if(volley==null) boss.hurtPlayer(p,damage);
            else {
                var watch=StarCatch.watch(p,boss);
                if(watch!=null) watch.hit(volley);
                boss.hurtProjectile(p,damage);
            }
        }
    }

    private final class Wall implements Move {
        final double[] first=gaps(r), rear=id==101?trailingGaps(r,first):new double[0];
        final boolean low=id==2;
        final int windup=id==101?CROSS_LAUNCH:wallLaunch(low), duration=id==101?SpearFlight.CROSS:wallDuration(low,r);
        Set<UUID> struck;
        CastleGate gate;

        @Override public void strike(ServerPlayer p,int key) {
            if(gate!=null) gate.strike(p,key);
        }

        private Vec3 point(boolean second,double lane,double advance) {
            return second ? at(-advance,lane) : at(lane,advance);
        }

        private void row(int pass,int age,boolean trailing) {
            boolean second=pass==1;
            double[] openings=trailing?rear:first;
            double half=trailing?1.4:2;
            // Form the rear rack only after the first has cleared the launch line.
            // The advanced wall has fourteen ticks of visible rack before the second release.
            int release=windup+(trailing?SpearFlight.CROSS:0);
            int form=trailing?windup+1:WALL_FORM;
            boolean mutable=gate!=null && trailing==(id==101);
            int color=trailing?(second?PURPLE:ICE):(second?ICE:GOLD);
            if (age==release) {
                Vec3 start=point(second,0,-r);
                chime(start,trailing?1.8f:1.5f);
                boss.sound(start,low?SoundEvents.HORSE_GALLOP:SoundEvents.TRIDENT_RIPTIDE_3.value(),trailing?1.13f:.81f);
            }
            if (age==form-WALL_FORM || age==form || low && age==release || mutable && age>=form && age<=release) {
                double left=-r;
                for (int i=0;i<=openings.length;i++) {
                    double right=i==openings.length?r:openings[i]-half;
                    if (right>left) {
                        Vec3 a=point(second,left,-r), b=point(second,right,-r);
                        if (age<form) cast(Fx.Cue.BOLT,a.lerp(b,.5).add(0,low?.42:1,0),color,WALL_FORM);
                        else if (mutable) gate.span(left,right,color,form,struck);
                        else if (age==form) {
                            int ttl=release-form+duration;
                            if (low) fx.cue(Fx.Cue.HOOF,a,b,color,ttl);
                            else boss.spears.fire(new Fx.Path(Fx.Cue.VOLLEY,a,b,color,ttl),struck);
                        } else {
                            double lane=(left+right)*.5;
                            fx.cue(Fx.Cue.HORSE,point(second,lane,-r),point(second,lane,r),ICE,duration);
                        }
                    }
                    left=right+2*half;
                }
            }
            int elapsed=age-release;
            if (elapsed<0 || elapsed>=duration) return;
            double prev=-r+wallTravel(r,duration,elapsed), pos=-r+wallTravel(r,duration,elapsed+1);
            for (ServerPlayer p:boss.targets()) {
                Vec3 d=p.position().subtract(center);
                double lane=second?d.z:d.x;
                if (low && d.y>.45 || mutable && gate.extra(lane) || struck.contains(p.getUUID())) continue;
                boolean gap=open(lane,openings,half);
                var group=low?null:OuterSpears.group(struck);
                if (!gap && swept(second?-d.x:d.z,prev,pos,.5) && struck.add(p.getUUID()))
                    hit(p,pass,low?16:WALL_DAMAGE,group);
                else if(group!=null) {
                    var watch=StarCatch.watch(p,boss);
                    if(watch==null) continue;
                    double side=lane;
                    for(double x:openings) if(Math.abs(lane-x)<=half) side=x+Math.copySign(half,lane-x);
                    if(!mutable || !gate.extra(side))
                        watch.rack(group,trailing?1:0,point(second,side,prev),point(second,side,pos),duration-elapsed-1);
                }
            }
        }

        @Override public void step() {
            int pass=id==101 && t>=CROSS_PASS?1:0;
            int age=t-CROSS_PASS*pass;
            if (low) {
                double z=-r+wallTravel(r,duration,age-windup+1);
                fly(at(-r-12,z).add(0,8,0));
            } else {
                double turn=id==101?Math.max(0,Math.min(1,(t-windup)/(double)(CROSS_PASS-windup))):0;
                fly(center.add(radial((turn-1)*PI/2,r+12)).add(0,10,0));
            }
            if (age==0) {
                struck=new OuterSpears.Contacts();
                if(!low && boss.arena.natural && r==TowerArena.MAIN_RADIUS)
                    gate=new CastleGate(boss,pass,id==101,windup+(id==101?SpearFlight.CROSS:0),
                            first,id==101?rear:trailingGaps(r,first));
                boss.sound(boss.position(),SoundEvents.RAID_HORN.value(),pass==1?1.3f:.82f);
            }
            if(gate!=null) gate.step(age);
            row(pass,age,false);
            if (rear.length>0) row(pass,age,true);
            if (id==101?t==2*CROSS_PASS-1:age==windup+wallBeat(low,r)-1) finish();
        }
    }

    private final class Shield implements Move {
        final StarVolley flight=new StarVolley();
        double z;
        final int leg=shieldTravel(r), turn=SHIELD_START+leg, recall=turn+SHIELD_PAUSE;
        final int backTicks=shieldReturn(r), last=recall+backTicks+SHIELD_CATCH-1;
        @Override public void step() {
            if (t == 0) {
                z = foot().z - center.z;
                // The shield can travel diagonally to the freshly locked lane.
                fly(boss.arrivedFor(id)?boss.position():at(-r - 12, z).add(0, 8, 0));
                fx.cue(Fx.Cue.SHIELD,boss.shieldSocket(),at(-r,z).add(0,1,0),ICE,SHIELD_START);
            }
            // At the far lip the blade folds into a smaller green gem and arcs above the players.
            if (t>=turn && t<recall) fx.shape(Fx.Kind.ORB,at(r,z).add(0,1,0),null,GREEN,.61);
            boolean back=t>=recall;
            int age=t-(back?recall:SHIELD_START), span=back?backTicks:leg;
            if (age>=0 && age<span) {
                double u=(age+1.0)/span;
                Vec3 from=shield(center,r,z,age/(double)span,back);
                Vec3 to=shield(center,r,z,u,back);
                if (age==0) boss.sound(from,back?SoundEvents.TRIDENT_RETURN:SoundEvents.TRIDENT_THROW.value(),1);
                Vec3 disc=to.add(0,1+(back?2.3*Math.sin(PI*u):0),0);
                fx.shape(Fx.Kind.ORB,disc,null,back?GREEN:ICE,back?.61:.89);
                if (back) {
                    if (age==span-1) fx.cue(Fx.Cue.DRAW,disc,boss.shieldSocket(),GREEN,SHIELD_CATCH);
                } else {
                    for(ServerPlayer p:boss.targets()) {
                        if(contacts.containsKey(p.getUUID())) continue;
                        if(segment(p.position(),from,to)<=.9) hit(p,0,18,flight);
                        else {
                            var watch=StarCatch.watch(p,boss);
                            if(watch!=null) watch.flat(flight,0,from.add(0,1,0),disc,.9,span-age-1);
                        }
                    }
                    if(age==span-1) flight.finish();
                }
            }
            if (t == last) finish();
        }
    }

    // Same discontinuity limits as KnightAim. A warp or a tower transfer never counts as a stride.
    private static double stride(Vec3 from, Vec3 to) {
        if (Math.abs(from.y-to.y)>2) return -1;
        double step=distance(from,to);
        return step<=.9 ? step : -1;
    }

    private final class Plunge implements Move {
        Vec3 origin, locked, previous;
        ServerPlayer victim;
        final int lock=plungeLock(id), launch=plungeLaunch(id), impact=plungeImpact(id);
        boolean escaped;

        @Override public void step() {
            if (t == 0) {
                origin = center.add(0, 18, -4);
                fly(origin);
            }
            if (t <= lock) locked = foot();
            if (t == lock) {
                victim=boss.focus();
                previous=victim.position();
                chime(locked, 1.45f);
                boss.hint(victim,id==104?"§6裂钟锁定 · 斜撤三格外，闪避破甲":"§6终钟锁定 · 脱离三格，闪避破甲");
            } else if (t > lock && victim!=null) {
                Vec3 feet=victim.position();
                if (!boss.targets().contains(victim) || !victim.isAlive() || boss.siteOf(victim)!=0
                        || !boss.arena.contains(0,feet) || stride(previous,feet)<0) victim=null;
                escaped=victim!=null && plunge(feet,locked)==0;
                previous=feet;
            }
            if (t==launch) fx.cue(Fx.Cue.PLUNGE,origin,locked,GOLD,PLUNGE_FLIGHT);
            if (t>=launch) fly(trajectory(Fx.Cue.PLUNGE,origin,locked,(t-launch+1)/(double)PLUNGE_FLIGHT));
            if (draw) {
                if (t<launch) fx.shape(Fx.Kind.LANCE,boss.origin(),locked,GOLD,1+t/(double)launch);
                // The sign asks Conjuration for four short golden fins on the same three-block crater.
                if (t>=lock) fx.dive(boss.origin(),locked,id==104?-3:3,(t-lock)/(double)(impact-lock));
            }
            if (t == impact) {
                chime(locked, escaped ? .78f : .52f);
                fx.crash(trajectory(Fx.Cue.PLUNGE,origin,locked,1-1./PLUNGE_FLIGHT),locked,GOLD,id==104?36:32);
                boss.sound(locked,SoundEvents.GENERIC_EXPLODE.value(),.64f);
                fx.cue(Fx.Cue.SHOCK,locked,locked.add(3,0,0),GOLD,12);
                if (escaped) {
                    Vec3 shoulder=victim.position().add(0,1.15,0);
                    fx.cue(Fx.Cue.LINK,shoulder,boss.origin(),GREEN,6);
                    fx.burst(shoulder,GREEN);
                    boss.hint("§a完美闪避 · 骑士破甲 ×1.5");
                }
                for (ServerPlayer p : boss.targets()) hit(p, 0, plunge(p.position(),locked));
                if (id==104) boss.aftershock.cross(locked);
                finish(boss.clamp(locked, 1), escaped ? 120 : 80, escaped);
            }
        }
    }

    private final class Guard implements Move {
        Vec3 face, start;
        int thrust = -1;
        boolean flanked;

        @Override public boolean block(ServerPlayer p) {
            if (id != 6 || face == null || thrust >= 0 || t >= GUARD_TICKS || flanked) return false;
            if (p.position().subtract(start).dot(face) <= 0) {
                flanked = true;
                return false;
            }
            thrust = t + COUNTER_DELAY;
            boss.counter(t);
            return true;
        }

        @Override public void step() {
            if (t == 0) {
                stand();
                if (id==6) boss.counter(-1);
                start = boss.position();
                face = direction(start, foot());
            }
            if (id == 5) {
                if (t == SWEEP_HIT) {
                    boss.sound(start, SoundEvents.PLAYER_ATTACK_SWEEP, .84f);
                    for (ServerPlayer p : boss.targets()) {
                        Vec3 delta = p.position().subtract(start);
                        if (delta.horizontalDistance() <= 4 && delta.dot(face) >= .5 * delta.horizontalDistance())
                            hit(p, 0, 20);
                    }
                    leave();
                }
            } else if (flanked || thrust < 0 && t == GUARD_TICKS-1) {
                leave();
            } else if (thrust < 0) {
                // Guard and sweep are read from the weapon pose, without a floor marker.
            } else if (t <= thrust) {
                Vec3 tip = start.add(face.scale(5));
                if (t==thrust-COUNTER_DELAY+1) cast(Fx.Cue.DRAW,start.add(0,1,0),ICE,COUNTER_DELAY-5);
                if (t == thrust) {
                    fx.cue(Fx.Cue.LINK,start.add(0,1,0),tip.add(0,1,0),ICE,5);
                    boss.sound(start, SoundEvents.TRIDENT_THROW.value(), .82f);
                    for (ServerPlayer p : boss.targets()) if (segment(p.position(), start, tip) <= .85) hit(p, 0, 24);
                    if (!contacts.isEmpty()) leave();
                }
            } else if (t == thrust + 30) leave();
        }
    }

    private final class Pins implements Move {
        final List<Set<UUID>> salvoHits=new ArrayList<>();
        final Vec3[] pin = new Vec3[3], sockets = new Vec3[3];
        // The normal pair of links starts charging as the third pin lands.
        // The reinforced triangle still has its full clasp-breaking window.
        final int link=id==7?64+PIN_TICKS:88, discharge=id==7?link+24:118;
        int broken = -1;

        @Override public void strike(ServerPlayer player, int key) {
            if (id == 107 && broken < 0 && key >= 0 && key < 3 && t >= PIN_TICKS + key * 32 && t < discharge) {
                broken = key;
                boss.sound(pin[key], SoundEvents.CHAIN_BREAK, 1);
                boss.fx().burst(pin[key], GREEN);
            }
        }

        @Override public void step() {
            for (int i = 0; i < 3; i++) {
                int age = t - i * 32;
                if (age < 0 || broken == i) continue;
                if (age == 0) {
                    pin[i] = boss.aim.lock(i,5,0,PIN_TICKS);
                    sockets[i]=boss.origin();
                    fx.cue(Fx.Cue.PIN,sockets[i],pin[i],PURPLE,PIN_TICKS);
                    salvoHits.add(CastleBarrage.send(boss,sockets[i],i,id==107));
                    boss.sound(boss.origin(), SoundEvents.TRIDENT_THROW.value(), 1);
                }
                Vec3 point = pin[i];
                if (age == PIN_TICKS) {
                    boss.sound(point, SoundEvents.TRIDENT_HIT_GROUND, .85f);
                    fx.crash(trajectory(Fx.Cue.PIN,sockets[i],point,1-1./PIN_TICKS),point,PURPLE,23);
                    for (ServerPlayer p : boss.targets())
                        if (distance(p.position(), point) <= 1.5 && salvoHits.get(i).add(p.getUUID()))
                            hit(p,i,PIN_DAMAGE,OuterSpears.group(salvoHits.get(i)));
                }
                if (age >= PIN_TICKS && id == 107 && broken < 0 && t < discharge)
                    boss.target(i, point, GOLD, "电弧扣环");
                if (draw && age>=PIN_TICKS) fx.shape(Fx.Kind.SIGIL,point,null,PURPLE,-1.5);
            }
            if (t < link) return;
            for (int i = 0; i < (id == 107 ? 3 : 2); i++) {
                int j = (i + 1) % 3;
                if (broken == i || broken == j) continue;
                Vec3 a = pin[i], b = pin[j];
                if (draw) fx.strip(a, b, 1, t < discharge ? RED : PURPLE);
                if (t == discharge) {
                    fx.line(a.add(0, .8, 0), b.add(0, .8, 0), WHITE, .55);
                    for (ServerPlayer p : boss.targets()) if (segment(p.position(), a, b) <= .5) hit(p, 3, 20);
                }
            }
            if (t == discharge) {
                boss.sound(pin[2], SoundEvents.LIGHTNING_BOLT_IMPACT, 1.4f);
                if (id == 7 || broken >= 0) { finish(); return; }
            }
            if (id == 107 && broken < 0 && draw) {
                for (int i = 1; i < 8; i++) {
                    double u = i / 8.0;
                    fx.line(pin[0].lerp(pin[1], u), pin[0].lerp(pin[2], u), t < discharge ? PURPLE : RED);
                }
            }
            if (t == 138) {
                for (ServerPlayer p : boss.targets())
                    if (inside(p.position(), pin[0], pin[1], pin[2])) hit(p, 4, 28);
                fx.burst(pin[0].add(pin[1]).add(pin[2]).scale(1.0 / 3), PURPLE);
                finish();
            }
        }
    }

    /** Sweep toward the interior. A second player's nearest shadow may be different. */
    private final class Eclipse implements Move {
        private final int firstHit=id==8?20:10;
        private final Map<UUID,Charge> charges=new HashMap<>();
        private final Vec3 sun=center.add(0,7,-r+1), moon=center.add(r-1,6,0);

        private final class Charge {
            Vec3 previous;
            double walked;

            void sample(Vec3 feet) {
                if (previous!=null) {
                    double step=stride(previous,feet);
                    walked=step<0 ? 0 : walked+step;
                }
                previous=feet;
            }
        }

        private void pulse(ServerPlayer p,boolean day,int next) {
            Charge charge=charges.computeIfAbsent(p.getUUID(),ignored->new Charge());
            Vec3 feet=p.position(), top=day?sun:moon;
            if (day) charge.sample(feet);
            // The ten-tick opener asks for half a normal pulse. Each pulse spends its entire charge.
            int goal=next==10 ? 1 : 2;
            boolean ready=day ? charge.walked+1e-6>=goal : p.isShiftKeyDown() || p.isBlocking();
            int color=ready?GREEN:day?GOLD:ICE;
            Vec3 crown=feet.add(0,p.getBbHeight()+.34,0);
            if (draw) {
                Fx personal=boss.personalFx(p);
                double fraction=ready?1:day?charge.walked/goal:0;
                double angle=t*.37;
                personal.ring(crown,.26+.48*fraction,color);
                personal.dot(crown.add(.67*Math.cos(angle),0,.67*Math.sin(angle)),.11+.09*fraction,color);
                if (next-t<=6) personal.line(top,crown,color,.044+.015*(6-next+t));
            }
            if (t%4==0 || t==next || t==51) {
                String action=day ? "日蚀 · 移动 "+goal+" 格 "+(ready?100:(int)(100*charge.walked/goal))+"%"
                        : "月蚀 · 潜行或举盾";
                boss.hint(p,(ready?"§a":day?"§6":"§b")+action+(ready?"  ✓":"")+"  "+(next-t+1)/2/10.0+" 秒");
            }
            if (t!=next) return;
            charge.walked=0;
            if (ready) {
                fx.shape(Fx.Kind.LANCE,top,crown,GREEN,1);
                fx.burst(crown,GREEN);
            } else {
                Celestial.flare(fx,top,feet,day);
                hit(p,t/20,10);
            }
        }

        @Override public void step() {
            boolean split=id==108;
            int end=split?90:60;
            if (t==0) {
                fly(at(0,-r-12).add(0,12,0));
                cast(Fx.Cue.SOLAR,sun,GOLD,split?60:end+1);
            }
            if (t==firstHit) chime(center,1);
            if (split && t==MOON_RISE) {
                cast(Fx.Cue.LUNAR,moon,ICE,end+1-MOON_RISE);
                chime(center,1.7f);
            }
            if (split && t==60) chime(center,.7f);
            // The two bodies overlap visually. Give the full beat after the last solar hit to brace.
            int next=firstHit+20*Math.max(0,(t-firstHit+19)/20);
            for (var p:boss.targets()) pulse(p,!split || next<=50,next);
            if (t==end) finish();
        }
    }

    private final class Reins implements Move {
        final WardCharge blast=new WardCharge(WardCharge.BLAST);
        final Vec3[] posts = new Vec3[2];
        Vec3 start, end;

        @Override public void step() {
            if (t == 0) {
                Vec3 d = foot().subtract(center);
                // Choose the tower side on takeoff. A late sidestep cannot teleport the mount across the roof.
                double sign = (boss.arrivedFor(id)?boss.getZ()-center.z:d.z)>=0?1:-1;
                Vec3 base = boss.clamp(foot().add(0, 0, -sign * 1.7), 3);
                posts[0] = base.add(2, 0, 0);
                posts[1] = base.add(-2, 0, 0);
                start = at(boss.arrivedFor(id)?boss.getX()-center.x:d.x, sign * (r + 12));
                fly(start.add(0, 8, 0));
                for (var post:posts) cast(Fx.Cue.BOLT,post,PURPLE,7);
            }
            if (t < 100) {
                boolean caught = blast.ready();
                if (t%10==0 && !caught) boss.hint("绕柱挂缰或打出爆炸伤害 "+blast.progress());
                for (Vec3 post : posts) {
                    boolean active = segment(post, start, foot()) <= .88
                            && foot().subtract(post).dot(direction(start, post)) >= .3;
                    caught |= active;
                    if (draw && t>=7) {
                        fx.line(post, post.add(0, 2.5, 0), active ? GREEN : PURPLE, .65);
                        fx.ring(post, .88, active ? GREEN : WHITE);
                    }
                }
                if (draw) {
                    fx.line(boss.origin(), foot().add(0, .8, 0), GOLD, .15);
                    fx.line(start, foot(), caught ? GREEN : GOLD, .18);
                }
                if (t == 99) {
                    if (caught) {
                        chime(foot(), .6f);
                        fx.burst(foot(), GREEN);
                        finish(boss.landing(), 100, true);
                        return;
                    }
                    end = foot().add(direction(start, foot()).scale(r * 2));
                }
            } else {
                if (t==100) cast(Fx.Cue.LINK,start,RED,30);
                if (draw) fx.shape(Fx.Kind.LANCE,start,end,RED,.75);
                if (t == 129) {
                    fx.line(start, end, GOLD, .68);
                    for (ServerPlayer p : boss.targets()) if (segment(p.position(), start, end) <= 1.5) hit(p, 0, 24);
                    finish();
                }
            }
        }
    }

    private void wind() {
        if (t == 0) {
            fly(at(0, -r - 12).add(0, 9, 0));
            boss.sound(center, SoundEvents.RAID_HORN.value(), .72f);
        }
        if (t==0) cast(Fx.Cue.WAVE,at(0,-r).add(0,1,0),ICE,8);
        if (draw && t>=8) fx.shape(Fx.Kind.WIND,center,null,ICE,r);
        if (t >= WIND_START) for (ServerPlayer p : boss.targets()) {
            if (!boss.demo() && !p.isShiftKeyDown()) {
                // Ground drag is ~0.55 per tick. Feed sustained wind, not a 3-block teleport.
                p.push(0, 0, p.onGround() ? .068 : .014);
                p.hurtMarked = true;
            }
            if (p.getZ() >= center.z + r - 2) hit(p, 0, 20);
        }
        if (t == WIND_LENGTH-1) finish();
    }

    private final class Flag implements Move {
        final WardCharge fire=new WardCharge(WardCharge.FIRE);
        int remaining = 2;
        Vec3 stake;
        ServerPlayer last;

        @Override public void strike(ServerPlayer p, int key) {
            if (key == 0 && remaining > 0) {
                last = p;
                boss.sound(stake, SoundEvents.SHIELD_BLOCK, remaining == 2 ? 1 : 1.5f);
                remaining--;
            }
        }

        @Override public void step() {
            if (t == 0) {
                stand();
                Vec3 face = direction(boss.position(), foot());
                stake = boss.clamp(boss.position().add(-face.z * 2, 0, face.x * 2), 1);
                if (r>10 && distance(stake,foot())>10)
                    stake=boss.clamp(foot().add(direction(foot(),stake).scale(10)),1);
                cast(Fx.Cue.LINK,stake,RED,9);
            }
            if (remaining == 0) {
                fx.burst(stake, RED);
                boss.fixed(last, 20);
                leave();
                return;
            }
            if (draw) fx.shape(Fx.Kind.FLAG,stake,null,RED,t/80.);
            boss.target(0, stake, RED, "击断军旗 ×" + remaining+" · 火焰 "+fire.progress());
            if (t%10==0) boss.hint("击断军旗或用火焰打骑士、军旗 "+fire.progress());
            if (t == 79) {
                boss.heal(30);
                fx.burst(boss.position(), GREEN);
                leave();
            }
        }
    }

    private void tremor() {
        if (t == 0) { stand(); cast(Fx.Cue.LINK,boss.position(),GOLD,12); }
        Vec3 p = boss.position();
        if (t==0) fx.cue(Fx.Cue.SHOCK,p,p.add(3,0,0),GOLD,TREMOR_HIT);
        int outer=outerBell(r), delay=bellDelay(r);
        CastleRites.hollow(boss,t,p,outer,delay);
        if (t==TREMOR_HIT+1) fx.cue(Fx.Cue.HOLLOW,p,p.add(outer,0,0),ICE,delay);
        if (t == TREMOR_HIT || t == TREMOR_HIT+1+delay) {
            boolean inner = t == TREMOR_HIT;
            boss.sound(p, SoundEvents.WARDEN_SONIC_BOOM, inner ? 1.4f : .88f);
            fx.crash(p.add(0,.84,0),p,inner?GOLD:ICE,18);
            for (ServerPlayer player : boss.targets()) {
                double d = distance(p, player.position());
                if (inner ? d <= 3 : d > 3 && d <= outer) hit(player, inner ? 0 : 1, inner ? 16 : 24);
            }
        }
        if (t == TREMOR_HIT+1+delay) leave();
    }

    private final class Stars implements Move {
        final StarVolley[] flight={new StarVolley(),new StarVolley(),new StarVolley()};
        final int travel=3*r, back=5, last=Math.max(139,70+travel+back);
        final Vec3[] start = new Vec3[3], current = new Vec3[3], reflect = new Vec3[3];
        final ServerPlayer[] source = new ServerPlayer[3];
        final int[] time = new int[3];

        @Override public void strike(ServerPlayer p, int key) {
            if (key < 0 || key >= 3 || current[key] == null || source[key] != null
                    || distance(current[key], p.position()) > 3) return;
            source[key] = p;
            reflect[key] = current[key].add(0, 1, 0);
            time[key] = t;
            boss.sound(reflect[key], SoundEvents.TRIDENT_RETURN, 1.4f);
        }

        @Override public void step() {
            if (t == 0) {
                fly(at(-r - 12, 0).add(0, 9, 0));
            }
            for (int i = 0; i < 3; i++) {
                int age = t - (10 + i * 30);
                if (age==-10) {
                    Vec3 target=boss.aim.lock(i,6,0,10);
                    start[i]=at(target.x>=center.x?-r:r,target.z-center.z);
                    cast(Fx.Cue.BOLT,start[i].add(0,.75,0),ICE,10);
                }
                if (age<0) continue;
                if (age==0) {
                    current[i]=start[i];
                    boss.sound(start[i], SoundEvents.FIREWORK_ROCKET_LAUNCH, .64f);
                }
                if (current[i] == null) continue;
                if (source[i] != null) {
                    int elapsed = t - time[i];
                    Vec3 dest = boss.position().add(0, 1, 0);
                    if (elapsed >= back || t == last) {
                        current[i] = null;
                        fx.burst(dest, GREEN);
                        boss.fixed(source[i], 15);
                        if (!boss.isAlive()) return;
                    } else {
                        Vec3 point = reflect[i].lerp(dest, elapsed / (double)back);
                        fx.dot(point, .42, GREEN);
                        fx.line(point, reflect[i].lerp(dest, (elapsed + 1) / (double)back), WHITE, .21);
                    }
                    continue;
                }
                if (age > travel) { current[i] = null; continue; }
                Vec3 point = start[i].add((center.x - start[i].x) * 2 * age / travel, 0, 0);
                Vec3 previous = age==0 || current[i]==null ? point : current[i];
                current[i] = point;
                boolean live = false;
                for (ServerPlayer player : boss.targets()) {
                    double range = distance(point, player.position());
                    if (range <= 3) live = true;
                    if (segment(player.position(), previous, point) <= .82) {
                        hit(player,i,18,flight[i]);
                        fx.burst(point, RED);
                        current[i] = null;
                        break;
                    }
                }
                if (current[i] == null) continue;
                for(ServerPlayer player:boss.targets()) {
                    var watch=StarCatch.watch(player,boss);
                    if(watch!=null) watch.flat(flight[i],0,previous.add(0,.75,0),point.add(0,.75,0),.82,travel-age);
                }
                if(age==travel) flight[i].finish();
                fx.dot(point.add(0, .75, 0), .38, live ? GREEN : PURPLE);
                fx.shape(Fx.Kind.SIGIL,point.add(0,.75,0),null,live?GREEN:ICE,.91);
                fx.ring(point, .82, live ? GREEN : RED);
                if (live) boss.target(i, point, GREEN, "击回");
            }
            if (t == last) finish();
        }
    }

    private void clock() {
        if (t == 0) cast(Fx.Cue.BOLT,center,GOLD,CLOCK_SEED);
        if (t % 20 == CLOCK_START) chime(center, .72f + t * .004f);
        // The high byte is unsigned cast time shared with the client.
        if (draw && t>=CLOCK_SEED) fx.shape(Fx.Kind.CLOCK,center,null,(t<<24)|GOLD,r);
        if (t>=CLOCK_START) {
            Vec3 from=clockArm(r,t-1), to=clockArm(r,t);
            for (var p:boss.targets()) if (clockHit(p.position().subtract(center),from,to)) hit(p,0,24);
        }
        if (t == clockEnd(r)) finish();
    }

    private final class Hooves implements Move {
        final Vec3[] trail = new Vec3[TRACK_TICKS];

        private void gallop(int from,int to) {
            Vec3 tip=trail[to];
            fx.cue(Fx.Cue.HORSE,trail[from],tip,ICE,1);
            if (to%5==0) boss.sound(tip,SoundEvents.HORSE_GALLOP,.83f);
            // Both legs share one hit. Sweep the two individual recorded steps on a bend.
            int lo=Math.min(from,to), hi=Math.max(from,to);
            for (ServerPlayer p:boss.targets()) {
                if (lo==hi && distance(p.position(),tip)<=1) hit(p,0,22);
                for (int i=lo;i<hi;i++) if (segment(p.position(),trail[i],trail[i+1])<=1) {
                    hit(p,0,22);
                    break;
                }
            }
        }

        @Override public void step() {
            if (t == 0) {
                fly(at(r + 12, 0).add(0, 9, 0));
                cast(Fx.Cue.ARC,foot(),ICE,HOOF_DELAY);
            }
            if (t<TRACK_TICKS) {
                trail[t]=foot();
                if (draw) fx.line(boss.origin(),trail[t],PURPLE,.09);
            }
            int end=TRACK_TICKS-1;
            if (t==TRACK_TICKS) {
                chime(trail[end],1.4f);
                cast(Fx.Cue.ARC,trail[end],PURPLE,HOOF_DELAY);
            }
            int last=t<REVERSE?Math.min(end,t):2*(HOOF_END-t);
            if (draw) for (int i=0;i<last;i+=3) {
                Vec3 to=trail[Math.min(last,i+3)];
                if (i==0 || distance(trail[i],to)>.05)
                    fx.shape(Fx.Kind.RUNNER,trail[i],to,t<TRACK_TICKS?PURPLE:0xff7b5b,1);
            }
            if (t>=REVERSE) gallop(Math.min(last+2,end),last);
            else if (t>=HOOF_DELAY) gallop(Math.max(0,t-HOOF_DELAY-1),t-HOOF_DELAY);
            if (t==HOOF_END) finish();
        }
    }

    private final class Thorns implements Move {
        final int expiry=boss.seals.thornTicks()-1;
        static final int BUCKLE=64, BURN=10, WINDOW=40;
        final Vec3[] buds = new Vec3[3];
        ServerPlayer trapped;
        Vec3 root;
        int cut = -1;
        int lit=-1;
        Vec3 buckle;
        ServerPlayer hooked;
        boolean exposed;

        @Override public void strike(ServerPlayer player, int key) {
            if(lit>=0) {
                if(key==BUCKLE && exposed && hooked==null && boss.siteOf(player)==0)
                    hooked=player;
                return;
            }
            if (cut >= 0 || key < 0 || key >= 3) return;
            cut = key;
            boss.sound(buds[key], SoundEvents.GRASS_BREAK, .64f);
            boss.fx().burst(buds[key], GREEN);
        }

        private boolean lamp(ItemStack item) {
            var key = BuiltInRegistries.ITEM.getKey(item.getItem());
            return key != null && key.toString().equals("twilightforest:lamp_of_cinders");
        }

        private boolean opening(Vec3 d) {
            return cut >= 0 && direction(root, buds[cut]).dot(d) >= .8660254 * d.horizontalDistance();
        }

        private Vec3 bridle() {
            return boss.position().add(direction(boss.position(),root).scale(1.53)).add(0,exposed?1.05:1.55,0);
        }

        private void burn() {
            int age=t-lit;
            Vec3 point=buckle.add(0,.95,0);
            if(age<BURN) {
                Vec3 tip=root.add(0,.3,0).lerp(bridle(),(age+1.)/BURN);
                fx.line(root.add(0,.3,0),tip,0xff8335,.17);
                fx.line(tip,bridle(),PURPLE,.09);
                fx.dot(tip,.46,GOLD);
                return;
            }
            if(!exposed) {
                exposed=true;
                boss.setXRot(30);
                fx.burst(bridle(),GOLD);
                fx.cue(Fx.Cue.DRAW,bridle(),point,GREEN,5);
                boss.sound(buckle,SoundEvents.CHAIN_PLACE,1.44f);
                boss.hint("§a余烬逆燃 · 击断马衔扣，把骑士拉回来！");
            }
            if(hooked!=null) {
                fx.cue(Fx.Cue.LINK,point,bridle(),GREEN,8);
                fx.burst(point,GREEN);
                boss.sound(buckle,SoundEvents.CHAIN_BREAK,.77f);
                // Anchor the counter to the player who actually broke the buckle.
                Vec3 feet=hooked.position();
                Vec3 dest=boss.clamp(feet.add(direction(feet,center).scale(2.65)),1);
                finish(dest,100,true);
            } else if(age>=BURN+WINDOW) {
                finish(); // The lamp has already freed the victim. No second trap.
            } else {
                boss.target(BUCKLE,buckle,GREEN,"击断马衔扣");
                if(draw) {
                    fx.line(bridle(),point,GOLD,.094);
                    fx.ring(buckle.add(0,.12,0),.7+.5*(BURN+WINDOW-age)/WINDOW,GREEN);
                }
            }
        }

        @Override public void step() {
            if(lit>=0) { burn(); return; }
            if (t == 0) {
                trapped = boss.focus();
                root = foot();
                fly(center.add(0, 15, 0));
                cast(Fx.Cue.LINK,root,PURPLE,14);

                double angle = Math.atan2(center.z - root.z, center.x - root.x);
                for (int i = 0; i < 3; i++) {
                    double step = i == 0 ? 0 : i == 1 ? 1 : -1;
                    for (int j = 8; j >= 0; j--) {
                        Vec3 p = root.add(radial(angle + step * PI * j / 12, 3));
                        if (distance(boss.clamp(p, .25), p) < .001) { buds[i] = p; cast(Fx.Cue.BOLT,p,GOLD,6); break; }
                    }
                }
            }
            for (ServerPlayer p : boss.targets()) {
                if (distance(root, p.position()) <= 5 && p.isUsingItem() && lamp(p.getUseItem())) {
                    fx.burst(root, GOLD);
                    boss.sound(root, SoundEvents.FIRECHARGE_USE, 1);
                    if(!boss.arena.natural) { finish(); return; }
                    trapped=null;
                    lit=t;
                    Vec3 forward=p.getLookAngle().multiply(1,0,1).normalize();
                    Vec3 ahead=boss.clamp(p.position().add(forward.scale(1.95)),.65);
                    if(distance(ahead,p.position())<1 || !boss.arena.onDeck(ahead))
                        ahead=boss.clamp(p.position().add(direction(p.position(),center).scale(1.95)),.65);
                    buckle=boss.arena.nearestDeck(ahead,.48);
                    burn();
                    return;
                }
            }
            if(draw && boss.arena.natural) {
                fx.line(root.add(0,.3,0),bridle(),PURPLE,.079);
                fx.dot(bridle(),.22,GOLD);
            }
            if (cut < 0) for (int i = 0; i < 3; i++)
                boss.target(i, buds[i], GOLD, "花苞");
            if (draw) {
                fx.shape(Fx.Kind.THORNS,root,cut<0?root:buds[cut],PURPLE,Math.min(1,(t+1)/8.));
            }
            if (trapped != null && trapped.isAlive() && boss.targets().contains(trapped)) {
                Vec3 d = trapped.position().subtract(root);
                if (d.horizontalDistance() >= 3 && opening(d)) {
                    trapped = null;
                } else if (t == expiry) {
                    hit(trapped, 0, 28);
                } else if (!boss.demo() && d.horizontalDistance() >= 3) {
                    // The thorns are temporary visual barriers, not destructive world edits.
                    Vec3 edge = root.add(direction(root, trapped.position()).scale(2.32));
                    trapped.teleportTo(edge.x, trapped.getY(), edge.z);
                }
            }
            if (t == expiry) {
                fx.burst(root, PURPLE);
                finish();
            }
        }
    }

    private final class Silence implements Move {
        final Map<UUID, Vec3> origins = new HashMap<>();

        @Override public void step() {
            if (t == 0) {
                stand();
                chime(boss.position(),1.45f);
            }
            if (t == EDICT_LOCK) {
                chime(foot(), .57f);
                for (var p:boss.targets()) fx.cue(Fx.Cue.LINK,boss.position().add(0,3.1,0),p.position(),GOLD,10);
            }
            if (draw) {
                Vec3 helm = boss.position().add(0, 3.1, 0);
                fx.dot(helm, .66, GOLD);
                fx.ring(helm, 1, WHITE);
                if (t < EDICT_LOCK) fx.ring(helm.add(0,.7*(1-t/(double)EDICT_LOCK),0), (EDICT_LOCK-t)*.29+.7,GOLD);
            }
            if (t >= EDICT_LOCK) for (ServerPlayer p : boss.targets()) {
                Vec3 origin = origins.computeIfAbsent(p.getUUID(), ignored -> p.position());
                if (draw) fx.line(boss.position().add(0,3.1,0),origin.add(0,1,0),GOLD,.073);
                if (distance(origin,p.position())>.5 && !contacts.containsKey(p.getUUID())) {
                    cast(Fx.Cue.LINK,p.position().add(0,1,0),GOLD,6);
                    hit(p,0,24);
                }
            }
            if (t == EDICT_END) leave();
        }
    }

    private final class Riders implements Move {
        final Vec3[] from=new Vec3[3], to=new Vec3[3];
        // Capture one immutable lane at the start of each tell. The third follows the longer
        // diagonal through its target, so even a corner start leaves a full approach visible.
        private void lock(int i) {
            Vec3 aim=r<=10?Vec3.ZERO:boss.aim.lock(i,6,0,RIDER_RUN).subtract(center);
            if(i==0) {
                from[i]=at(-r,aim.z);
                to[i]=at(r,aim.z);
            } else if(i==1) {
                from[i]=at(aim.x,r);
                to[i]=at(aim.x,-r);
            } else {
                double slope=aim.x*aim.z<0?-1:1;
                double offset=aim.z*slope-aim.x;
                double left=Math.max(-r,-r-offset), right=Math.min(r,r-offset);
                from[i]=at(left,slope*(left+offset));
                to[i]=at(right,slope*(right+offset));
            }
        }

        private void charge(int i,int age) {
            if(age==0) lock(i);
            Vec3 start=from[i], end=to[i];
            if (age < RIDER_RUN) {
                CastleRites.tracks(boss,start,end,age);
                if (age==0) {
                    cast(Fx.Cue.ARC,start,ICE,2);
                    CastleRites.release(boss,i+1,start);
                    boss.sound(boss.position(),SoundEvents.HORSE_GALLOP,.8f+i*.15f);
                }
                if (age==2) fx.cue(Fx.Cue.STAMP,start,end,ICE,RIDER_RUN-2);
                if (draw && age>=2) fx.shape(Fx.Kind.RUNNER,start,end,0x9361ff,1);
            } else if (age < RIDER_RUN+CHARGE_TICKS) {
                if (age==RIDER_RUN) {
                    fx.cue(Fx.Cue.HORSE,start,end,i==1?0xaf7bff:ICE,CHARGE_TICKS);
                    boss.sound(center,SoundEvents.HORSE_GALLOP,.86f+i*.13f);
                }
                Vec3 prev = start.lerp(end, (age - RIDER_RUN) / (double)CHARGE_TICKS);
                Vec3 now = start.lerp(end, (age + 1 - RIDER_RUN) / (double)CHARGE_TICKS);

                for (ServerPlayer p : boss.targets())
                    if (segment(p.position(), prev, now) <= 1.5) hit(p, i, 20);
            } else if (draw && t >= RIDER_RISE) {
                double v = (t - RIDER_RISE) % 20 / 20.0;
                fx.line(start, end, PURPLE, .065);
                fx.dot(start.lerp(end, .5*v), .23, ICE);
                fx.dot(end.lerp(start, .5*v), .23, ICE);
            }
        }
        @Override public void step() {
            if (t==0) fly(center.add(0,10,-r-12));
            CastleRites.cages(boss,t,null);
            for(int i=0;i<3;i++) if(t>=i*RIDER_INTERVAL) charge(i,t-i*RIDER_INTERVAL);
            finale();
        }
    }

    private void finale() {
        if (t<RIDER_RISE) return;
        Vec3 peak=center.add(0,19,0);
        if (t<RIDER_DIVE)
            fly(center.add(0,10,-r-12).lerp(peak,(t-RIDER_RISE+1.)/(RIDER_DIVE-RIDER_RISE)));
        if (t==RIDER_RISE) {
            chime(center,.56f);
            cast(Fx.Cue.BOLT,center,PURPLE,6);
        }
        if (t==RIDER_DIVE) fx.cue(Fx.Cue.PLUNGE,peak,center,ICE,15);
        if (t>=RIDER_DIVE) fly(trajectory(Fx.Cue.PLUNGE,peak,center,(t-RIDER_DIVE+1)/15.));
        CastleRites.rope(boss,t-RIDER_RISE,false);
        if (t>=RIDER_RISE+6 && draw)
            fx.dive(boss.position().add(0,.28,0),center,4,(t-RIDER_RISE-6.)/(RIDER_IMPACT-RIDER_RISE-6));
        if (t==RIDER_IMPACT) {
            chime(center, .72f);
            fx.cue(Fx.Cue.SHOCK,center,center.add(4,0,0),GOLD,10);
            fx.crash(trajectory(Fx.Cue.PLUNGE,peak,center,14/15.),center,ICE,34);
            boss.sound(center,SoundEvents.GENERIC_EXPLODE.value(),.54f);
            for (ServerPlayer p : boss.targets()) if (distance(p.position(), center) <= 4) hit(p, 3, 36);
            boss.aftershock.star(center);
            finish(center, 140, true);
        }
    }
}
