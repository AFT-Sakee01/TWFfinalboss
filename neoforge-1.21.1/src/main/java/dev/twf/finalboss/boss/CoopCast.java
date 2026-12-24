package dev.twf.finalboss.boss;

import dev.twf.finalboss.boss.armor.stars.StarCatch;

import static dev.twf.finalboss.boss.CoopRules.*;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;

/** One instance owns one co-op round. The encounter owns all travel and return cleanup. */
final class CoopCast extends Cast {
    private static final int BLUE = 0x4CD7FF, GOLD = 0xFFC442, RED = 0xFF485A,
            VIOLET = 0xC181FF, GREEN = 0x42FFBA, WHITE = 0xFCFFFF;
    private static final String[] SITES = {"主塔", "西北塔", "西南塔", "东南塔", "东北钟楼", "主塔下层"};
    private final Vec3 center;
    private final Round round;
    private final UUID lead, runner;
    private final Map<UUID, Vec3> doors = new HashMap<>();
    private final Map<Integer, List<ServerPlayer>> groups = new HashMap<>();
    private ServerPlayer a, b;
    private final int prepTicks;
    private int n; // last server frame shown, including for strikes between ticks
    private int exclusive = -1;
    private int window;

    CoopCast(ApocalypseKnight boss, int id) { this(boss,id,0); }

    CoopCast(ApocalypseKnight boss, int id, int turn) {
        super(boss, id);
        prepTicks=prep(id);
        n=-prepTicks;
        center = boss.center();
        List<ServerPlayer> players = boss.targets();
        lead = players.isEmpty() ? null : players.get(turn % players.size()).getUUID();
        runner = players.size() < 2 ? null : players.get((turn+1) % players.size()).getUUID();
        round = switch (id) {
            case 1 -> new Gate();
            case 6 -> new Mirror();
            case 9 -> new Reins();
            case 11 -> new Flag();
            case 108 -> new Eclipse();
            case 18 -> new Towers();
            default -> throw new IllegalArgumentException("Unknown co-op move " + id);
        };
    }

    @Override String name() { return round.title; }

    @Override boolean allows(ServerPlayer p) {
        return p != null && p.getUUID().equals(lead) && mayAttack(n, exclusive, window);
    }

    @Override boolean block(ServerPlayer p, DamageSource source) {
        if (allows(p)) return false;
        if (n >= 0 && p == a && source.getDirectEntity() == p) round.provoke();
        return true;
    }

    @Override boolean impact(ServerPlayer p,int key,DamageSource source,float amount) {
        if(n<0 || p!=a || !p.isAlive() || p.isSpectator() || boss.siteOf(p)!=0
                || allows(p) || source.getEntity()!=p || !(amount>0) || !Float.isFinite(amount)) return false;
        return round.impact(key,source,amount);
    }

    @Override void strike(ServerPlayer p, int key) {
        if (n >= 0 && p != null && p.isAlive() && !p.isSpectator() && p.level() == boss.world()) {
            round.strike(p, key);
        }
    }

    private abstract class Round {
        final int tower;
        final String title, instruction;
        Round(int tower, String title, String instruction) {
            this.tower = tower;
            this.title = title;
            this.instruction = instruction;
        }
        void provoke() {}
        boolean impact(int key,DamageSource source,float amount) { return false; }
        void strike(ServerPlayer p, int key) {}
        abstract void run();
    }

    @Override void tick() {
        n = t - prepTicks;
        List<ServerPlayer> players = boss.targets();
        a = b = null;
        for (var p : players) {
            if (p.getUUID().equals(lead)) a = p;
            if (p.getUUID().equals(runner)) b = p;
        }
        if (a == null || b == null) {
            boss.say("协作中止，队员已离场。正在召回塔外队员。");
            finish();
            return;
        }
        if (n < 0) { prepare(players); return; }
        groups.clear();
        for (var p : players) {
            int slot = boss.siteOf(p);
            if (slot < 0 || slot > 5) continue;
            groups.computeIfAbsent(slot, k -> new java.util.ArrayList<>()).add(p);
        }
        if (n == 0) chime(true);
        round.run();
    }

    private String siteName(int slot) {
        return slot==5 && boss.arena.natural?"南侧露台":SITES[slot];
    }
    private void prepare(List<ServerPlayer> players) {
        if (t == 0) {
            if(prepTicks>10) boss.pose(center.add(0,0,-4), center, false);
            if(boss.demo()) {
                boss.say(name() + " · 甲 " + a.getScoreboardName() + " 留主塔，乙 " + b.getScoreboardName()
                        + " 去" + siteName(round.tower) + "。紫门可提前入场，" + prepTicks/20.0 + " 秒后自动传送。");
                boss.say(round.instruction);
            }
            if(boss.showing()) boss.hint("§b① 甲　§d② 乙　§f"+round.instruction);
        }
        // Use the last half second for departure. The first mechanism begins on n=0.
        if(n>=-10) {
            double u=progress(n,-11,-1), q=u*u*(3-2*u);
            boolean flight=id!=6 && id!=11;
            Vec3 end=flight?center.add(0,8,-boss.radius()-4):center.add(0,0,-2.55);
            Vec3 pos=center.add(0,0,-4).lerp(end,q);
            if(flight) pos=pos.add(2.4*Math.sin(Math.PI*u)*Math.sin(Math.PI*u),2.1*Math.sin(Math.PI*u),0);
            boss.pose(pos,center,flight);
        }
        int helper = 0;
        for (var p : players) {
            int slot = p == b ? round.tower : 0;
            if (id == 18 && p != a && p != b && helper < 2) slot = 2 + helper++;
            if (slot != 0 && boss.siteOf(p) != slot) {
                Vec3 entry = doors.computeIfAbsent(p.getUUID(), key -> {
                    Vec3 here = p.position();
                    Vec3 gate=boss.clamp(here.add(here.x > center.x ? -1.75 : 1.75,0,0), .8);
                    launch(Fx.Cue.RIFT,gate.add(0,1,0),VIOLET,-n);
                    return gate;
                });
                if (draw()) {
                    boss.fx().ring(entry,.8,VIOLET);
                    boss.fx().line(entry,entry.add(0,2,0),VIOLET,.21);
                }
                if (near(p,entry,.85) || n == -1) boss.tower(p,slot);
            }
            if (n % 10 == 0) {
                String role = p == a ? "甲 · "+round.instruction : slot == 0 ? "主塔 · 协助躲炮" :
                        (p == b ? "乙" : "援手") + " · " + siteName(slot);
                boss.hint(p,role + "　" + name() + "　" + (-n/20.0) + " 秒");
            }
        }
        // Only send the relay through a portal. The lead keeps their position on the roof.
        if (n == -1 && boss.siteOf(b)!=round.tower) boss.tower(b,round.tower);
    }

