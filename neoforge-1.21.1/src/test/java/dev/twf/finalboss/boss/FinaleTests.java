package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.combat.WeaponCombat;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class FinaleTests {
    private static final class Pilot extends FakePlayer {
        float total;
        boolean lethal,creative;
        @Override public boolean isCreative() { return creative; }

        Pilot(GameTestHelper h,String name,Vec3 position) {
            super(h.getLevel(),new GameProfile(UUID.randomUUID(),name));
            setPos(position);
            setOnGround(true);
        }

        @Override public boolean hurt(DamageSource source,float amount) {
            total+=amount;
            if(lethal) setHealth(0);
            return true;
        }
    }

    private static final class Trial implements AutoCloseable {
        final GameTestHelper h;
        final ApocalypseKnight k;
        final Pilot a, b;
        final Vec3 roof;

        Trial(GameTestHelper h,boolean training) {
            this.h=h;
            k=KnightRegistry.KNIGHT.get().create(h.getLevel());
            roof=h.absoluteVec(new Vec3(10.5,126,10.5));
            k.prepare(new TowerArena(h.getLevel(),roof,10,true),training?703:0);
            a=new Pilot(h,"LastAttacker",roof);
            b=new Pilot(h,"LastPilot",roof.add(0,0,3));
            h.assertTrue(k.join(a) && k.join(b),"Could not admit both pilots");
            k.countdown=0;
            a.setPos(roof);
            b.setPos(roof.add(0,0,3));
        }

        void airborne() {
            k.rotation.enter(5);
            k.setHealth(20);
            a.setPos(roof.add(-110,49,84));
            b.setPos(roof.add(105,-67,-81));
            k.pose(a.position().add(0,1,1),a.position(),true);
            k.cast=new AerialCast(k,703);
            tick();
            h.assertTrue(k.cast instanceof AerialCast && k.airBattle() && k.distanceToSqr(roof)>10000,
                    "Expected a live attack away from the roof");
        }

        void tick() {
            int age=k.finaleAge();
            k.tickCount++;
            k.tick();
            for(var player:new Pilot[]{a,b}) {
                Fx.Frame frame=Fx.take(player);
                h.assertTrue(frame.shapes().size()<Fx.MAX_SHAPES && frame.paths().size()<Fx.MAX_PATHS,
                        "Finale exceeded the observer packet budget");
                if(!player.isAlive() || k.isRemoved())
                    h.assertTrue(frame.shapes().stream().noneMatch(s->s.kind()==Fx.Kind.NOVA),
                            "Defeat fired the victory burst");
                if(k.inFinale() && k.team().contains(player)) {
                    h.assertTrue(k.isInvulnerable() && !k.allowsDamage(player)
                                    && frame.shapes().stream().anyMatch(s->s.kind()==Fx.Kind.LAST_STAND
                                    && s.width()==age && s.a().distanceToSqr(k.position().add(0,2,0))<.0001),
                            "Missing shield or stale remote effects at "+age);
                }
            }
        }

        void reach(int age) {
            for(int i=0;i<640 && k.inFinale() && k.finaleAge()<age;i++) {
                int before=k.finaleAge();
                tick();
                h.assertTrue(k.isAlive() && k.inFinale() && k.finaleAge()==before+1,
                        "Survival clock jumped or ended at "+before);
            }
            h.assertTrue(k.inFinale() && k.finaleAge()==age,"Failed to reach finale tick "+age);
        }

        void checkCleanup() {
            h.assertTrue(k.team().isEmpty() && k.arena.slots.isEmpty(),"Encounter roster still active");
            for(var player:new Pilot[]{a,b})
                h.assertTrue(!player.getAbilities().mayfly && !player.getAbilities().flying
                                && !TowerEvents.inFight(player)
                                && !player.getPersistentData().contains("twffinalboss:flight")
                                && !player.getPersistentData().contains("twffinalboss:return"),
                        "Survival battle leaked flight or arena membership");
        }

        @Override public void close() {
            k.discard();
            LootChecks.clear(k.arena);
            Fx.take(a);
            Fx.take(b);
        }
    }

    @GameTest(template="arena",batch="castle_air")
    public static void finalePiercesCastleFloor(GameTestHelper h) {
        float[] reference=new float[LastJudgment.DURATION];
        for(boolean blocked:new boolean[]{false,true}) try(var f=new Trial(h,false)) {
            f.k.rotation.enter(5);
            f.k.setHealth(20);
            f.k.fixed(f.a,99999);
            Vec3 underneath=f.roof.add(0,-32,0);
            f.b.setOnGround(false);
            f.b.setPos(underneath);
            f.reach(0);
            var level=h.getLevel();
            BlockPos center=BlockPos.containing(f.roof.add(0,-14,0));
            var saved=new java.util.HashMap<BlockPos,net.minecraft.world.level.block.state.BlockState>();
            try {
                if(blocked) for(BlockPos p:BlockPos.betweenClosed(center.offset(-2,-1,-2),center.offset(2,1,2))) {
                    saved.put(p.immutable(),level.getBlockState(p));
                    level.setBlock(p,Blocks.BEDROCK.defaultBlockState(),2);
                }
                h.assertTrue(f.b.hasLineOfSight(f.k)!=blocked,"Incorrect line of sight for floor test");
                for(int t=0;t<reference.length;t++) {
                    f.tick();
                    if(!blocked) reference[t]=f.b.total;
                    else h.assertTrue(f.b.total==reference[t],"Floor stopped a projectile at "+t);
                }
                h.assertTrue(f.b.total>0,"No hits below the tower");
                System.out.println("Finale below roof -32 bedrock="+blocked+" damage="+f.b.total);
            } finally {
                saved.forEach((p,state)->level.setBlock(p,state,2));
            }
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_air")
    public static void finaleCurvesMatchSweeps(GameTestHelper h) {
        Vec3 origin=new Vec3(19,42,-21), target=origin.add(-3,7,.5);
        for(int kind=LastThread.SCISSORS;kind<=LastThread.WAKE;kind++) {
            int key=LastThread.key(kind,1,true);
            Vec3[][] a=new Vec3[4][], b=new Vec3[4][];
            for(int t=1;t<=LastThread.end(key);t++) {
                LastThread.visit(origin,target,key,t-1,(j,line,r,live)->a[j]=line);
                LastThread.visit(origin,target,key,t,(j,line,r,live)->b[j]=line);
                LastThread.sample(origin,target,key,t-.5,(j,line,r,live)->{
                    for(int i=0;i<line.length;i++)
                        h.assertTrue(line[i].distanceToSqr(a[j][i].lerp(b[j][i],.5))<1e-10,
                                "Rendered edge left its server sweep");
                });
            }
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_air")
    public static void finaleCannotBeSkippedByBurst(GameTestHelper h) {
        for(int phase=1;phase<=2;phase++) try(var f=new Trial(h,false)) {
            f.k.rotation.enter(phase);
            float floor=f.k.getMaxHealth()*Rotation.threshold(phase);
            f.k.setHealth(floor+10);
            if(phase==1) h.assertTrue(WeaponCombat.hurt(f.a,f.k,99999),"Early weapon burst refused");
            else f.k.fixed(f.a,99999);
            h.assertTrue(f.k.isAlive() && !f.k.inFinale()
                            && f.k.getHealth()==floor
                            && f.k.rotation.pending(f.k.getHealth()/f.k.getMaxHealth())
                            && f.k.arena.lootChest==null,
                    "A single phase "+phase+" hit skipped the aerial stages or the finale");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_air")
    public static void finaleHoldsTowerAndRewardsLastPilot(GameTestHelper h) {
        try(var f=new Trial(h,false)) {
            f.airborne();
            var k=f.k;
            var low=f.b.position();
            h.assertTrue(k.hurt(f.a.damageSources().playerAttack(f.a),99999)
                            && k.inFinale() && k.isAlive() && k.finaleAge()==-40,
                    "Lethal player hit did not begin the return flight");
            float hp=k.getHealth();
            h.assertTrue(hp>0 && !k.allowsDamage(f.a) && !WeaponCombat.hurt(f.a,k,500)
                            && !k.hurt(f.b.damageSources().playerAttack(f.b),99999),
                    "Rider vulnerable during return");
            k.fixed(f.b,99999);
            h.assertTrue(k.getHealth()==hp && k.finaleAge()==-40,"Return flight reset by a fixed hit");
            f.reach(0);
            h.assertTrue(k.position().distanceToSqr(f.roof)<.0001 && f.a.total==0 && f.b.total==0,
                    "Barrage began before the rider reached the tower");
            f.reach(260);
            h.assertTrue(f.a.total>0 && f.b.total>0 && f.b.position().equals(low),
                    "Castle fire missed a stationary upper or underground pilot");
            f.a.setHealth(0);
            f.reach(599);
            h.assertTrue(k.team().size()==1 && k.team().contains(f.b)
                            && f.b.getAbilities().mayfly && !f.a.getAbilities().mayfly
                            && !k.allowsDamage(f.b) && !WeaponCombat.hurt(f.b,k,99999)
                            && !k.hurt(f.b.damageSources().playerAttack(f.b),99999)
                            && k.position().distanceToSqr(f.roof)<.0001,
                    "Rider resumed attacks, dropped immunity or lost surviving pilot");
            k.fixed(f.b,500);
            h.assertTrue(k.getHealth()==hp && k.finaleAge()==599 && k.arena.lootChest==null,
                    "Premature victory or damaged shield during the last second");
            f.tick();
            h.assertTrue(!k.isAlive() && Victory.claim(f.a,1)==0 && Victory.claim(f.b,1)==0,
                    "Last pilot did not win after the original attacker fell");
            LootChecks.chest(h,k.arena,1);
            f.checkCleanup();
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_air")
    public static void singleVictoryNova(GameTestHelper h) {
        try(var f=new Trial(h,false)) {
            f.airborne();
            f.k.fixed(f.a,99999);
            f.reach(LastJudgment.DURATION-KnightRite.COLLAPSE);
            for(int t=0;t<KnightRite.COLLAPSE;t++) {
                f.k.tickCount++;
                f.k.tick();
                h.assertTrue(f.k.ritual()==6 && f.k.ritualAge(f.k.tickCount)==t,
                        "Missing armour fracture pose "+t);
                for(var p:new Pilot[]{f.a,f.b}) {
                    var buf=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
                    try {
                        Fx.take(p).write(buf);
                        var frame=Fx.Frame.read(buf);
                        var rays=frame.shapes().stream().filter(x->x.kind()==Fx.Kind.NOVA).toList();
                        if(t<KnightRite.COLLAPSE-1) {
                            h.assertTrue(rays.isEmpty() && f.k.inFinale(),"Early detonation");
                            continue;
                        }
                        h.assertTrue(!f.k.isAlive() && frame.scene()!=null && frame.scene().radius()==0
                                && rays.size()==DyingStar.LEADING,"Missing or repeated terminal volley");
                        for(int i=0;i<rays.size();i++) {
                            var ray=rays.get(i);
                            h.assertTrue((ray.color()>>3)==2 && (ray.color()&7)==i
                                    && ray.a().distanceToSqr(f.roof)<1.e-7
                                    && ray.b().subtract(ray.a()).distanceTo(DyingStar.velocity(i))<.001,
                                    "Wrong origin, survivor count or velocity");
                        }
                    } finally { buf.release(); }
                }
            }
            var chest=LootChecks.chest(h,f.k.arena,2);
            chest.clearContent();
            f.k.die(f.k.damageSources().generic());
            h.assertTrue(chest==LootChecks.chest(h,f.k.arena,0),"Death replay replaced the empty chest");
            for(var p:new Pilot[]{f.a,f.b})
                h.assertTrue(Fx.take(p).shapes().stream().noneMatch(s->s.kind()==Fx.Kind.NOVA)
                        && Victory.claim(p,1)==0,"Replayed death or duplicate credit");
            for(int i=0;i<DyingStar.LANCES;i++) {
                Vec3 start=DyingStar.point(f.roof,i,DyingStar.BURST);
                h.assertTrue(start.distanceToSqr(f.roof.add(0,2.1,0))<1.e-7 &&
                        DyingStar.point(f.roof,i,DyingStar.END).distanceTo(start)>200,"Detached or short lance");
            }
            f.checkCleanup();
            System.out.println("Knight requiem 24 collapse ticks, 2 survivors, 1 release, 4 lead vectors, 32 lances");
        }
        h.succeed();
    }

    private static Vec3 lastImpact(Vec3 crown) {
        // Use an actual last-tick aurora beyond the central cloud and the old pursuit locks.
        for(int x=48;x<=96;x++) for(int z=-48;z<=48;z++) {
            Vec3 p=crown.add(x,9,z);
            if(!LastSky.hit(p,p,crown,599)) continue;
            boolean clear=true;
            for(int t=585;t<599 && clear;t++) clear=!LastSky.hit(p,p,crown,t);
            if(clear) return p;
        }
        throw new AssertionError("Could not find a live projectile on the last tick");
    }

    @GameTest(template="arena",batch="castle_air")
    public static void finaleWipeOnLastTick(GameTestHelper h) {
        try(var f=new Trial(h,false)) {
            f.airborne();
            f.k.fixed(f.a,99999);
            f.a.setHealth(0);
            f.reach(585);
            Vec3 impact=lastImpact(f.roof.add(0,2,0));
            f.b.setPos(impact.add(0,-f.b.getBbHeight()*.5,0));
            f.b.lethal=true;
            f.reach(599);
            h.assertTrue(f.b.isAlive(),"Last pilot fell before the final bullet");
            f.tick();
            h.assertTrue(!f.b.isAlive() && f.k.isRemoved() && f.k.arena.lootChest==null,
                    "Wipe on the last tick paid out a victory");
            f.checkCleanup();
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_air")
    public static void finaleAdminAndLogoutCleanup(GameTestHelper h) {
        for(boolean logout:new boolean[]{true,false}) try(var f=new Trial(h,false)) {
            f.airborne();
            f.k.fixed(f.a,99999);
            f.reach(51);
            if(logout) {
                TowerEvents.logout(new PlayerEvent.PlayerLoggedOutEvent(f.a));
                h.assertTrue(f.k.isAlive() && f.k.team().size()==1,"First logout ended a live team");
                TowerEvents.logout(new PlayerEvent.PlayerLoggedOutEvent(f.b));
            } else f.k.hurt(f.k.damageSources().genericKill(),99999);
            h.assertTrue(!f.k.isAlive() && f.k.arena.lootChest==null,
                    "Administrative cleanup or team logout granted a win");
            f.checkCleanup();
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_air")
    public static void finaleThreadSweepsAndSpendsOnce(GameTestHelper h) {
        var a=new Vec3(-4,0,0);
        var b=new Vec3(4,0,0);
        Vec3 up=new Vec3(0,3,0), down=up.reverse();
        h.assertTrue(LastThread.crosses(Vec3.ZERO,Vec3.ZERO,a.add(down),b.add(down),a.add(up),b.add(up),.1),
                "A fast sweeping cable skipped a motionless pilot");
        h.assertTrue(LastThread.crosses(up,down,a,b,a,b,.1),"A crossing through the middle escaped");
        h.assertTrue(!LastThread.crosses(up,up,a,b,a,b,1.1),"Open space above the line was filled in");
        try(var f=new Trial(h,false)) {
            Vec3 lock=f.roof.add(0,2,0), goal=lock.add(0,7,0);
            for(int kind:new int[]{LastThread.SCISSORS,LastThread.BRANCH,LastThread.NOOSE,LastThread.CLOCK}) {
                var lash=new LastThread(kind,0,true,lock,goal);
                int hits=0;
                for(int t=0;t<=LastThread.end(lash.key);t++) {
                    if(lash.step(f.k.personalFx(f.a),t,lock,lock)) {
                        h.assertTrue(t>=10,"A warming strand hit a pilot");
                        hits++;
                    }
                    Fx.take(f.a);
                }
                h.assertTrue(hits==1,"Expected a single contact from motif "+kind+", got "+hits);
            }
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_air")
    public static void creativeCannotCarryWipe(GameTestHelper h) {
        try(var f=new Trial(h,false)) {
            f.airborne();
            f.k.fixed(f.a,99999);
            f.reach(599);
            f.a.setHealth(0);
            f.b.creative=true;
            f.tick();
            h.assertTrue(f.k.isRemoved() && f.k.arena.lootChest==null,
                    "An invulnerable observer carried a team wipe");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_air")
    public static void creativeOnlyFinaleIsPractice(GameTestHelper h) {
        try(var f=new Trial(h,false)) {
            f.a.creative=f.b.creative=true;
            f.k.countdown=1;
            f.tick();
            f.k.rotation.enter(5);
            f.k.setHealth(20);
            f.k.fixed(f.a,99999);
            f.reach(599);
            f.tick();
            h.assertTrue(!f.k.isAlive() && f.k.arena.lootChest==null,
                    "Creative practice ended early or created a victory chest");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_air")
    public static void finaleTrainingCannotGrantRewards(GameTestHelper h) {
        try(var f=new Trial(h,true)) {
            f.airborne();
            f.k.fixed(f.a,99999);
            f.reach(599);
            f.tick();
            h.assertTrue(!f.k.isAlive() && f.k.arena.lootChest==null,
                    "Training should finish without a victory chest");
            f.checkCleanup();
        }
        h.succeed();
    }
}
