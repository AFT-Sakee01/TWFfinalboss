package dev.twf.finalboss.boss;

import static dev.twf.finalboss.boss.EncounterTests.expectedDamage;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import dev.twf.finalboss.TwfFinalBoss;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Tick real casts and collect pre-armour hits without vanilla invulnerability hiding repeat hits. */
@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class OuterVolleyTests {
    private static final class Pilot extends FakePlayer {
        int hits;
        float total;
        Pilot(GameTestHelper h,String name) {
            super(h.getLevel(),new GameProfile(UUID.randomUUID(),name));
        }
        @Override public boolean isInvulnerableTo(DamageSource source) { return false; }
        @Override public boolean hurt(DamageSource source,float amount) {
            hits++;
            total+=amount;
            return true;
        }
    }

    private static final class Target extends Cow {
        int hits;
        float total;
        Target(GameTestHelper h) { super(EntityType.COW,h.getLevel()); }
        @Override public boolean hurt(DamageSource source,float amount) {
            hits++;
            total+=amount;
            return true;
        }
    }

    private static final class Fight implements AutoCloseable {
        final GameTestHelper h;
        final ApocalypseKnight boss;
        final Vec3 c;
        final List<Pilot> players=new ArrayList<>();
        final Pilot main;
        Target cow;

        Fight(GameTestHelper h,int skill) {
            this.h=h;
            // The target lanes stay in the loaded 24x24 template. The extra altitude keeps all
            // probes away from entities and floors in neighbouring tests.
            c=h.absoluteVec(new Vec3(skill==101?20.5:12.5,54.5625,skill==101?11.5:1.5));
            var arena=new TowerArena(h.getLevel(),c,10,true);
            arena.sites[1]=c.add(-10,9,11);
            boss=KnightRegistry.KNIGHT.get().create(h.getLevel());
            boss.prepare(arena,skill);
            main=player("VolleyLead",0,0,0);
        }

        Pilot player(String name,double x,double y,double z) {
            return player(name,c.add(x,y,z));
        }

        Pilot player(String name,Vec3 feet) {
            var p=new Pilot(h,name);
            p.setPos(feet);
            p.setOnGround(true);
            h.getLevel().addNewPlayer(p);
            players.add(p);
            return p;
        }

        void animal(Vec3 feet) {
            cow=new Target(h);
            cow.setPos(feet);
            h.assertTrue(h.getLevel().addFreshEntity(cow),"Missing animal target");
        }

        void start(Pilot... others) {
            h.assertTrue(boss.join(main),"Volley lead admission");
            for(var other:others) h.assertTrue(boss.join(other),"Volley relay admission");
            boss.countdown=0;
        }

        void step(int ticks) {
            for(int i=0;i<ticks;i++) {
                boss.tickCount++;
                boss.tick();
                // FakePlayer's connection ignores the teleport to the assigned tower.
                for(var member:boss.team()) if(boss.siteOf(member)!=0)
                    member.setPos(boss.site(boss.siteOf(member)));
            }
        }

        @Override public void close() {
            boss.discard();
            if(cow!=null) cow.discard();
            for(var p:players) {
                Fx.take(p);
                h.getLevel().removePlayerImmediately(p,Entity.RemovalReason.DISCARDED);
            }
        }
    }

    @GameTest(template="arena",batch="outer_volley")
    public static void lateObserverTracksFlyingTips(GameTestHelper h) {
        try(var f=new Fight(h,1)) {
            f.start();
            f.step(PatternGeometry.WALL_FORM+1);
            var src=Fx.take(f.main);
            var volley=src.paths().stream().filter(p->p.kind()==Fx.Cue.VOLLEY).toList();
            h.assertTrue(!volley.isEmpty(),"Missing southbound row");
            int late=SpearFlight.release(volley.get(0))+SpearFlight.OPENING+9;
            var scene=new Fx.Scene(87,0,10,Fx.Scene.CASTLE_ROOF,src.scene().sites());
            var packet=new Fx.Exterior(late,new Fx.Frame(List.of(),volley,scene));
            var stop=new Fx.Exterior(0,new Fx.Frame(List.of(),List.of(),new Fx.Scene(87,0,0,0,List.of())));
            var buf=new FriendlyByteBuf(Unpooled.buffer());
            try {
                packet.write(buf);
                stop.write(buf);
                var decoded=Fx.Exterior.read(buf);
                h.assertTrue(decoded.equals(packet) && Fx.Exterior.read(buf).equals(stop) && !buf.isReadable(),
                        "A late observer lost a lane, timestamp, roof or stop signal");
                for(var path:decoded.frame().paths()) {
                    double t=SpearFlight.clock(SpearFlight.crossing(path),decoded.age()-SpearFlight.release(path));
                    var tip=path.from().add(SpearFlight.front(path).scale(SpearFlight.advance(scene.radius(),t)));
                    h.assertTrue(tip.z>f.c.z+19,"Late viewer saw the row restart on the main roof");
                }
            } finally { buf.release(); }
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="outer_volley")
    public static void noFadeAtBattlements(GameTestHelper h) {
        for(int radius:new int[]{9,10,15,16,24}) {
            for(int crossing:new int[]{SpearFlight.CROSS,SpearFlight.OPENING}) {
                double previous=-1;
                for(int i=0;i<=4*(crossing+SpearFlight.END-SpearFlight.CROSS);i++) {
                    double elapsed=.25*i, t=SpearFlight.clock(crossing,elapsed);
                    double travel=SpearFlight.advance(radius,t);
                    h.assertTrue(travel>previous,"Spear froze or reversed at "+t);
                    if(elapsed<=crossing) h.assertTrue(Math.abs(travel-PatternGeometry.wallTravel(
                            radius,crossing,elapsed))<1e-6,"Changed roof crossing");
                    if(t<=SpearFlight.BREAK) h.assertTrue(SpearFlight.fade(t)==1,"Premature fade");
                    previous=travel;
                }
            }
            h.assertTrue(SpearFlight.advance(radius,SpearFlight.BREAK)-radius>50
                    && SpearFlight.fade(SpearFlight.END)==0,"Overrun faded within the castle or never expired");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="outer_volley")
    public static void spearsCrossEdgeOnce(GameTestHelper h) {
        try(var f=new Fight(h,1)) {
            var outside=f.player("Beyond",-0.5,0,18);
            var gap=f.player("Gap",-5,0,18);
            var above=f.player("Above",-0.5,6,18);
            f.animal(f.c.add(1.5,.48,18));
            f.start();
            f.step(65);
            h.assertTrue(f.main.hits==1 && f.main.total==expectedDamage(20),"Changed roof damage");
            h.assertTrue(outside.hits==0 && f.cow.hits==0,"Strike arrived before the tips");
            f.step(5);
            h.assertTrue(f.boss.cast==null && f.boss.recovery==80,"Overrun delayed recovery");
            for(int i=0;i<50;i++) {
                f.step(1);
                if(outside.hits==1) outside.setPos(f.c.add(-.5,0,21));
            }
            h.assertTrue(outside.hits==1 && outside.total==expectedDamage(200),"Repeated or missing outer player hit");
            h.assertTrue(f.cow.hits==1 && f.cow.total==100,"Missing or repeated animal hit");
            h.assertTrue(gap.hits==0 && above.hits==0,"Overrun closed a gap or ignored height");
            h.assertTrue(f.main.total==expectedDamage(20) && f.boss.spears.isEmpty(),"Overrun lingered or hit the roof twice");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="outer_volley")
    public static void crossWallContinuesWest(GameTestHelper h) {
        try(var f=new Fight(h,101)) {
            f.start();
            f.step(63);
            var west=f.player("West",-18,0,.5);
            var gap=f.player("WestGap",-18,0,5);
            f.step(20);
            h.assertTrue(west.hits==0 && f.main.hits==2 && f.main.total==expectedDamage(40),"Cross wall timing");
            f.step(50);
            h.assertTrue(west.hits==1 && west.total==expectedDamage(200) && gap.hits==0,"Wrong westbound axis or gap");
            h.assertTrue(f.main.total==expectedDamage(40) && f.boss.spears.isEmpty(),"Cross wall did not expire");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="outer_volley")
    public static void openGateKeepsItsOwnGap(GameTestHelper h) {
        try(var f=new Fight(h,1)) {
            f.start(f.player("Relay",0,0,0));
            f.step(CoopRules.prep(1)+18);
            var lead=(Pilot)f.boss.focus();
            var runner=f.boss.team().get(1);
            h.assertTrue(f.boss.cast instanceof CoopCast && f.boss.siteOf(runner)==1,"No gate relay");
            lead.setPos(f.c.add(-4,1,2));
            lead.setOnGround(false);
            f.step(10); // Clear the low wave away from the centre. The unlocked gap stays centred.
            lead.setPos(f.c);
            lead.setOnGround(true);
            f.step(42);
            f.boss.cast.strike(runner,11);
            float before=lead.total;
            var centre=f.player("Open",0,0,18);
            var side=f.player("Closed",-4.5,0,18);
            f.step(35);
            h.assertTrue(lead.total==before && side.hits==0,"Gate timing or gap");
            f.step(6);
            h.assertTrue(f.boss.cast==null && lead.total==before,"Gate recovery");
            f.step(50);
            h.assertTrue(centre.hits==0 && side.hits==1 && side.total==expectedDamage(200),"Lost the gate's live gap");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="outer_volley")
    public static void stoppingClearsFlyingSpears(GameTestHelper h) {
        try(var f=new Fight(h,1)) {
            var outside=f.player("Stop",.5,0,18);
            f.start();
            f.step(66);
            h.assertTrue(!f.boss.spears.isEmpty() && outside.hits==0,"Missing departing volley");
            f.boss.discard();
            h.assertTrue(f.boss.spears.isEmpty() && f.boss.team().isEmpty(),"Discard left an active volley");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="outer_volley")
    public static void flankRespectsOccupiedRoof(GameTestHelper h) {
        try(var f=new Fight(h,1)) {
            // Place a second roof across the same western wing farther downstream.
            f.boss.arena.sites[2]=f.c.add(-12,0,16);
            f.start();
            f.step(PatternGeometry.WALL_FORM+1);
            var frame=Fx.take(f.main);
            var wing=frame.paths().stream().filter(p->p.kind()==Fx.Cue.VOLLEY)
                    .map(p->SpearFlight.wing(frame.scene(),p,-1)).filter(w->w!=null)
                    .findFirst().orElseThrow();
            var exposed=f.player("OpenWing",wing.tip(0,9.25).add(0,-.9,0));
            var protectedPlayer=f.player("WingRoof",wing.tip(0,18).add(0,-.9,0));
            f.step(PatternGeometry.wallLaunch(false)+12-f.boss.tickCount);
            h.assertTrue(exposed.hits==0,"Wing damaged before reaching the target");
            f.step(7);
            h.assertTrue(exposed.hits==1 && exposed.total==expectedDamage(200),"Visible flank tip missed its target");
            f.step(50);
            h.assertTrue(exposed.hits==1 && protectedPlayer.hits==0 && f.main.total==expectedDamage(20),
                    "Duplicate flank hit or outer damage on a playable floor");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="outer_volley")
    public static void rotatingRainHitsOncePerSalvo(GameTestHelper h) {
        for(int skill:new int[]{7,107}) try(var f=new Fight(h,skill)) {
            f.start();
            f.step(1);
            var frame=Fx.take(f.main);
            var cue=skill==7?Fx.Cue.SWEEP:Fx.Cue.THUNDER_SWEEP;
            var path=frame.paths().stream().filter(p->p.kind()==cue).findFirst().orElseThrow();
            var plan=CastleBarrage.plan(frame.scene(),path);
            // Follow two distinct visible points from the same launch. Both fit in the loaded
            // template. The target has no hurt cooldown, so only the shared salvo can deduplicate.
            var lanes=plan.lances().stream().filter(l->{
                var d=l.point(.5).subtract(f.c);
                return Math.abs(d.x)<10 && d.z>14 && d.z<20;
            }).sorted(Comparator.comparingDouble(l->l.fired()+l.travel()*.5)).toList();
            h.assertTrue(lanes.size()>=2,"Missing rain samples for "+skill);
            var early=lanes.get(0);
            var late=lanes.get(lanes.size()-1);
            f.animal(early.point(.5).add(0,-.7,0));
            f.step((int)(early.fired()+early.travel()*.5));
            h.assertTrue(f.cow.hits==1 && f.cow.total==90,"First rain tip missed for "+skill);
            f.cow.setPos(late.point(.5).add(0,-.7,0));
            f.step(32-f.boss.tickCount);
            h.assertTrue(f.cow.hits==1 && f.cow.total==90,"Two pins charged one target twice for "+skill);
            h.assertTrue(f.main.hits==1 && f.main.total==expectedDamage(18),"Changed normal pin damage for "+skill);
            f.cow.discard();
            f.step(64+CastleBarrage.LIFE+1-f.boss.tickCount);
            h.assertTrue(f.boss.spears.isEmpty(),"Rain remained after the third salvo for "+skill);
        }
        h.succeed();
    }
}