    /** The knight projects an attackable ward within melee reach, even along a parapet. */
    private Vec3 focusCore(ServerPlayer player) {
        Vec3 facing=player.getLookAngle().multiply(1,0,1);
        if(facing.lengthSqr()<.001) facing=new Vec3(0,0,1);
        Vec3 site=boss.site(boss.siteOf(player));
        Vec3 feet=player.position();
        Vec3 target=feet.add(facing.normalize().scale(1.98));
        if(boss.arena.contains(boss.siteOf(player),target)) return target;
        Vec3 inward=site.subtract(feet).multiply(1,0,1);
        return feet.add(inward.normalize().scale(Math.min(1.98,inward.length())));
    }

    private boolean draw() { return (n & 1) == 0; }
    private boolean near(ServerPlayer p, Vec3 mark, double radius) {
        return Math.hypot(p.getX()-mark.x,p.getZ()-mark.z) <= radius && Math.abs(p.getY()-mark.y) < 3;
    }
    private int radius(int slot) { return boss.arena.radius(slot); }
    private void hint(String main, String side) {
        if (n % 5 == 0) {
            if (boss.showing()) {
                boss.hint("§b"+main+(main.equals(side)?"":"　§d"+side));
                return;
            }
            for (var g : groups.entrySet()) for (var p : g.getValue())
                boss.hint(p,g.getKey() == 0 ? main : side);
        }
    }
    private void chime(boolean good) {
        for (int slot : groups.keySet()) boss.sound(boss.site(slot),
                good ? SoundEvents.AMETHYST_BLOCK_CHIME : SoundEvents.ANVIL_LAND, good ? 1.7f : .65f);
    }
    private void signal(boolean good, String msg) {
        int color = good ? GREEN : RED;
        for (int slot : groups.keySet()) boss.fx().burst(boss.site(slot).add(0,1,0),color);
        chime(good);
        if (boss.demo()) boss.say(msg);
        if (boss.showing()) boss.hint((good?"§a":"§c")+msg);
    }
    private void air(int direction) {
        boss.pose(center.add(0,8,direction*(boss.radius()+4)),center,true);
    }
    /** Call after pose. Later splits use this projectile's destination as their own origin. */
    private void launch(Fx.Cue type,Vec3 to,int color,int ticks) {
        boss.fx().cue(type,boss.origin(),to,color,ticks);
    }
    private void harm(ServerPlayer p, int slot, float damage) {
        if (p.isAlive() && boss.siteOf(p) == slot)
            boss.hurtPlayer(p,damage);
    }
    private void open(int start, int ticks) {
        exclusive = start;
        window = ticks;
        signal(true,"护盾碎裂！" + (ticks/20) + " 秒内仅 " + a.getScoreboardName() + " 可伤害骑士。");
    }

