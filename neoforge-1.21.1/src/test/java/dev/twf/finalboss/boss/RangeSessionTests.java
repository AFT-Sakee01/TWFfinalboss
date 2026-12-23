package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import dev.twf.finalboss.combat.WeaponCombat;
import io.netty.buffer.Unpooled;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public final class RangeSessionTests {
    // FakePlayer normally ignores damage. Detect even an attempted real attack.
    private static final class Trainee extends FakePlayer {
        int realHits;

        Trainee(GameTestHelper h, String name, Vec3 feet) {
            super(h.getLevel(), new GameProfile(UUID.randomUUID(), name));
            setPos(feet);
            setOnGround(true);
        }

        @Override public boolean isInvulnerableTo(DamageSource source) { return false; }
        @Override public boolean hurt(DamageSource source, float amount) {
            realHits++;
            return true;
        }
    }

    private static final class Practice implements AutoCloseable {
        final GameTestHelper h;
        final ApocalypseKnight boss;
        final RangeSession range;
        final Trainee host;
        final Vec3 center;

        Practice(GameTestHelper h) { this(h,10); }
        Practice(GameTestHelper h,int radius) {
            this.h = h;
            // Leave room inside the template for a spectator beyond the south edge.
            center = h.absoluteVec(new Vec3(12.5, 48, 1.5));
            host = new Trainee(h, "RangeHost", center);
            boss = KnightRegistry.KNIGHT.get().create(h.getLevel());
            boss.prepare(new TowerArena(h.getLevel(), center, radius, true), 0);
            boss.range = range = new RangeSession(boss, host);
            boss.countdown = 0;
            h.assertTrue(boss.join(host), "Host admission failed");
        }

        RangeStats stats() { return range.stats(host, false); }

        void play(int id, boolean loop) {
            h.assertTrue(range.play(host, id, loop) == 1, "Rejected drill " + id);
            // FakePlayer's connection ignores the requested positioning teleport.
            host.setPos(center.add(0, 0, id == 5 || id == 6 || id == 12 ? 0 : 3));
        }

        void step(int ticks) {
            for (int i = 0; i < ticks; i++) {
                boss.tickCount++;
                boss.tick();
            }
        }

        void completeRound(RangeBook.Drill drill, boolean loop) {
            play(drill.id(), loop);
            String message = "Drill " + drill.id() + " loop=" + loop;
            var start = stats();
            h.assertTrue(start.state() == RangeStats.READY && start.timer() == 30 && start.round() == 1
                    && start.loop() == loop && start.drill() == drill.id(), message + " preparation");
            step(30);
            h.assertTrue(boss.cast == null && stats().state() == RangeStats.READY, message + " premature cast");
            step(1);
            h.assertTrue(stats().state() == RangeStats.CAST && boss.cast != null
                    && boss.cast.id == drill.skill() && boss.cast.name().equals(drill.name())
                    && (KnightRush.skill(drill.id()) ? boss.cast instanceof KnightRush :
                        drill.page() == 3 ? boss.cast instanceof RangedCast :
                        drill.page()>=6 ? boss.cast instanceof AerialCast : boss.cast instanceof PatternCast),
                    message + " wrong cast");
            h.assertTrue(boss.cast.t==1,message+" skipped opening frame");
            step(2);
            int clock=AerialCast.isAir(boss.cast.id) ? (drill.page()==6 ? 5 : 4) : 3;
            h.assertTrue(boss.cast.t==clock,message+" unexpected cast speed");
            for (int i = 0; i < 450 && stats().generation() == start.generation(); i++) step(1);
            var end = stats();
            h.assertTrue(end.generation() != start.generation() && end.drill() == drill.id()
                    && end.state() == (loop ? RangeStats.READY : RangeStats.DONE)
                    && end.round() == (loop ? 2 : 1) && end.timer() == (loop ? 30 : 0), message + " did not finish");
            boolean stayAirborne=loop && AerialCast.isAir(drill.id());
            h.assertTrue(boss.cast == null && boss.recovery == 0 && boss.aspect() == 0
                    && (stayAirborne ? boss.flying() && boss.arena.flight.contains(boss.position()) :
                        !boss.flying() && boss.motion() == 0 && boss.position().equals(center.add(0, 0, -3)))
                    && !boss.broken()
                    && boss.spears.isEmpty() && host.realHits == 0, message + " unsafe return to dummy");
            step(31);
            if (loop) {
                h.assertTrue(boss.cast != null && boss.cast.id == drill.id() && stats().round() == 2,
                        message + " second round missing");
            } else {
                h.assertTrue(stats().state() == RangeStats.DONE && boss.cast == null && boss.allowsDamage(host),
                        message + " single shot did not stay targetable");
            }
        }

        @Override public void close() {
            boss.discard();
            Fx.take(host);
        }
    }

    @GameTest(template = "arena", batch = "knight_range")
    public static void rangeDummyAndRollingDamage(GameTestHelper h) {
        try (var p = new Practice(h)) {
            var boss = p.boss;
            h.assertTrue(p.stats().state() == RangeStats.IDLE && p.stats().control(), "Not an idle host");
            h.assertTrue(boss.hurt(p.host.damageSources().playerAttack(p.host), 14)
                    && WeaponCombat.hurt(p.host, boss, 6), "Normal or weapon hit rejected");
            var score = p.stats();
            h.assertTrue(score.hits() == 2 && score.damage() == 20 && score.last() == 6 && score.dps() == 20,
                    "Same-tick hits not recorded separately");
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                score.write(buffer);
                h.assertTrue(score.equals(RangeStats.read(buffer)) && !buffer.isReadable(), "Score packet mismatch");
            } finally {
                buffer.release();
            }
            p.step(39);
            h.assertTrue(p.stats().dps() == 10 && boss.getHealth() == boss.getMaxHealth(), "DPS or refill failed");
            p.step(61);
            h.assertTrue(p.stats().dps() == 0 && p.stats().damage() == 20, "Five-second window lost the total");
            h.assertTrue(WeaponCombat.hurt(p.host, boss, 1_000_000) && boss.isAlive() && boss.getHealth() > 0,
                    "Lethal skill killed the dummy");
            p.step(1);
            h.assertTrue(boss.getHealth() == boss.getMaxHealth() && boss.cast == null
                    && boss.position().equals(p.center.add(0, 0, -3)), "Dummy moved or failed to recover");
        }
        h.succeed();
    }

    @GameTest(template = "arena", batch = "knight_range")
    public static void rangeMeleeAndRangedDrills(GameTestHelper h) {
        for(int radius:new int[]{10,16}) try (var p = new Practice(h,radius)) {
            int[] sizes = {7, 8, 8, 6};
            for (int page = 0; page < sizes.length; page++) {
                var drills = RangeBook.page(page);
                h.assertTrue(drills.size() == sizes[page], "Missing drills on page " + page);
                for (var drill : drills) {
                    p.completeRound(drill, true);
                    p.completeRound(drill, false);
                }
            }
        }
        h.succeed();
    }

    @GameTest(template = "arena", batch = "knight_range")
    public static void rangeAerialDrills(GameTestHelper h) {
        try (var p = new Practice(h)) {
            var guest=new Trainee(h,"Wingmate",p.center);
            h.assertTrue(p.boss.join(guest),"Could not join air drills");
            for (int page : new int[]{6,7}) {
                h.assertTrue(RangeBook.page(page).size()==(page==6?9:11),"Missing aerial drills");
                for(var drill:RangeBook.page(page)) {
                    h.assertTrue(AerialCast.isAir(drill.id()) && WeaponPose.winged(drill.id())
                            && Celestial.aspect(drill.id(),0)!=0,"Missing aerial animation "+drill.id());
                    p.completeRound(drill,true);
                    h.assertTrue(p.boss.airBattle() && p.boss.rotation.phase==page-2
                            && p.host.getAbilities().mayfly && guest.getAbilities().mayfly,"Missing party flight "+drill.id());
                    p.host.setPos(p.center.add(114,22,-59));
                    var from=p.host.position();
                    p.step(1);
                    h.assertTrue(p.host.position().equals(from) && p.boss.team().contains(p.host),
                            "Drill pulled trainee back to roof or removed a distant player");
                    p.completeRound(drill,false);
                    h.assertTrue(!p.boss.airBattle() && !p.host.getAbilities().mayfly
                            && !guest.getAbilities().mayfly && guest.realHits==0,"Flight leaked from "+drill.id());
                }
            }
            p.play(706,true);
            p.step(55);
            p.play(1,false);
            h.assertTrue(!p.boss.airBattle() && !p.host.getAbilities().mayfly && !guest.getAbilities().mayfly,
                    "Ground drill inherited flight");
            Fx.take(guest);
        }
        h.succeed();
    }

    @GameTest(template = "arena", batch = "knight_range")
    public static void rangeVirtualHitsAndReset(GameTestHelper h) {
        try (var p = new Practice(h)) {
            float expected = 20 * KnightConfig.DAMAGE.get().floatValue();
            p.play(5, true);
            p.step(56);
            h.assertTrue(p.stats().taken() == 1 && p.stats().loss() == expected
                    && p.stats().state() == RangeStats.RECOVER, "Sweep did not score one virtual hit");
            p.step(8);
            h.assertTrue(p.boss.recovery==24 && p.boss.rest()==24,"No counterplay after grounded sweep");
            p.step(25);
            h.assertTrue(p.stats().round() == 2 && p.stats().taken() == 1 && p.stats().perfect() == 0,
                    "Loop reset accumulated hits or counted a false dodge");
            p.step(31);
            p.host.setPos(p.center.add(0, 0, -5));
            p.step(58);
            h.assertTrue(p.stats().perfect() == 1 && p.stats().taken() == 1, "Missed a clean sweep dodge");
            p.play(1, false);
            h.assertTrue(p.stats().taken() == 0 && p.stats().loss() == 0 && p.stats().perfect() == 0,
                    "Previous drill carried over");
            p.step(100);
            h.assertTrue(p.stats().taken() == 1 && p.stats().loss() == expected && p.host.realHits == 0,
                    "Wall hit was missing, duplicated or real");
            p.boss.fixed(p.host, 20);
            h.assertTrue(p.stats().damage() == 20, "Counter damage was not recorded");
            p.range.reset(p.host);
            var reset = p.stats();
            h.assertTrue(reset.damage() == 0 && reset.hits() == 0 && reset.dps() == 0 && reset.last() == 0
                    && reset.taken() == 0 && reset.loss() == 0 && reset.drill() == 1
                    && reset.state() == RangeStats.RECOVER, "Personal reset changed the drill or kept old scores");
            p.play(301, true);
            p.step(31);
            h.assertTrue(p.boss.cast instanceof RangedCast, "Failed to switch out of recovery");
            p.play(0, true);
            h.assertTrue(p.stats().state() == RangeStats.IDLE && !p.stats().loop() && p.boss.cast == null
                    && !p.boss.flying() && p.boss.recovery == 0, "Dummy selection did not cancel an active drill");
        }
        h.succeed();
    }

    @GameTest(template = "arena", batch = "knight_range")
    public static void fullBattleDemo(GameTestHelper h) {
        for(int radius:new int[]{10,16}) try (var p = new Practice(h,radius)) {
            var guest=new Trainee(h,"FreeViewer",p.center.add(13,6,0));
            h.assertTrue(p.boss.join(guest),"Spectator could not join");
            p.play(1,true);
            p.step(42);
            h.assertTrue(p.range.startDemo(guest)==0 && p.range.startDemo(p.host)==1,
                    "Host-only demo switch failed");
            p.host.setPos(p.center.add(radius+5,8,2));
            p.host.setXRot(-18);
            p.host.setYRot(132);
            var from=p.host.position();
            var echoes=new java.util.HashSet<Integer>();
            boolean[] seen=new boolean[6];
            float previous=p.boss.getHealth();
            int ticks=0, finaleTicks=0;
            for(;ticks<6800 && p.boss.isAlive();ticks++) {
                if(p.boss.inFinale()) {
                    h.assertTrue(p.boss.finaleAge()==finaleTicks-40 && !p.boss.allowsDamage(p.host)
                                    && p.boss.rotation.phase==5,
                            "Free demo skipped part of the return or survival clock at "+finaleTicks);
                    finaleTicks++;
                }
                p.step(1);
                h.assertTrue(p.boss.getHealth()<=previous,"Demo healed between attacks");
                previous=p.boss.getHealth();
                h.assertTrue(!p.boss.judgement.active(p.host) && p.host.position().equals(from)
                        && p.host.getXRot()==-18 && p.host.getYRot()==132 && p.host.getDeltaMovement().lengthSqr()==0,
                        "Free observer was steered");
                h.assertTrue(!(p.boss.cast instanceof CoopCast) && !EchoCast.busy(h.getLevel()),
                        "Automatic fight assigned a co-op role or broadcast a global echo");
                if(p.boss.cast instanceof EchoCast) echoes.add(p.boss.cast.id);
                else if(p.boss.cast!=null) seen[p.boss.rotation.phase]=true;
                Fx.take(p.host);
                Fx.take(guest);
            }
            h.assertTrue(seen[1] && seen[2] && seen[3] && seen[4] && seen[5] && echoes.size()==2,
                    "Skipped phases or duplicate echoes " + echoes);
            h.assertTrue(!p.boss.isAlive() && p.boss.getHealth()==0 && finaleTicks==640 && !TowerEvents.inFight(p.host)
                    && !TowerEvents.inFight(guest) && p.host.realHits==0 && guest.realHits==0 && ticks>3900,
                    "Demo did not reach zero and release spectators safely");
            h.assertTrue(p.boss.arena.lootChest==null && Victory.claim(p.host,1)==0 && Victory.claim(guest,1)==0,
                    "Demo spectators received victory credit");
            com.mojang.logging.LogUtils.getLogger().info("Free battle radius {} completed in {} ticks, two echoes {}, HP 0",radius,ticks,echoes);
        }
        h.succeed();
    }

    @GameTest(template = "arena", batch = "knight_range")
    public static void interruptAndReplayFinale(GameTestHelper h) {
        try(var p=new Practice(h)) {
            var guest=new Trainee(h,"LastViewer",p.center.add(7,4,2));
            h.assertTrue(p.boss.join(guest) && TowerEvents.range(guest,"finale",0)==0,
                    "Guest took over the host's finale");
            for(int elapsed:new int[]{13,185}) {
                h.assertTrue(TowerEvents.range(p.host,"finale",0)==1,"Cannot start finale preview");
                p.step(1);
                h.assertTrue(p.boss.inFinale() && p.boss.finaleAge()==-40 && p.boss.isInvulnerable(),
                        "Preview did not start at the beginning of the protected flight");
                p.step(elapsed);
                h.assertTrue(p.boss.finaleAge()==elapsed-40 && p.boss.team().size()==2,
                        "Preview carried over its clock or lost a viewer");
                h.assertTrue(TowerEvents.range(p.host,"once",0)==1,"Cannot leave finale preview for practice");
                p.step(1);
                h.assertTrue(!p.boss.inFinale() && !p.boss.isInvulnerable() && !p.boss.demo()
                                && p.stats().state()==RangeStats.IDLE && p.boss.rotation.phase==1
                                && p.boss.getHealth()==p.boss.getMaxHealth() && WeaponCombat.hurt(p.host,p.boss,4)
                                && guest.realHits==0 && p.host.realHits==0,
                        "Finale immunity or attacks leaked into the dummy drill");
                Fx.take(guest);
            }
        }
        h.succeed();
    }

    @GameTest(template = "arena", batch = "knight_range")
    public static void interruptAndReplayDemo(GameTestHelper h) {
        try(var p=new Practice(h)) {
            h.assertTrue(TowerEvents.range(p.host,"demo",0)==1,"Could not start demo");
            p.step(200);
            var hp=p.boss.getHealth();
            h.assertTrue(p.stats().state()==RangeStats.DEMO && hp<p.boss.getMaxHealth(),"No automatic HP loss");
            var visitor=new Trainee(h,"Visitor",p.center);
            h.assertTrue(p.boss.join(visitor) && hp==p.boss.getHealth(),"Joining reset automatic HP");
            p.boss.leave(visitor);
            Fx.take(visitor);
            h.assertTrue(TowerEvents.range(p.host,"once",0)==1,"Could not stop demo");
            p.step(50);
            h.assertTrue(!p.boss.demo() && p.boss.getHealth()==p.boss.getMaxHealth()
                    && p.boss.cast==null && p.stats().state()==RangeStats.IDLE,"Demo leaked into dummy");
            p.range.startDemo(p.host);
            p.step(KnightRite.COUNTDOWN+1);
            h.assertTrue(p.boss.cast instanceof PatternCast && p.boss.cast.id==1
                    && p.boss.rotation.phase==1,"Replay lost phase one");
            h.assertTrue(TowerEvents.leave(p.host)==1 && p.boss.isRemoved(),"Demo blocked manual leave");
        }
        h.succeed();
    }

    @GameTest(template = "arena", batch = "knight_range")
    public static void rangeAllCoopRoles(GameTestHelper h) {
        for(int radius:new int[]{10,16}) try (var p = new Practice(h,radius)) {
            var guest = new Trainee(h, "RangeRunner", p.center);
            h.assertTrue(p.boss.join(guest), "Could not join range");
            for (var d : RangeBook.page(5)) {
                p.play(d.id(), true);
                for (int turn = 1; turn <= 2; turn++) {
                    p.step(30 + CoopRules.prep(d.skill()));
                    String message = "Incorrect co-op assignment " + d.name() + " turn " + turn;
                    h.assertTrue(p.boss.cast instanceof CoopCast && p.boss.cast.id == d.skill()
                            && p.stats().round() == turn, message);
                    h.assertTrue(p.boss.siteOf(turn == 1 ? guest : p.host) != 0
                            && p.boss.siteOf(turn == 1 ? p.host : guest) == 0, message);
                    p.host.setPos(p.boss.site(p.boss.siteOf(p.host)));
                    guest.setPos(p.boss.site(p.boss.siteOf(guest)));
                    for (int i=0; i<600 && p.stats().round()==turn; i++) p.step(1);
                    h.assertTrue(p.stats().round()==turn+1 && p.boss.siteOf(p.host)==0
                            && p.boss.siteOf(guest)==0 && p.stats().control(), "Co-op did not reset " + message);
                    p.host.setPos(p.center);
                    guest.setPos(p.center);
                    Fx.take(p.host);
                    Fx.take(guest);
                }
            }
            h.assertTrue(p.host.realHits == 0 && guest.realHits == 0, "Co-op dealt actual damage");
            p.play(401,true);
            p.step(35);
            p.boss.leave(guest);
            p.step(1);
            h.assertTrue(p.stats().state()==RangeStats.IDLE && p.boss.cast==null
                    && p.stats().players()==1, "Last teammate left without reverting to dummy");
            Fx.take(guest);
        }
        h.succeed();
    }

    @GameTest(template = "arena", batch = "knight_range")
    public static void rangePartyControlAndCleanup(GameTestHelper h) {
        try (var p = new Practice(h)) {
            var guest = new Trainee(h, "RangeGuest", p.center);
            for (var drill : RangeBook.page(5)) {
                h.assertTrue(p.range.play(p.host, drill.id(), false) == 0, "Solo co-op " + drill.id());
            }
            h.assertTrue(p.stats().state() == RangeStats.IDLE && p.boss.join(guest), "Could not join idle range");
            h.assertTrue(!p.range.stats(guest, true).control() && p.stats().players() == 2, "Wrong party rights");
            p.play(401, true);
            p.step(30 + CoopRules.prep(1));
            h.assertTrue(p.boss.cast instanceof CoopCast && p.boss.siteOf(guest) == 1, "No tower assignment");
            guest.setPos(p.boss.site(1));
            p.host.setPos(p.center);
            p.step(1);
            var active = p.stats();
            h.assertTrue(p.range.play(guest, 0, false) == 0 && p.stats().equals(active),
                    "A guest interrupted the host's drill");
            p.boss.leave(p.host);
            h.assertTrue(p.boss.isRemoved() && p.boss.cast == null && p.boss.team().isEmpty()
                    && p.boss.arena.slots.isEmpty() && !TowerEvents.inFight(p.host) && !TowerEvents.inFight(guest)
                    && !p.host.getPersistentData().contains("twffinalboss:return")
                    && !guest.getPersistentData().contains("twffinalboss:return"), "Host exit left an active session");
            Fx.take(guest);
        }
        h.succeed();
    }

    @GameTest(template = "arena", batch = "knight_range")
    public static void rangeLeavesBystandersAlone(GameTestHelper h) {
        try (var p = new Practice(h)) {
            var outside = new Trainee(h, "RangeOutside", p.center.add(-.5, 0, 18));
            h.getLevel().addNewPlayer(outside);
            try {
                h.assertTrue(!WeaponCombat.hurt(outside, p.boss, 5)
                        && !p.boss.hurt(outside.damageSources().playerAttack(outside), 5)
                        && p.stats().damage() == 0, "Outsider hit a private target");
                p.play(1, false);
                p.step(100);
                h.assertTrue(p.stats().taken() == 1 && p.boss.spears.isEmpty(), "Wall escaped into world collision");
                p.step(50);
                h.assertTrue(outside.realHits == 0 && p.host.realHits == 0 && !TowerEvents.inFight(outside),
                        "Training wall affected a bystander or dealt real damage");
            } finally {
                Fx.take(outside);
                h.getLevel().removePlayerImmediately(outside, Entity.RemovalReason.DISCARDED);
            }
        }
        h.succeed();
    }
}
