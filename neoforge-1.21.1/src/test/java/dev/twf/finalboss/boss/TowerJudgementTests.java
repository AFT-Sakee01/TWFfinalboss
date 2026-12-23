package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.combat.WeaponCombat;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Exercise the encounter through its ordinary tick, melee and relic damage entry points. */
@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class TowerJudgementTests {
    private static final class Pilot extends FakePlayer {
        int kills, ordinaryHits, warnings, executions, slot, fieldHits;
        boolean creative;
        Pilot(GameTestHelper h,String name) {
            super(h.getLevel(),new GameProfile(UUID.randomUUID(),name));
        }
        @Override public boolean isCreative() { return creative; }
        @Override public boolean isInvulnerableTo(DamageSource source) { return false; }
        @Override public boolean hurt(DamageSource source,float amount) {
            if(source.is(DamageTypes.GENERIC_KILL)) kills++;
            else {
                ordinaryHits++;
                if(!source.scalesWithDifficulty() && amount==20) fieldHits++;
            }
            return true; // Stay alive so duplicate executions remain observable.
        }
        void stand(Vec3 feet) {
            setPos(feet);
            getAbilities().flying=false;
            setOnGround(true);
        }
        void fly(Vec3 floor) {
            setPos(floor.add(0,1.5,0));
            setOnGround(false);
            getAbilities().flying=true;
        }
        void read(GameTestHelper h) {
            for(var path:Fx.take(this).paths()) if(path.kind()==Fx.Cue.VERDICT) {
                if(path.color()==0xc092ff && path.duration()==10) warnings++;
                else if(path.color()==0xff3859 && path.duration()==14) executions++;
                else h.fail("Unexpected judgement cue "+path);
            }
        }
        void clean(GameTestHelper h) {
            h.assertTrue(warnings==0 && executions==0 && kills==0,
                    "False judgement on "+getScoreboardName()+" warnings="+warnings+" executions="+executions+" kills="+kills);
        }
    }

    private static final class Fight implements AutoCloseable {
        final GameTestHelper h;
        final ApocalypseKnight boss;
        final Vec3 c;
        final Pilot main;
        final List<Pilot> players;

        Fight(GameTestHelper h,boolean duo) {
            this.h=h;
            // Isolate from neighbouring templates and retain the fractional height of the field.
            c=h.absoluteVec(new Vec3(12.5,54.5625,12.5));
            var arena=new TowerArena(h.getLevel(),c,10,true);
            arena.sites[1]=c.add(-8,10,8);
            boss=KnightRegistry.KNIGHT.get().create(h.getLevel());
            boss.prepare(arena,0);
            main=new Pilot(h,"JudgementLead");
            players=duo ? List.of(main,new Pilot(h,"JudgementRelay")) : List.of(main);
            for(var player:players) {
                player.stand(c);
                h.assertTrue(boss.join(player),"Admission failed");
            }
            boss.countdown=0;
        }
        void step(int ticks) {
            for(int i=0;i<ticks;i++) {
                boss.tickCount++;
                boss.tick();
                for(var p:players) {
                    // The fake connection cannot apply portal teleports.
                    int slot=boss.siteOf(p);
                    if(slot!=p.slot) {
                        p.slot=slot;
                        p.stand(boss.site(slot));
                    }
                    p.read(h);
                }
            }
        }
        void landing() {
            // Wait for the first real landing. The solo wall now flows directly into the plunge.
            if(players.size()==1) {
                step(70);
                h.assertTrue(boss.recovery==0 && boss.flying() && KnightTransit.to(boss.motion())==4,
                        "Solo opener failed to link to the plunge");
            }
            for(int i=0;i<170 && boss.recovery==0;i++) step(1);
            if(players.size()==1) h.assertTrue(boss.recovery==80 && KnightTransit.from(boss.motion())==4,
                    "Plunge skipped its counterattack window");
            h.assertTrue(boss.recovery>=70,"No ground attack window");
            main.clean(h);
        }
        @Override public void close() {
            boss.discard();
            for(var p:players) Fx.take(p);
        }
    }

    @GameTest(template="arena",batch="tower_judgement")
    public static void jumpingBetweenAttacks(GameTestHelper h) {
        try(var f=new Fight(h,false)) {
            f.landing();
            for(int jump=0;jump<4;jump++) {
                for(int i=1;i<=14;i++) {
                    f.main.setPos(f.c.add(0,.022*i*(15-i),0));
                    f.main.setOnGround(false);
                    f.step(1);
                    if(i==7) h.assertTrue(WeaponCombat.hurt(f.main,f.boss,4),"Normal jump blocked a relic hit");
                }
                f.main.stand(f.c);
                f.step(1);
            }
            f.main.clean(h);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="tower_judgement")
    public static void relayOnElevatedRoof(GameTestHelper h) {
        try(var f=new Fight(h,true)) {
            f.step(CoopRules.prep(1));
            var runner=f.players.stream().filter(p->f.boss.siteOf(p)==1).findFirst().orElseThrow();
            h.assertTrue(runner.getY()==f.c.y+10,"Never reached upper roof");
            f.step(90);
            h.assertTrue(f.boss.siteOf(runner)==1,"Relay left before the gate closed");
            f.step(70);
            h.assertTrue(f.boss.siteOf(runner)==0 && runner.getY()==f.c.y,"Missing return from relay");
            for(var p:f.players) p.clean(h);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="tower_judgement")
    public static void flyingAttackAndVerdict(GameTestHelper h) {
        try(var f=new Fight(h,false)) {
            f.landing();
            var p=f.main;
            float before=f.boss.getHealth();
            p.fly(f.c);
            h.assertFalse(f.boss.hurt(p.damageSources().playerAttack(p),8),"Flying melee hit accepted");
            p.read(h);
            h.assertTrue(f.boss.getHealth()==before && p.warnings==1 && p.kills==0 && p.executions==0,
                    "First hit did not give a warning without damage");
            for(int i=0;i<45;i++) {
                p.fly(f.c);
                f.step(1);
            }
            h.assertTrue(p.kills==1 && p.executions==1,"Expected one lethal strike and one red path");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="tower_judgement")
    public static void falseGroundFlag(GameTestHelper h) {
        try(var f=new Fight(h,false)) {
            f.landing();
            for(int i=0;i<50;i++) {
                f.main.stand(f.c.add(0,3.3,0));
                f.step(1);
            }
            h.assertTrue(f.main.warnings>0 && f.main.kills==1 && f.main.executions==1,
                    "Raised position escaped using the ground flag");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="tower_judgement")
    public static void returnAfterWarning(GameTestHelper h) {
        try(var f=new Fight(h,false)) {
            f.landing();
            var p=f.main;
            float before=f.boss.getHealth();
            p.fly(f.c);
            h.assertFalse(WeaponCombat.hurt(p,f.boss,8),"Flying relic hit accepted");
            p.read(h);
            h.assertTrue(p.warnings==1 && f.boss.getHealth()==before,"Missing relic warning");
            p.stand(f.c);
            f.step(24);
            h.assertTrue(WeaponCombat.hurt(p,f.boss,8) && f.boss.getHealth()<before,"Grounded counterattack still blocked");
            f.step(35);
            h.assertTrue(p.kills==0 && p.executions==0,"Landed player was still executed");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="tower_judgement")
    public static void idleAndCreativeFlight(GameTestHelper h) {
        try(var f=new Fight(h,false)) {
            // A corner of the legal square lies beyond its circular inscribed radius.
            f.main.stand(f.c.add(8.5,0,-8.5));
            f.landing();
            h.assertTrue(f.main.ordinaryHits>0,"Idle ground target never encountered the ordinary attack");
            f.main.creative=true;
            f.main.fly(f.c);
            f.step(65);
            f.main.clean(h);
        }
        h.succeed();
    }

    private static boolean teleportCanceled(ServerPlayer p,Vec3 target) {
        return NeoForge.EVENT_BUS.post(new EntityTeleportEvent(p,target.x,target.y,target.z)).isCanceled();
    }

    // Called by the generated-castle fixture, with a real player and network teleport handler.
    static void checkNaturalRoof(GameTestHelper h,ApocalypseKnight boss,ServerPlayer p) {
        int countdown=boss.countdown;
        var entry=p.position();
        var c=boss.center();
        var edge=c.add(24.15,0,2);
        var tower=c.add(21,0,-21);
        boss.countdown=0;
        try {
            h.assertTrue(boss.judgement.active(p),"Natural roof judgement inactive");
            for(var point:List.of(edge,c.add(-19,0,-19),boss.site(5))) {
                h.assertFalse(teleportCanceled(p,point),"Legal stone rejected "+point);
                p.setPos(point);
                boss.judgement.sample(p);
                boss.arena.guard(p);
                h.assertTrue(p.position().equals(point) && boss.judgement.permit(p,p.damageSources().playerAttack(p))
                        && boss.judgement.protectedSpace(BlockPos.containing(point)),"Invalid edge guard at "+point);
            }
            p.setPos(edge);
            p.getAbilities().flying=true;
            h.assertFalse(boss.judgement.permit(p,p.damageSources().playerAttack(p)),"Flight allowed at the edge");
            p.getAbilities().flying=false;
            h.assertTrue(teleportCanceled(p,tower) && teleportCanceled(p,c.add(24.6,0,2)),
                    "Teleport into a tower or beyond the stone accepted");
            p.setPos(tower);
            h.assertFalse(boss.judgement.permit(p,p.damageSources().playerAttack(p)),"Corner tower counted as floor");
            boss.arena.guard(p);
            h.assertTrue(boss.arena.contains(0,p.position()) && p.level().noCollision(p,p.getBoundingBox()),
                    "Guard did not find a walkable return point");
        } finally {
            p.getAbilities().flying=false;
            p.setPos(entry);
            boss.judgement.reset(p);
            boss.countdown=countdown;
            Fx.take(p);
        }
    }

    @GameTest(template="arena",batch="tower_judgement")
    public static void teleportWithinOrBeyondRoof(GameTestHelper h) {
        try(var f=new Fight(h,false)) {
            f.landing();
            var p=f.main;
            var inside=f.c.add(4,0,-2);
            h.assertFalse(teleportCanceled(p,inside),"Valid on-roof teleport canceled");
            p.stand(inside);
            f.step(1);
            p.clean(h);
            var outside=f.c.add(f.boss.radius()+5,0,0);
            h.assertTrue(teleportCanceled(p,outside),"First off-roof teleport accepted");
            p.read(h);
            h.assertTrue(p.warnings==1 && p.executions==0 && p.kills==0,"Teleport warning missing");
            f.step(25);
            h.assertTrue(teleportCanceled(p,outside),"Repeated off-roof teleport accepted");
            p.read(h);
            h.assertTrue(p.executions==1 && p.kills==1,"Repeated teleport evaded judgement");
        }
        h.succeed();
    }

    // Forge fires the placement event after changing the world. The caller must undo a
    // canceled placement, just as the item-use hook would when returning from the event.
    private static void placeUnderfoot(Fight f) {
        var h=f.h;
        var level=h.getLevel();
        var pos=BlockPos.containing(f.c).above();
        var snapshot=BlockSnapshot.create(level.dimension(),level,pos);
        f.main.setPos(Vec3.atBottomCenterOf(pos.above()));
        f.main.setOnGround(false);
        try {
            h.assertTrue(level.setBlock(pos,Blocks.STONE.defaultBlockState(),2),"Test placement failed");
            var event=new BlockEvent.EntityPlaceEvent(snapshot,level.getBlockState(pos.below()),f.main);
            h.assertTrue(NeoForge.EVENT_BUS.post(event).isCanceled(),"Underfoot block placement allowed");
            f.main.read(h);
        } finally {
            snapshot.restore(2);
            f.main.stand(f.c);
        }
        h.assertTrue(level.getBlockState(pos)==snapshot.getState(),"Test block left on roof");
    }

    @GameTest(template="arena",batch="tower_judgement")
    public static void buildUpFromRoof(GameTestHelper h) {
        try(var f=new Fight(h,false)) {
            f.landing();
            var p=f.main;
            placeUnderfoot(f);
            h.assertTrue(p.warnings==1 && p.executions==0 && p.kills==0,"Underfoot block warning missing");
            f.step(25);
            placeUnderfoot(f);
            h.assertTrue(p.executions==1 && p.kills==1,"Repeated pillar building evaded judgement");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="tower_judgement")
    public static void farDisplacementKeepsMembership(GameTestHelper h) {
        try(var f=new Fight(h,false)) {
            f.landing();
            var p=f.main;
            p.stand(f.c.add(160,0,0)); // Beyond even the castle, without a Forge teleport event.
            f.step(1);
            h.assertTrue(f.boss.team().contains(p) && !f.boss.isRemoved(),"Far displacement silently ended the fight");
            h.assertTrue(p.warnings==1 && p.kills==0 && p.executions==0,"Missing displacement warning");
            p.stand(f.c); // Apply the correction ignored by FakePlayer's connection.
            f.step(45);
            h.assertTrue(f.boss.team().contains(p) && p.executions==0 && p.kills==0,
                    "Corrected player removed or executed");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="tower_judgement")
    public static void castleExitFieldAndAttackOrigins(GameTestHelper h) {
        for(int phase=1;phase<=3;phase++) try(var f=new Fight(h,false)) {
            var p=f.main;
            var k=f.boss;
            k.rotation.enter(phase);
            k.recovery=450;
            f.step(1);
            var legal=new Arrow(h.getLevel(),p,new ItemStack(Items.ARROW),null);
            k.judgement.launch(p,legal);
            Vec3 off=f.c.add(32,9,0);
            p.stand(off);
            var denied=new Arrow(h.getLevel(),p,new ItemStack(Items.ARROW),null);
            k.judgement.launch(p,denied);
            float hp=k.getHealth();
            h.assertTrue(!k.allowsDamage(p) && !k.hurt(p.damageSources().playerAttack(p),8)
                    && !WeaponCombat.hurt(p,k,8) && !k.hurt(p.damageSources().arrow(legal,p),8),
                    "Off-platform damage accepted in phase "+phase);
            k.fixed(p,20);
            h.assertTrue(k.getHealth()==hp,"Delayed hit from outside damaged the rider");
            f.step(60);
            h.assertTrue(p.fieldHits==0 && p.position().equals(off),"Early hit or forced return");
            f.step(1);
            h.assertTrue(p.fieldHits==1,"First zone hit missing at tick 61");
            f.step(19);
            h.assertTrue(p.fieldHits==1,"Field fired between pulses");
            f.step(1);
            h.assertTrue(p.fieldHits==2,"No second pulse at tick 81");
            p.stand(f.c);
            f.step(1);
            h.assertFalse(k.hurt(p.damageSources().arrow(denied,p),8),"Off-site arrow counted after return");
            h.assertTrue(k.hurt(p.damageSources().playerAttack(p),8),"Return did not restore legal attacks");
            p.stand(off);
            f.step(60);
            h.assertTrue(p.fieldHits==2,"Separated trips shared a timer");
            k.rotation.enter(4);
            f.step(65);
            h.assertTrue(p.fieldHits==2 && k.judgement.inBattle(p),"Flight inherited a ground penalty");
            p.clean(h);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="tower_judgement")
    public static void finaleFieldFollowsFeet(GameTestHelper h) {
        try(var f=new Fight(h,true)) {
            var high=f.main;
            var low=f.players.get(1);
            f.boss.rotation.enter(5);
            f.boss.setHealth(20);
            f.boss.fixed(high,99999);
            var surface=f.c.add(40,0,0);
            high.stand(surface);
            low.stand(surface.add(0,-.01,0));
            f.step(LastJudgment.RETURN+60);
            h.assertTrue(low.fieldHits==0,"Recall or grace was charged");
            f.step(21);
            h.assertTrue(low.fieldHits==2 && high.fieldHits==0,"Foot height or independent clocks incorrect");
            low.stand(surface);
            f.step(1);
            low.stand(surface.add(0,-4,0));
            f.step(60);
            h.assertTrue(low.fieldHits==2,"Rising to the deck did not clear exposure");
            f.step(1);
            h.assertTrue(low.fieldHits==3,"Missing pulse after second dive");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="tower_judgement")
    public static void onlyFallenFighterCanReenter(GameTestHelper h) {
        try(var f=new Fight(h,true)) {
            var k=f.boss;
            k.recovery=400;
            f.main.setHealth(0);
            f.step(1);
            var level=h.getLevel();
            var p=new ServerPlayer(level.getServer(),level,f.main.getGameProfile(),ClientInformation.createDefault()) {
                float incoming;
                @Override public boolean hurt(DamageSource source,float amount) {
                    incoming+=amount;
                    return super.hurt(source,amount);
                }
            };
            new ServerGamePacketListenerImpl(level.getServer(),new Connection(PacketFlow.SERVERBOUND),p,CommonListenerCookie.createInitial(p.getGameProfile(),false)) {
                @Override public void send(Packet<?> packet,PacketSendListener listener) {}
            };
            Vec3 off=f.c.add(31,0,0);
            p.setPos(off);
            level.addNewPlayer(p);
            try {
                float hp=k.getHealth()-12;
                k.setHealth(hp);
                // Tick the respawned player too, including vanilla spawn protection.
                for(int i=0;i<90;i++) { p.tick(); f.step(1); }
                h.assertTrue(!TowerEvents.inFight(p) && p.position().equals(off) && p.getHealth()==20
                        && !k.hurt(p.damageSources().playerAttack(p),8),"Approaching player enrolled or punished");
                p.setPos(f.c);
                f.step(1);
                h.assertTrue(TowerEvents.current(p)==k && k.team().size()==2 && k.getHealth()==hp
                        && k.allowsDamage(p),"Reentry failed or healed the boss");
                p.setPos(off);
                f.step(60);
                h.assertTrue(p.position().equals(off) && p.getHealth()==20 && p.incoming==0,"Early correction or inherited penalty");
                f.step(1);
                System.out.println("Reentry field after 61 ticks: raw="+p.incoming+" hp="+p.getHealth()+" difficulty="+level.getDifficulty());
                h.assertTrue(p.incoming==20 && p.getHealth()==0,
                        "Departure after reentry was not charged");
            } finally {
                k.leave(p);
                Fx.take(p);
                level.removePlayerImmediately(p,Entity.RemovalReason.DISCARDED);
            }
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="tower_judgement")
    public static void shotsRememberReleasePoint(GameTestHelper h) {
        try(var f=new Fight(h,false)) {
            f.landing();
            var p=f.main;
            var ok=new Arrow(h.getLevel(),p,new ItemStack(Items.ARROW),null);
            NeoForge.EVENT_BUS.post(new EntityJoinLevelEvent(ok,h.getLevel()));
            p.fly(f.c);
            var denied=new Arrow(h.getLevel(),p,new ItemStack(Items.ARROW),null);
            NeoForge.EVENT_BUS.post(new EntityJoinLevelEvent(denied,h.getLevel()));
            h.assertTrue(f.boss.hurt(p.damageSources().arrow(ok,p),4),"Legal arrow blamed for later flight");
            p.read(h);
            p.clean(h);
            p.stand(f.c);
            f.step(12);
            h.assertFalse(f.boss.hurt(p.damageSources().arrow(denied,p),8),"Landing laundered an airborne arrow");
            p.read(h);
            h.assertTrue(p.warnings==1 && p.kills==0,"Illegal shot did not bind its archer");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="tower_judgement")
    public static void cancelExitAndPortal(GameTestHelper h) {
        try(var f=new Fight(h,false)) {
            var p=f.main;
            h.assertTrue(TowerEvents.leave(p)==0 && TowerEvents.inFight(p),"In-combat exit bypass");
            p.read(h);
            h.assertTrue(p.warnings==1,"Missing escape warning");
            f.step(24);
            h.assertTrue(NeoForge.EVENT_BUS.post(new EntityTravelToDimensionEvent(p,Level.NETHER)).isCanceled(),
                    "Portal bypass");
            p.read(h);
            h.assertTrue(p.kills==1 && p.executions==1,"Ignoring the exit lock should cause a single verdict");
        }
        try(var f=new Fight(h,false)) {
            f.boss.countdown=50;
            h.assertTrue(TowerEvents.leave(f.main)==1 && !TowerEvents.inFight(f.main),"Countdown trapped a player");
            f.main.read(h);
            f.main.clean(h);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="tower_judgement")
    public static void instantVerdictThroughTotem(GameTestHelper h) {
        var level=h.getLevel();
        var player=new ServerPlayer(level.getServer(),level,new GameProfile(UUID.randomUUID(),"TrialWitness"),ClientInformation.createDefault());
        new ServerGamePacketListenerImpl(level.getServer(),new Connection(PacketFlow.SERVERBOUND),player,CommonListenerCookie.createInitial(player.getGameProfile(),false)) {
            @Override public void send(Packet<?> packet,PacketSendListener listener) {}
        };
        var c=h.absoluteVec(new Vec3(12.5,54.5625,12.5));
        player.setPos(c);
        level.addNewPlayer(player);
        var knight=KnightRegistry.KNIGHT.get().create(level);
        try {
            knight.prepare(new TowerArena(level,c,10,true),1);
            h.assertTrue(knight.join(player),"Could not admit survival witness");
            knight.countdown=0;
            player.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(Items.TOTEM_OF_UNDYING));
            player.setAbsorptionAmount(200);
            player.invulnerableTime=20;
            var first=player.position();
            h.assertTrue(TowerEvents.leave(player)==0 && player.isAlive(),"First escape did not warn");
            for(int i=0;i<21;i++) { knight.tickCount++; knight.tick(); }
            h.assertTrue(player.isAlive() && first.distanceToSqr(player.position())<.01,"Player moved before judgement");
            h.assertTrue(TowerEvents.leave(player)==0 && !player.isAlive(),"Totem or invulnerability stopped the verdict");
            knight.tickCount++;
            knight.tick();
            h.assertTrue(!TowerEvents.inFight(player) && knight.isRemoved(),"Dead player left the arena locked");
        } finally {
            knight.discard();
            Fx.take(player);
            level.removePlayerImmediately(player,Entity.RemovalReason.DISCARDED);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="tower_judgement")
    public static void cornerDamageNeverCondemns(GameTestHelper h) {
        try(var f=new Fight(h,false)) {
            var p=f.main;
            p.stand(f.c.add(10.1,0,10.1));
            for(int i=0;i<10;i++) {
                f.step(17);
                h.assertTrue(WeaponCombat.hurt(p,f.boss,2),"Legitimate edge hit denied");
            }
            // Simulate the lip of a wind push. The normal guard corrects this without a verdict.
            p.stand(f.c.add(10.13,0,10.1));
            f.step(2);
            p.stand(f.c);
            f.step(1);
            p.clean(h);
        }
        h.succeed();
    }
}