    private final class Gate extends Round {
        private final WardCharge blast=new WardCharge(WardCharge.BLAST);
        private int lock;
        private boolean unlocked;
        private int opened;
        private final Set<UUID> low = new HashSet<>(), high = new HashSet<>();
        private Set<UUID> spears;
        Gate() {
            super(1,"双塔开闸 · 裂空双响","甲跳过金浪或打出 8 点爆炸，乙敲亮锁。紫浪潜行。");
        }
        private String symbol() { return lock==12?"方锁":"三角锁"; }
        private void prime(int key) {
            if(lock!=0) return;
            lock=key;
            Vec3 tip=a.position().add(0,1.4,0);
            boss.fx().cue(Fx.Cue.LINK,tip,boss.site(tower).add(0,1,-1.9),BLUE,10);
            signal(true,(key==12?"雷核过载":"跃过金浪")+"，乙敲"+symbol()+"！");
        }
        @Override boolean impact(int key,DamageSource source,float amount) {
            if(n>=80 || lock!=0 || key!=RIDER && key!=13 || !blast.add(n,a,source,amount)) return false;
            boss.fx().burst(focusCore(a).add(0,1,0),GOLD);
            if(blast.ready()) prime(12);
            return true;
        }
        private void phalanx(double lo,double hi,double z) {
            if (hi<=lo) return;
            Vec3 left=center.add(lo,0,z), right=center.add(hi,0,z);
            // The lock can change until launch. The final open segments then travel on their own.
            if (n==80) spears=boss.spears.fire(new Fx.Path(Fx.Cue.VOLLEY,left,right,GOLD,SpearFlight.OPENING));
            else boss.fx().shape(Fx.Kind.SPEARS,left,right,GOLD,progress(n,69,80));
        }
        @Override void strike(ServerPlayer p,int key) {
            if (p!=b || unlocked || n>=80 || lock==0 || key!=lock || boss.siteOf(p)!=tower) return;
            unlocked=true;
            opened=n;
            if(boss.arena.natural) {
                boss.arena.gateSeen=true;
                boss.fx().cue(Fx.Cue.ARC,boss.site(tower).add(0,1,-1.9),
                        center.add(0,1,-boss.radius()),GREEN,8);
            }
            signal(true,symbol()+"已开，枪阵从中间分开。");
        }
        private void wave(int slot, List<ServerPlayer> players, boolean upper) {
            Vec3 c = boss.site(slot);
            int mid = slot==0 ? (upper?65:22) : (upper?51:36);
            int r = radius(slot);
            int d = (upper?-1:1);
            int duration=r+1;
            int start=mid-(duration+1)/2;
            double x=d*(2*(n-start)-duration);
            double y = upper ? 1.56 : .29;
            int hue = upper ? VIOLET : GOLD;
            Vec3 from=c.add(-d*(r+1),y,0);
            // The lower front bounces up at the far edge. Each deck has its own flight time.
            if (!upper && n==(slot==0?0:14)) launch(Fx.Cue.ARC,from,GOLD,start-n);
            if (upper && n==(slot==0?22:36)+duration/2)
                boss.fx().cue(Fx.Cue.BOLT,c.add(r+1,.29,0),from,VIOLET,start-n);
            if (n==start) boss.fx().cue(Fx.Cue.WAVE,from,c.add(d*(r+1),y,0),hue,duration);
            if (n==mid-12) boss.sound(c,SoundEvents.BELL_BLOCK,upper?.64f:1.72f);
            if (Math.abs(x)>r+1) return;
            boss.fx().line(c.add(x,y,-r),c.add(x,y,r),hue,.28);
            // Vertical chevrons distinguish high and low waves even with particle effects off.
            for (int z=1-r;z<r;z+=r-1) {
                Vec3 tip=c.add(x,y+d*.54,z);
                boss.fx().line(tip,c.add(x-.31,y,z),hue,.13);
                boss.fx().line(tip,c.add(x+.31,y,z),hue,.13);
            }
            for (var p : players) {
                if (!swept(p.getX()-c.x,x-2*d,x) || !(upper ? high : low).add(p.getUUID())) continue;
                if (upper ? !p.isShiftKeyDown() : p.getY()-c.y<=.45) harm(p,slot,12);
                else if(!upper && p==a && !p.getAbilities().flying && !p.isFallFlying()) prime(11);
            }
        }
        @Override void run() {
            if (n==0) air(-1);
            if (n<80) {
                if(lock==0) {
                    Vec3 core=focusCore(a);
                    if(n==0) launch(Fx.Cue.BOLT,core.add(0,1,0),GOLD,6);
                    boss.target(13,core,GOLD,"雷核 · 爆炸 "+blast.progress());
                } else if(!unlocked) {
                    boss.target(lock,boss.site(tower).add(0,0,-1.9),GREEN,symbol()+" · 击破");
                }
                String next=unlocked?"闸门已开 · 走中间":lock==0?"甲 · 跳金浪或爆炸 "+blast.progress():"已充能 · 等乙击锁";
                hint(next+" · 紫浪蹲",unlocked?"已开闸 · 紫浪蹲":lock==0?"乙 · 金浪跳，紫浪蹲":"乙 · 击破"+symbol());
            }
            if (n<=Math.max(81,66+boss.radius())) groups.forEach((slot,players)->{wave(slot,players,false);wave(slot,players,true);});
            double gap=center.x;
            int r = boss.radius();
            double z = -r;
            Vec3 front=center.add(0,1.25,-r);
            if(boss.arena.natural && unlocked && draw() && n<=80)
                CastleGate.reveal(boss.fx(),center.add(0,0,z),false,n-opened,80-n);
            if (n==58) launch(Fx.Cue.ARC,front,GOLD,12);
            if (n==70) for (int side:new int[]{-1,1})
                boss.fx().cue(Fx.Cue.LINK,front,front.add(side*r,0,0),GOLD,11);
            if (n>=70 && n<=80 && draw()) {
                if (unlocked) {
                    phalanx(-r,gap-center.x-2,z);
                    phalanx(gap-center.x+2,r,z);
                } else phalanx(-r,r,z);
            }
            if (n==80) boss.sound(front,SoundEvents.TRIDENT_RIPTIDE_3.value(),.81f);
            if (in(n,80,80+SpearFlight.OPENING)) {
                double before=z+PatternGeometry.wallTravel(r,SpearFlight.OPENING,n-80);
                double now=z+PatternGeometry.wallTravel(r,SpearFlight.OPENING,n-79);
                for (var p : groups.getOrDefault(0,List.of())) {
                    if(spears.contains(p.getUUID())) continue;
                    boolean inGap=unlocked && Math.abs(p.getX()-gap)<=2;
                    var group=OuterSpears.group(spears);
                    var watch=StarCatch.watch(p,boss);
                    if(PatternGeometry.swept(p.getZ()-center.z,before,now,.5) && !inGap && spears.add(p.getUUID())) {
                        if(p.isAlive() && boss.siteOf(p)==0) {
                            if(watch!=null && group!=null) watch.hit(group);
                            boss.hurtProjectile(p,PatternCast.WALL_DAMAGE);
                        }
                    } else if(watch!=null) {
                        double x=inGap?gap+Math.copySign(2,p.getX()-gap):p.getX();
                        watch.rack(group,0,new Vec3(x,center.y,center.z+before),new Vec3(x,center.y,center.z+now),
                                80+SpearFlight.OPENING-n-1);
                    }
                }
            }
            if (n>=110) finish();
        }
    }

    /** A tightening pilot beam on the gun's axis. One hit check when the main pulse arrives. */
    private void cannon(int slot, List<ServerPlayer> players, double z, int delay, int damage, boolean safe) {
        int radius = radius(slot);
        Vec3 c = boss.site(slot).add(0,1,z);
        if (delay>0 && draw() && !safe) {
            boss.fx().line(c.add(radius,0,0),c.add(-radius,0,0),RED,.08+.17*progress(-delay,-25,0));
        }
        if (delay!=0) return;
        if (safe && slot==0) return;
        boss.fx().line(c.add(-radius,0,0),c.add(radius,0,0),safe ? GREEN : RED,1.1);
        boss.fx().cue(Fx.Cue.IMPACT,c.add(radius,0,0),c,safe ? GREEN : RED,6);
        if (!safe) for (var p : players) if (Math.abs(p.getZ()-c.z)<=1.5) harm(p,slot,damage);
    }

    private final class Mirror extends Round {
        private int stab = -1;
        private Vec3 end;
        private boolean cracked, reflected;
        private double beam;

        Mirror() { super(3,"镜盾反刺 · 镜返天炮","甲正面轻击，乙打绿镜心，见白十字再打一次。"); }
        private Vec3 mirror() { return boss.site(tower).add(0,0,-1.92); }
        @Override void provoke() {
            if (stab>=0 || n>=80) return;
            Vec3 dir = PatternGeometry.direction(boss.position(),a.position());
            if (dir.z < .15) { boss.hint(a,"绕到骑士正面再攻击"); return; }
            end = boss.position().add(dir.scale(5));
            stab = n+30;
            launch(Fx.Cue.RIFT,mirror().add(0,1,0),VIOLET,22);
            launch(Fx.Cue.LINK,end.add(0,1,0),GOLD,30);
            chime(true);
        }
        @Override void strike(ServerPlayer p,int key) {
            if (p!=b || stab<0) return;
            if (key==20 && n<stab && !cracked) {
                cracked=true;
                signal(true,"镜心击碎！");
            }
            if (key==21 && cracked && canReflect(n-stab) && !reflected) {
                reflected=true;
                boss.fx().cue(Fx.Cue.LINK,mirror().add(0,1,0),boss.site(tower).add(0,1,0),GREEN,9);
                signal(true,"镜返成功，炮线转绿。");
            }
        }
        @Override void run() {
            if (n==0) boss.pose(center.add(0,0,-2.55),center,false);
            if (stab<0) {
                hint("甲 · 正面轻击","乙 · 等待镜心");
                if (draw()) boss.fx().shape(Fx.Kind.ORB,boss.position().add(0,1.45,1),null,GOLD,1.1);
                if (n>=80) {
                    signal(false,"未触发反刺，骑士收盾。");
                    finish(boss.position(),0,false);
                }
                return;
            }
            int e = n-stab;
            Vec3 mirror = mirror();
            if (e<0) {
                if (!cracked) boss.target(20,mirror,GREEN,"★ 镜心 · 击碎");
                if (e==-3) launch(Fx.Cue.BOLT,end.add(0,1,0),GOLD,3);
                hint("甲 · 已触发",cracked ? "准备反射下一炮" : "快击镜心！");
                return;
            }
            if (e==0) {
                boss.fx().line(boss.origin(),end.add(0,1,0),GOLD,.52);
                for (var p : groups.getOrDefault(0,List.of())) {
                    if (PatternGeometry.segment(p.position(),boss.position(),end)<=.85) harm(p,0,24);
                }
                beam = a.getZ()-center.z;
                if (cracked) open(n,80);
                else signal(false,"镜心完好，骑士仍受保护。");
            }
            if (!cracked) {
                if (draw()) boss.fx().shape(Fx.Kind.ORB,boss.position().add(0,1.45,1),null,GOLD,1.1);
                hint("护盾未破，本轮无法攻击","错过镜心，等待骑士收盾");
                if (e>=80) finish(boss.position(),0,false);
                return;
            }
            if (canReflect(e) && !reflected) {
                boss.target(21,mirror,WHITE,"✚ 反射炮击");
                if (draw()) {
                    Vec3 v=mirror.add(0,1,0);
                    boss.fx().line(v.add(0,-.86,0),v.add(0,.86,0),WHITE,.16);
                    boss.fx().line(v.add(-.86,0,0),v.add(.86,0,0),WHITE,.16);
                }
            }
            Vec3 side=boss.site(tower).add(0,1,0), gun=side.add(11,4,0);
            Vec3 hit=center.add(0,1,beam), entry=hit.add(boss.radius(),0,0);
            if (e==0) launch(Fx.Cue.RIFT,gun,RED,28);
            // Hold the shot at the relay until release, preserving the reflection window
            // and both cannon beats (side 36, centre 49).
            if (e==26) boss.fx().cue(Fx.Cue.BOLT,gun,side,RED,10);
            if (e==42) boss.fx().cue(Fx.Cue.BOLT,side,reflected?boss.origin():entry,
                    reflected?GREEN:RED,reflected?7:4);
            if (e==46 && !reflected) boss.fx().cue(Fx.Cue.BOLT,entry,hit.add(-boss.radius(),0,0),RED,5);
            groups.forEach((s,g)->cannon(s,g,s==0?beam:0,(s==0?49:36)-e,20,reflected));
            if (e==49 && reflected) boss.fx().cue(Fx.Cue.IMPACT,side,boss.origin(),GREEN,7);
            hint("甲 · 镜盾已破",
                    reflected ? "反射成功！" : e<20 ? "等白十字再击" : e<36 ? "补击白十字！" : "炮已发射");
            if (e>=80) finish(boss.position(),0,false);
        }
    }

    private final class Reins extends Round {
        private double post;
        private final WardCharge blast=new WardCharge(WardCharge.BLAST);
        private boolean snapped;
        private final Set<UUID> crossed = new HashSet<>();
        private final Map<Integer,Double> shelter = new HashMap<>(), lines = new HashMap<>();
        Reins() { super(2,"双塔断缰 · 焚城逆潮","甲绕柱挂缰或对骑士打出 8 点爆炸，乙敲绿扣。"); }
        @Override boolean impact(int key,DamageSource source,float amount) {
            if(n>112 || key!=RIDER || post!=0 || !blast.add(n,a,source,amount)) return false;
            if(blast.ready()) {
                post=a.getX()<center.x?-2.2:2.2;
                boss.fx().cue(Fx.Cue.BOLT,boss.origin(),center.add(post,1,0),GREEN,6);
                signal(true,"爆炸崩开缰扣，乙等绿光再击！");
            }
            return true;
        }
        @Override void strike(ServerPlayer p,int key) {
            if (p==b && key==30 && !snapped && post!=0 && in(n,88,113)) {
                snapped=true;
                signal(true,"金扣已断，骑士被拉回！");
            }
        }
        private void fire(int slot,List<ServerPlayer> people) {
            int r=radius(slot);
            Vec3 c=boss.site(slot);
            if (n==41) shelter.put(slot,post!=0 ? post : people.get(0).getX()<c.x ? -2.2 : 2.2);
            double half=postAtWave ? 2 : 1;
            double safe=Math.max(half-r,Math.min(r-half,shelter.getOrDefault(slot,post)));
            Vec3 source=c.add(0,.72,-r);
            if (n==21) launch(Fx.Cue.ARC,source,RED,20);
            if (n<41) return;
            if (n==41) for (int dir:new int[]{-1,1}) {
                if(dir*safe+half>=r) continue;
                Vec3 edge=source.add((safe+dir*(half+r))*.5,0,0);
                boss.fx().cue(Fx.Cue.LINK,source,edge,RED,6);
                boss.fx().cue(Fx.Cue.WAVE,edge,edge.add(0,0,r*2),RED,17);
            }
            double z=r*(2*progress(n,41,58)-1);
            Vec3 v=c.add(0,.72,z);
            for (int dir:new int[]{-1,1}) {
                Vec3 crest=v.add(safe+dir*half,0,0);
                if(dir*safe+half<r) boss.fx().shape(Fx.Kind.WING,crest,v.add(dir*r,0,0),RED,n<58?1+2.*r/17:1);
                boss.fx().dot(crest,.24,GREEN);
            }
            for (var p:people) if (PatternGeometry.swept(p.getZ()-c.z,z-2*r/17.0,z,.5)
                    && crossed.add(p.getUUID()) && Math.abs(p.getX()-c.x-safe)>half) harm(p,slot,18);
        }
        private boolean postAtWave;
        @Override void run() {
            if (n==0) {
                air(-1);
                launch(Fx.Cue.BOLT,a.position().add(0,1,0),GOLD,8);
                launch(Fx.Cue.RIFT,boss.site(tower).add(0,1,-1.82),GOLD,19);
            }
            if (post==0 && n<=112) for (double side:new double[]{-2.2,2.2}) {
                if (hooks(a.getX()-center.x,a.getZ()-center.z,side,boss.position().z-center.z)) {
                    post=side;
                    signal(true,(side<0?"西":"东")+"柱已挂缰。乙等待金扣变绿。");
                    break;
                }
            }
            if (n<=112 && draw()) {
                for (double side:new double[]{-2.2,2.2}) {
                    Vec3 foot=center.add(side,0,0);
                    boss.fx().ring(foot,.9,post==side?GREEN:GOLD);
                    boss.fx().line(foot,foot.add(0,2.4,0),post==side?GREEN:GOLD,.38);
                }
                Vec3 hook=post==0 ? a.position().add(0,1,0) : center.add(post,1.3,0);
                boss.fx().line(boss.origin(),hook,GOLD,.19);
                if (post!=0) boss.fx().line(hook,a.position().add(0,1,0),GREEN,.11);
            }
            if (n<=41) postAtWave=post!=0;
            if (n<=58) groups.forEach(this::fire);
            if (n<=112) {
                boolean ready=post!=0 && n>=88;
                double dir=post==0?-1:Math.signum(post);
                double x=dir*2.2*(progress(n,0,41)-2*progress(n,58,105));
                boss.target(30,boss.site(tower).add(x,0,-1.82),ready?GREEN:GOLD,ready?"击断金扣":"等挂缰与绿光");
                hint(post==0?"甲 · 绕柱挂缰或爆炸 "+blast.progress():"甲 · 缰扣松动",ready?"乙 · 击断金扣":"乙 · 等待绿扣");
                if (snapped && n>=100) finish(boss.landing(),100,true);
                return;
            }
            if (n==113) signal(false,"缰绳未断，追击炮启动！");
            groups.forEach((s,g)->{
                double z=lines.computeIfAbsent(s,key->g.get(0).getZ()-boss.site(s).z);
                Vec3 target=boss.site(s).add(0,1,z), gun=target.add(radius(s),0,0);
                if (n==113) launch(Fx.Cue.RIFT,gun,RED,24);
                if (n==138) boss.fx().cue(Fx.Cue.BOLT,gun,target,RED,5);
                cannon(s,g,z,143-n,24,false);
            });
            if (n>=143) finish();
        }
    }

    private final class Flag extends Round {
        private final WardCharge fire=new WardCharge(WardCharge.FIRE);
        private int cracks, cuts, lastCut=-10;
        Flag() { super(5,"血誓换魂 · 血月翻潮","甲打骑士或血旗，火焰 6 点或隔半秒普攻两次。乙分两次破魂核。"); }
        private boolean lit() { return fire.ready() || cuts==2; }
        private String progressText() { return "火焰 "+fire.progress()+" 或普攻 "+cuts+"/2"; }
        @Override boolean impact(int key,DamageSource source,float amount) {
            if(n>=80 || lit() || key!=RIDER && key!=41) return false;
            if(WardCharge.fire(a,source)) {
                if(!fire.add(n,a,source,amount)) return false;
            } else if(WardCharge.direct(a,source) && n-lastCut>=10) {
                lastCut=n;
                cuts++;
            } else return false;
            Vec3 start=key==RIDER?boss.origin():focusCore(a).add(0,1,0);
            boss.fx().burst(start,lit()?GREEN:RED);
            if(lit()) {
                boss.fx().cue(Fx.Cue.LINK,start,origin(tower).add(0,1,0),GREEN,10);
                signal(true,"血旗已燃！乙击魂核，内爆后再补刀。");
            } else boss.sound(start,SoundEvents.FIRECHARGE_USE,1.4f);
            return true;
        }
        private Vec3 origin(int slot) {
            return slot==tower ? boss.site(tower).add(0,0,-1.86) : boss.site(slot);
        }
        @Override void strike(ServerPlayer p,int key) {
            if (p!=b || key!=40) return;
            if (!coreOpen(n,lit(),cracks)) {
                boss.hint(b,cracks==1 && n<=33 ? "内爆后才能补刀" : "等甲点燃血旗");
                return;
            }
            boss.fx().burst(origin(tower).add(0,1,0),VIOLET);
            if (++cracks==2) open(n,100);
            else signal(true,"第一道裂纹已保留，内爆后再击。");
        }
        @Override void run() {
            Vec3 banner=center.add(0,3.55,0);
            if (n==0) {
                boss.pose(center.add(0,0,-2.55),center,false);
                launch(Fx.Cue.BOLT,banner,RED,6);
            }
            if (n==6) boss.fx().cue(Fx.Cue.LINK,banner,origin(tower).add(0,1,0),VIOLET,27);
            boolean charged=lit();
            if (n<80 && cracks<2) {
                boolean canBreak=coreOpen(n,charged,cracks);
                if(!charged) {
                    Vec3 target=focusCore(a);
                    if(n==0) launch(Fx.Cue.ARC,target.add(0,1,0),RED,6);
                    boss.target(41,target,RED,"血旗 · "+progressText());
                }
                boss.target(40,origin(tower),canBreak?GREEN:VIOLET,
                        canBreak?"魂核 "+cracks+"/2 · 攻击":"魂核 "+cracks+"/2 · 封锁");
                if (draw()) {
                    boss.fx().shape(Fx.Kind.FLAG,center,null,charged?GREEN:RED,n/80.);
                }
            }
            if (n<=59) groups.forEach((s,g)->{
                Vec3 c=origin(s);
                Vec3 node=s==0?banner:c.add(0,1,0);
                Vec3 pulse=c.add(0,.18,0), cloud=c.add(0,3.8,0);
                boolean inner=n<=33;
                if (n==13) boss.fx().cue(Fx.Cue.SHOCK,pulse,pulse.add(3.2,0,0),RED,20);
                if (n==26) boss.fx().cue(Fx.Cue.BOLT,node,pulse,RED,7);
                if (n==33) boss.fx().crash(node,c,RED,19);
                if (n==34) {
                    boss.fx().cue(Fx.Cue.RIFT,pulse,cloud,RED,21);
                    if(s==0 && radius(s)>10)
                        boss.fx().cue(Fx.Cue.HOLLOW,pulse,pulse.add(Math.sqrt(2)*radius(s),0,0),RED,25);
                }
                if (n==52) for (int i=0;i<6;i++) {
                    double angle=Math.PI*i/3;
                    Vec3 edge=pulse.add(4.35*Math.cos(angle),0,4.35*Math.sin(angle));
                    boss.fx().cue(Fx.Cue.ARC,cloud,edge,RED,7);
                }
                if (draw() && !inner) boss.fx().dive(cloud,c,3.2,progress(n,34,59));
                if (n==59) for (int i=0;i<6;i++) {
                    double angle=Math.PI*i/3;
                    boss.fx().crash(cloud,c.add(4.35*Math.cos(angle),0,4.35*Math.sin(angle)),RED,11);
                }
                if (n==33 || n==59) {
                    for (var p:g) if ((PatternGeometry.distance(p.position(),c)<=3.2)==inner) harm(p,s,20);
                }
            });
            if (cracks<2) hint(charged?"甲 · 血旗已燃，躲开浪头":"甲 · "+progressText(),
                    !charged?"乙 · 等甲点燃血旗":cracks==1 && n<=33?"乙 · 内爆后补刀":"乙 · 击破魂核 "+cracks+"/2");
            if (cracks==2) {
                hint("甲 · 护盾已破，可攻击 "+Math.max(0,exclusive+window-n)/20.0+" 秒","乙 · 魂核已碎");
                if (n>=exclusive+window) finish(boss.position(),0,false);
            } else if (n>=80) {
                boss.heal(30);
                boss.fx().cue(Fx.Cue.BOLT,origin(tower).add(0,1,0),boss.origin(),RED,7);
                signal(false,"血誓完成，骑士回复 30 点生命。");
                finish(boss.position(),0,false);
            }
        }
    }

    private final class Eclipse extends Round {
        private Vec3 previous;
        private double distance;
        private boolean shattered, linked;

        Eclipse() {
            super(4,"双蚀接力 · 黑日覆城","日蚀甲跑 4 格，乙击日核。月蚀交换，乙跑 2 格，甲击月核。两人可同时行动。");
        }

        @Override void strike(ServerPlayer p,int key) {
            boolean sun=n<90;
            if (shattered || n>=(sun?72:126) || p!=(sun?b:a) || key!=(sun?60:61)) return;
            shattered=true;
            Vec3 core=focusCore(p).add(0,1,0);
            boss.fx().burst(core,sun?GOLD:VIOLET);
            boss.fx().cue(Fx.Cue.LINK,core,(sun?a:b).position().add(0,1,0),GREEN,8);
            boss.sound(core,SoundEvents.AMETHYST_BLOCK_CHIME,1.65f);
        }

        @Override void run() {
            boolean sun=n<90;
            int first=sun?0:90, impact=sun?72:126, goal=sun?4:2, hue=sun?GOLD:VIOLET;
            ServerPlayer moving=sun?a:b, breaker=sun?b:a;
            Vec3 feet=moving.position();
            if (n==first) {
                if (sun) air(-1);
                previous=feet;
                distance=0;
                shattered=linked=false;
                launch(Fx.Cue.RIFT,focusCore(breaker).add(0,1,0),hue,6);
                launch(Fx.Cue.LINK,feet.add(0,1,0),hue,6);
            }
            if (n<impact) {
                Vec3 step=feet.subtract(previous);
                // Only count actual horizontal travel. Tower transfers and corrections
                // must not instantly complete the new runner's leg at the handover.
                if (step.horizontalDistanceSqr()<=.81 && Math.abs(step.y)<=2)
                    distance=Math.min(goal,distance+step.horizontalDistance());
                previous=feet;
                if (!shattered) boss.target(sun?60:61,focusCore(breaker),hue,sun?"乙 · 击碎日核":"甲 · 击碎月核");
                if (draw() && !linked) {
                    Vec3 charge=feet.add(0,2.28,0);
                    boss.fx().dot(charge,.13+.24*distance/goal,distance>=goal?GREEN:hue);
                    if (distance>=goal && !shattered)
                        boss.fx().line(charge,focusCore(breaker).add(0,1,0),GREEN,.09);
                }
                if (n%5==0) {
                    String run=distance>=goal?"蓄能完成":"移动 "+(int)(distance*10)/10.0+" / "+goal+" 格";
                    String hit=shattered?"核心已碎":sun?"击碎日核":"击碎月核";
                    String status="甲 · "+(sun?run:hit)+"　§d乙 · "+(sun?hit:run);
                    hint(status,status);
                }
            }
            // An attack between the last movement sample and the blast is still valid.
            if (!linked && shattered && distance>=goal) {
                linked=true;
                signal(true,sun?"日核共鸣，全队挡住日蚀！下一轮交换职责。":"月核共鸣，全队挡住月蚀！");
            }
            if (n==impact && !linked) signal(false,sun?"日蚀穿透，准备交换职责！":"月蚀穿透！");
            if (in(n,73,90)) hint("甲 · 即将击月核","乙 · 即将移动 2 格");
            groups.forEach((s,g)->{
                Vec3 eclipse=boss.site(s).add(0,5.8,0);
                if (n==first) launch(sun?Fx.Cue.SOLAR:Fx.Cue.LUNAR,eclipse,hue,(sun?90:140)-n);
                if (n==impact-10) launch(Fx.Cue.BOLT,eclipse,hue,7);
                if (n==impact-3) for (var p:g)
                    boss.fx().cue(Fx.Cue.BOLT,eclipse,p.position().add(0,linked?2.18:1,0),hue,3);
                if (linked && draw() && n<=impact) for (var p:g)
                    boss.fx().ring(p.position().add(0,2.18,0),1.05,GREEN);
                if (n==impact) for (var p:g) {
                    Vec3 contact=p.position().add(0,linked?2.18:.1,0);
                    boss.fx().shape(Fx.Kind.LANCE,eclipse,contact,linked?GREEN:RED,1);
                    if (linked) boss.fx().burst(contact,GREEN);
                    else harm(p,s,20);
                }
            });
            if (n>=140) finish();
        }
    }

    private final class Towers extends Round {
        private final Locks locks=new Locks();
        private final Set<UUID> rainHits=new HashSet<>(), chargeHits=new HashSet<>();
        private Vec3 cross;
        private final Vec3[] ends=new Vec3[4];
        private final boolean[] returned=new boolean[4];
        private boolean announced;
        Towers() { super(1,"四塔同锁 · 万枪朝钟","乙连敲三锁。枪雨来时甲举盾或击盾核，乙潜行合盾，再敲钟。"); }
        private Vec3 bell() { return boss.site(4).add(0,0,-1.86); }

        @Override void strike(ServerPlayer p,int key) {
            int slot=boss.siteOf(p);
            if (p!=a && key==50+slot && locks.turn(n,slot)) {
                signal(true,SITES[slot]+"已解锁 · "+locks.count()+"/3");
            } else if (p==b && key==54 && locks.repair(n)) {
                signal(true,"已补一把锁 · "+locks.count()+"/3");
            } else if (p==a && key==55 && !locks.braced() && in(n,150,170)) {
                locks.brace(n);
                boss.fx().burst(focusCore(a).add(0,1,0),BLUE);
                boss.sound(a.position(),SoundEvents.SHIELD_BLOCK,1.25f);
            } else if (p==b && key==56 && !locks.sealed()) {
                if (locks.toll(n)) signal(true,"合锁成功！避开中央直击。");
                else boss.hint(p,"敲钟需要三把锁和甲的架盾");
            }
        }
        private void charge(int stage) {
            int elapsed=n-stage*40;
            int slot=stage+1;
            if (elapsed<30 && !locks.has(slot))
                boss.target(50+slot,boss.site(slot).add(0,0,-1.94),GOLD,"第 "+slot+" 锁");
            // Even at opposite-sign corners, (.5 + .5) * sqrt(2) fits inside the 1.5 radius.
            if (elapsed==0) cross=boss.clamp(a.position(),.5);
            Vec3 d=stage==0?new Vec3(1,0,0):stage==1?new Vec3(0,0,1):new Vec3(1,0,1);
            // Stop the golden path at the roof edge. A diagonal must never mark a relay tower.
            double x = cross.x-center.x, z = cross.z-center.z;
            double min=stage==0?x:stage==1?z:Math.min(x,z);
            double max=stage==0?x:stage==1?z:Math.max(x,z);
            Vec3 from=cross.subtract(d.scale(boss.radius()+min)),to=cross.add(d.scale(boss.radius()-max));
            if (elapsed==0) {
                chargeHits.clear();
                ends[slot]=to;
                CastleRites.release(boss,slot,from);
                launch(Fx.Cue.RIFT,from.add(0,1,0),GOLD,26);
                launch(Fx.Cue.ARC,boss.site(slot).add(0,1,-1.94),VIOLET,10);
            }
            if (elapsed==8) boss.fx().cue(Fx.Cue.STAMP,from,to,GOLD,16);
            if (elapsed<24 && draw()) {
                boss.fx().shape(Fx.Kind.RUNNER,from,to,GOLD,elapsed/24.);
                CastleRites.tracks(boss,from,to,elapsed);
            }
            if (elapsed==24) boss.fx().cue(Fx.Cue.HORSE,from,to,GOLD,6);
            if (in(elapsed,24,31)) {
                Vec3 before=from.lerp(to,progress(elapsed-1,24,30));
                Vec3 now=from.lerp(to,progress(elapsed,24,30));
                for (var p:groups.getOrDefault(0,List.of())) {
                    // Flat leading edge: the centre is hit at 27 even on the smallest roof.
                    if (elapsed<30 && p.position().subtract(now).dot(d)>1e-7) continue;
                    if (PatternGeometry.segment(p.position(),before,now)<=1.5 && chargeHits.add(p.getUUID()))
                        harm(p,0,20);
                }
            }
            if (elapsed==30) boss.tower(b,slot+1);
            hint("甲 · 侧移避开冲锋","乙 · 金锁 "+locks.count()+"/3");
        }

        @Override void run() {
            if (n==0) air(-1);
            CastleRites.cages(boss,n,returned);
            if(boss.arena.natural) for(int slot=1;slot<=3;slot++) {
                if(n<30+(slot-1)*40 || returned[slot] || !locks.has(slot)) continue;
                CastleRites.recall(boss,slot,ends[slot],200-n);
                returned[slot]=true;
            }
            if (n<120) { charge(n/40); return; }
            if (n==120) {
                launch(Fx.Cue.ARC,a.position().add(0,1,0),BLUE,12);
                launch(Fx.Cue.ARC,bell().add(0,1,0),GOLD,12);
                launch(Fx.Cue.ARC,center,GOLD,12);
            }
            if (n==144) launch(Fx.Cue.RIFT,focusCore(a).add(0,1,0),BLUE,6);
            if (n<150) {
                if (locks.canRepair()) boss.target(54,bell(),RED,"补一锁");
                hint("甲 · 即将举盾或击盾核",locks.canRepair()?"乙 · 击破补锁":"乙 · 准备潜行");
            } else if (n<170) {
                if (a.isBlocking()) locks.brace(n);
                if (b.isShiftKeyDown()) locks.crouch(n);
                if (!locks.braced()) boss.target(55,focusCore(a),BLUE,"甲 · 举盾或击碎盾核");
                hint(locks.braced()?(locks.shield()?"全队合盾":"甲 · 架盾成功，等乙潜行"):"甲 · 举盾或击碎盾核！",
                        locks.crouched()?(locks.shield()?"全队合盾，准备敲钟":"乙 · 潜行成功，等甲架盾"):"乙 · 潜行合盾！");
            } else {
                boolean ready=locks.count()==3 && locks.braced();
                if (ready && !locks.sealed()) boss.target(56,bell(),GOLD,"击钟 · 3/3");
                if (!ready) hint("合锁失败，避开中央直击","合锁失败，准备迎接震击");
                else hint(locks.sealed()?"合锁成功，远离中心":"甲 · 避开中央，等乙敲钟",
                        locks.sealed()?"合锁成功":"乙 · 起身敲钟！");
            }
            if (n<=170) {
                boolean shield=locks.shield();
                if (shield && !announced) {
                    announced=true;
                    boss.fx().cue(Fx.Cue.LINK,a.position().add(0,2,0),b.position().add(0,2,0),GREEN,8);
                    chime(true);
                }
                groups.forEach((s,g)->{
                    Vec3 field=s==4?bell():boss.site(s);
                    Vec3 sky=field.add(0,6,0);
                    if (n==132) launch(Fx.Cue.ARC,sky,GOLD,18);
                    if (n==160) {
                        for (int i=0;i<3;i++) {
                            double angle=Math.PI*2*i/3;
                            Vec3 drop=field.add(3.6*Math.cos(angle),.2,3.6*Math.sin(angle));
                            boss.fx().cue(Fx.Cue.PIN,sky,drop,GOLD,10);
                        }
                    }
                    if (shield && draw()) for (var p:g) boss.fx().ring(p.position().add(0,2.15,0),1.1,GREEN);
                    if (n==166) for (var p:g)
                        boss.personalFx(p).cue(Fx.Cue.BOLT,sky,p.position().add(0,shield?2.15:1,0),GOLD,4);
                    if (n==170) for (int i=0;i<3;i++) {
                        double angle=Math.PI*2*i/3;
                        boss.fx().crash(sky,field.add(3.6*Math.cos(angle),0,3.6*Math.sin(angle)),GOLD,13);
                    }
                    if (n==170) for (var p:g) {
                        boss.fx().shape(Fx.Kind.LANCE,sky,p.position().add(0,shield?2.15:.1,0),shield?GREEN:GOLD,1);
                        if (!shield) {
                            rainHits.add(p.getUUID());
                            harm(p,s,24);
                        } else boss.fx().burst(p.position().add(0,2.15,0),GREEN);
                    }
                });
            }
            if(n>170 && n<190) {
                double u=(n-170)/20.0;
                Vec3 approach=center.add(0,8,-boss.radius()-4).lerp(center.add(0,13.2,0),u*u*(3-2*u));
                boss.pose(approach.add(0,3*Math.sin(Math.PI*u),0),a.position(),true);
            }
            if (n==178) launch(Fx.Cue.RIFT,center.add(0,13.2,0),GOLD,15);
            if (n>=186 && n<200 && draw()) boss.fx().dive(boss.position(),center,4,progress(n,186,200));
            if (n>=190) boss.pose(center.add(0,(200-n)*1.32,0),a.position(),true);
            CastleRites.rope(boss,n-120,locks.sealed());
            if (n==195) {
                launch(Fx.Cue.BOLT,center,GOLD,5);
                if (!locks.sealed()) for (int slot:groups.keySet())
                    if (slot!=0) launch(Fx.Cue.BOLT,boss.site(slot),VIOLET,5);
            }
            if (n>=200) {
                boolean done=locks.sealed();
                boss.fx().crash(center.add(0,1.32,0),center,GOLD,36);
                boss.sound(center,SoundEvents.GENERIC_EXPLODE.value(),.58f);
                groups.forEach((s,g)->{
                    if (!done) boss.fx().cue(Fx.Cue.SHOCK,boss.site(s),boss.site(s).add(radius(s),0,0),RED,6);
                    for (var p:g) {
                        int amount=shock(s==0 && PatternGeometry.distance(p.position(),center)<=4,done,rainHits.contains(p.getUUID()));
                        if (amount>0) harm(p,s,amount);
                    }
                });
                signal(done,done?"四塔同锁，骑士破甲 7 秒！":"合锁失败，终钟震击！");
                finish(center,done?140:80,done);
            }
        }
    }
}
