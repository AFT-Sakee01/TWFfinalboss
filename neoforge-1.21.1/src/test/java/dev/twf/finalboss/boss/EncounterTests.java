package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.combat.WeaponCombat;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class EncounterTests {
    static float armoured(ApocalypseKnight target,float damage) {
        return CombatRules.getDamageAfterMagicAbsorb(CombatRules.getDamageAfterAbsorb(target,damage,
                target.damageSources().generic(),20,12),12);
    }

    static float expectedDamage(float base) {
        return base*KnightConfig.DAMAGE.get().floatValue();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void knightAttackScale(GameTestHelper h) {
        h.assertTrue(KnightConfig.DAMAGE.getDefault()==1.0,"Default configuration must use skill damage as written");
        var p=new Pilot(h);
        var boss=battle(h,p,1);
        try {
            boss.hurtPlayer(p,1);
            h.assertTrue(p.total==expectedDamage(1),"Base hit did not use the configured multiplier");
        } finally { boss.discard(); Fx.take(p); }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void relicReprisal(GameTestHelper h) {
        var p=new Pilot(h);
        var boss=battle(h,p,1);
        try {
            var melee=p.damageSources().playerAttack(p);
            h.assertTrue(boss.hurt(melee,12),"Normal attack rejected");
            for(int i=0;i<20;i++) boss.reprisal.tick(boss);
            h.assertTrue(p.total==0,"Empty hand reflected");
            for(var relic:TwfFinalBoss.RELICS) {
                boss.tickCount+=20;
                boss.invulnerableTime=0;
                p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.item.ItemStack(relic.get()));
                float old=p.total;
                Fx.take(p);
                h.assertTrue(boss.hurt(melee,12),"Melee hit lost");
                h.assertTrue(WeaponCombat.hurt(p,boss,9),"Companion skill hit lost");
                for(int i=0;i<6;i++) boss.reprisal.tick(boss);
                var paths=Fx.take(p).paths();
                h.assertTrue(p.total==old && paths.stream().filter(path->path.kind()==Fx.Cue.DART
                        || path.kind()==Fx.Cue.HEAVY_DART).count()==5,"Expected one delayed fan");
                for(int i=0;i<20;i++) boss.reprisal.tick(boss);
                h.assertTrue(Math.abs(p.total-old-expectedDamage(8))<.001,"Fan did not hit once");
            }
            boss.tickCount+=20;
            float before=p.total;
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,net.minecraft.world.item.ItemStack.EMPTY);
            h.assertTrue(WeaponCombat.hurt(p,boss,9),"Delayed skill rejected");
            for(int i=0;i<20;i++) boss.reprisal.tick(boss);
            h.assertTrue(Math.abs(p.total-before-expectedDamage(8))<.001,"Swapping weapons bypassed reflection");
            boss.tickCount+=20;
            before=p.total;
            WeaponCombat.hurt(p,boss,9);
            p.setPos(p.position().add(6,0,0));
            for(int i=0;i<30;i++) boss.reprisal.tick(boss);
            h.assertTrue(p.total==before,"Fan followed a dodging player");
        } finally { boss.discard(); Fx.take(p); }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void sharedTrophyChest(GameTestHelper h) {
        var players=new ArrayList<net.minecraft.server.level.ServerPlayer>();
        for(int i=0;i<8;i++) players.add(new Pilot(h));
        var arena=new TowerArena(h.getLevel(),players.get(0).position(),10,false);
        try {
            KnightLoot.place(arena,players);
            var chest=(net.minecraft.world.level.block.entity.ChestBlockEntity)h.getLevel().getBlockEntity(arena.lootChest);
            h.assertTrue(chest.getLootTable()!=null,"Personal loot mod cannot see the table");
            LootChecks.chest(h,arena);
            h.assertTrue(chest.getLootTable()==null,"Loot table not consumed");
            int[] rolls=new int[4];
            var singles=new HashSet<ResourceLocation>();
            var multiples=new HashSet<ResourceLocation>();
            for(int seed=1;seed<=1024;seed++) {
                chest.clearContent();
                chest.setLootTable(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE,ResourceLocation.fromNamespaceAndPath(TwfFinalBoss.ID,"chests/apocalypse_knight")),seed);
                LootChecks.chest(h,arena);
                var equipment=new ArrayList<ResourceLocation>();
                for(int i=0;i<chest.getContainerSize();i++) {
                    var stack=chest.getItem(i);
                    if(TwfFinalBoss.equipment().stream().anyMatch(item->stack.is(item.get())))
                        equipment.add(BuiltInRegistries.ITEM.getKey(stack.getItem()));
                }
                rolls[equipment.size()]++;
                (equipment.size()==1 ? singles : multiples).addAll(equipment);
            }
            h.assertTrue(singles.size()==10 && singles.equals(multiples),
                    "Incomplete chest pools: singles="+singles+", multiples="+multiples);
            h.assertTrue(rolls[1]>rolls[2] && rolls[2]>rolls[3] && rolls[3]>0,
                    "Missing or misweighted bonus rolls "+Arrays.toString(rolls));
            var trophy=KnightRegistry.TROPHY_BLOCK.get().defaultBlockState();
            var drops=net.minecraft.world.level.block.Block.getDrops(trophy,h.getLevel(),arena.lootChest.above(),null);
            h.assertTrue(drops.size()==1 && drops.get(0).is(KnightRegistry.TROPHY.get()),"Trophy not recoverable");
        } finally { LootChecks.clear(arena); }
        h.succeed();
    }

    static final class Pilot extends FakePlayer {
        float total;
        Pilot(GameTestHelper h) {
            super(h.getLevel(),new GameProfile(UUID.randomUUID(),"TowerPilot"));
            setPos(h.absoluteVec(new Vec3(10.5,1,10.5)));
            setOnGround(true);
        }
        @Override public boolean hurt(DamageSource src,float amount) { total+=amount; return true; }
    }
    private static ApocalypseKnight battle(GameTestHelper h,Pilot p,int id) {
        var boss=KnightRegistry.KNIGHT.get().create(h.getLevel());
        boss.prepare(new TowerArena(h.getLevel(),p.position(),10,false),id);
        h.assertTrue(boss.join(p),"admission");
        boss.countdown=0;
        return boss;
    }
    private static void steps(ApocalypseKnight boss,int n) {
        for (int i=0;i<n;i++) { boss.tickCount++; boss.tick(); }
    }
    @GameTest(template="arena",batch="knight_casts")
    public static void groundedCounterWindows(GameTestHelper h) {
        for(int[] row:new int[][]{{5,24},{6,30},{12,40},{17,32},{14,100},{304,100},{305,100}}) {
            var p=new Pilot(h);
            var boss=battle(h,p,row[0]);
            try {
                steps(boss,1);
                for(int i=0;i<240 && boss.cast!=null;i++) steps(boss,1);
                settle(h,boss,row[1]);
                h.assertTrue(boss.rest()==row[1] && !boss.broken(),"Missing rest pose "+row[0]);
                float health=boss.getHealth(), yaw=boss.getYRot();
                Vec3 feet=boss.position();
                p.setPos(feet.add(2,0,0));
                // Rest is safe for normal hits. A relic deliberately provokes its own counter.
                h.assertTrue(boss.hurt(p.damageSources().playerAttack(p),10) && Math.abs(boss.getHealth()-health+armoured(boss,10))<.01,
                        "Shield or flying mitigation during recovery "+row[0]);
                float before=p.total;
                Fx.take(p);
                for(int i=1;i<=row[1];i++) {
                    steps(boss,1);
                    h.assertTrue(!boss.flying() && boss.cast==null && boss.position().equals(feet)
                            && boss.getYRot()==yaw && p.total==before && boss.recovery==row[1]-i
                            && Fx.take(p).paths().isEmpty(),"Unsafe counter window "+row[0]+" tick "+i);
                }
                h.assertTrue(boss.rest()==0,"Rest pose carried into next attack");
            } finally { boss.discard(); Fx.take(p); }
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void impactWavesAndCleanup(GameTestHelper h) {
        for(int id:new int[]{104,18}) {
            var p=new Pilot(h);
            var k=battle(h,p,id);
            try {
                var side=new Pilot(h);
                k.countdown=1;
                h.assertTrue(k.join(side),"Join for wave");
                k.countdown=0;
                int arms=id==104?4:6, impact=id==104?20:109;
                for(int i=0;i<impact;i++) {
                    steps(k,1);
                    Fx.take(side);
                    Fx.take(p);
                    h.assertTrue(!k.aftershock.active(),"Wave before impact");
                }
                float direct=p.total, flank=side.total;
                Vec3 hub=k.center();
                side.setPos(hub.add(Aftershock.offset(arms,0,8)));
                steps(k,1);
                h.assertTrue(p.total==direct+expectedDamage(id==104?32:36) && side.total==flank,"Incorrect crater hit "+id);
                int window=id==104?80:140;
                float max=p.total;
                for(int age=0;k.aftershock.active() && age<40;age++) {
                    if(age!=0) steps(k,1);
                    var frame=Fx.take(p);
                    Fx.take(side);
                    var wave=frame.shapes().stream().filter(v->v.kind()==Fx.Kind.AFTERSHOCK).findFirst().orElseThrow();
                    h.assertTrue(wave.a().equals(hub) && (wave.color()>>>8)==arms && wave.width()==age
                            && k.recovery==window && p.total==max,"Detached wave, stacked hit or shortened rest at "+age);
                    if(age==4) h.assertTrue(side.total==flank,"Wave instantly filled its full length");
                    if(age>=8) h.assertTrue(side.total==flank+expectedDamage(id==104?20:24),"Side lane mismatch "+age);
                    p.setPos(hub.add(Aftershock.offset(arms,1,age+1)));
                }
                h.assertTrue(!k.aftershock.active() && k.recovery==window,"Unfinished wave or stale clock");
                steps(k,1);
                h.assertTrue(k.recovery==window-1 && k.allowsDamage(side),"Punish window unavailable");
                k.aftershock.star(hub);
                k.resetTarget();
                h.assertTrue(!k.aftershock.active(),"Wave leaked through reset");
            } finally { k.discard(); Fx.take(p); }
        }
        h.succeed();
    }
    private static void settle(GameTestHelper h,ApocalypseKnight k,int window) {
        h.assertTrue(k.cast==null && k.recovery==window && k.movingBetweenCasts(),"missing physical return");
        int duration=KnightTransit.duration(k.motion());
        h.assertTrue(duration>=8 && duration<=37,"invalid landing duration");
        for(int i=0;i<duration;i++) {
            Vec3 prev=k.position();
            steps(k,1);
            h.assertTrue(k.position().distanceTo(prev)<4 && k.recovery==window && k.cast==null,"landing jump or lost recovery");
        }
        h.assertTrue(!k.flying() && k.motion()==0 && !k.movingBetweenCasts(),"did not reach roof");
        for(int i=0;i<64 && k.aftershock.active();i++) {
            steps(k,1);
            h.assertTrue(k.recovery==window && k.cast==null,"Wave consumed the counterattack window");
        }
        h.assertTrue(!k.aftershock.active(),"Late aftershock");
    }
    private static void next(GameTestHelper h,ApocalypseKnight k,int window) {
        boolean echo=k.rotation.phase<=2 && k.rotation.pending(k.getHealth()/k.getMaxHealth());
        if(window>0) {
            settle(h,k,window);
            steps(k,window);
            h.assertTrue(k.cast==null && k.recovery==0,"recovery window changed");
        } else if(!echo) h.assertTrue(k.movingBetweenCasts() && KnightTransit.kind(k.motion())==KnightTransit.LINK,"no air link");
        int budget=echo?KnightRite.CHANGE+1+(k.movingBetweenCasts()?KnightTransit.duration(k.motion()):0):48;
        int frames=0;
        for(int i=0;i<budget && k.cast==null;i++) {
            Vec3 prev=k.position();
            steps(k,1);
            if(k.ritual()==2 || k.ritual()==3) frames++;
            h.assertTrue(k.position().distanceTo(prev)<4 && (window>0 || k.flying()),"jump on approach or grounded chain");
        }
        h.assertTrue(frames==(echo?KnightRite.CHANGE:0),"Missing or duplicated echo salute");
        h.assertTrue(k.cast!=null && k.cast.t==1,"did not reach next opener");
    }
    @GameTest(template="arena",batch="knight_casts")
    public static void phaseSlots(GameTestHelper h) {
        int[][] order={{1,4,5,2,6,3},{101,104,7,11,8,9,12,10},{18,107,108,13,17,14,16,15}};
        int[][] alternates={{1,4,5,302,6,301},{101,104,7,11,8,9,304,303},{18,107,108,13,17,305,16,306}};
        for (int seed=0;seed<128;seed++) {
            var r=new Rotation();
            var rng=RandomSource.create(seed);
            int previous=-1;
            for (int i=0;i<3;i++) {
                if (i!=0) {
                    int draw=r.advance(rng);
                    h.assertTrue(draw>=0 && draw<8 && draw!=previous,"repeated echo");
                    previous=draw;
                }
                for (int id:order[i]) {
                    h.assertTrue(r.next(-1)==id,"invalid standard rotation");
                    if(id==1 || id==101) h.assertTrue(r.peek()==(id==1?4:104)
                            && KnightTransit.airEntry(r.peek()),"Missing airborne plunge "+id);
                }
                for (int id:alternates[i]) h.assertTrue(r.next(-1)==id,"invalid ranged rotation");
            }
        }
        h.succeed();
    }
    @GameTest(template="arena",batch="castle_range")
    public static void phaseTransition(GameTestHelper h) {
        Pilot p=new Pilot(h);
        p.setPos(p.position().add(0,24,0)); // above the test template's barrier roof
        ApocalypseKnight boss=battle(h,p,0);
        try {
            steps(boss,1);
            h.assertTrue(boss.cast.id==1 && boss.flying(),"wrong opener");
            float hp=boss.getHealth();
            h.assertTrue(WeaponCombat.hurt(p,boss,10) && Math.abs(boss.getHealth()-hp+armoured(boss,6))<.01,"flight resistance");
            boss.setHealth(boss.getMaxHealth()*Rotation.threshold(1));
            steps(boss,69);
            h.assertTrue(boss.recovery==0 && boss.cast==null && boss.flying(),"Invulnerable idle before transition");
            next(h,boss,0);
            h.assertTrue(boss.cast instanceof EchoCast && boss.rotation.phase==2,"no first echo");
            int first=boss.cast.id;
            steps(boss,122);
            h.assertTrue(boss.recovery==0 && boss.flying(),"Echo forced a return before the aerial opener");
            next(h,boss,0);
            h.assertTrue(boss.cast.id==101,"wrong phase two opener");
            steps(boss,97);
            next(h,boss,0);
            h.assertTrue(boss.cast.id==104,"missing second bell");
            steps(boss,4);
            for(int i=1;i<=16;i++) {
                p.setPos(boss.center().add(.15*i,0,.15*i));
                steps(boss,1);
            }
            h.assertTrue(boss.broken() && boss.recovery==120,"Dodging the plunge did not break armour");
            hp=boss.getHealth();
            h.assertTrue(WeaponCombat.hurt(p,boss,10) && Math.abs(boss.getHealth()-hp+armoured(boss,15))<.01,"broken multiplier");
            boss.setHealth(boss.getMaxHealth()*Rotation.threshold(2));
            next(h,boss,120);
            h.assertTrue(boss.cast instanceof EchoCast && boss.cast.id!=first && boss.rotation.phase==3,"wrong second echo");
            steps(boss,112);
            next(h,boss,0);
            h.assertTrue(boss.cast.id==18,"wrong finale");
        } finally { boss.discard(); }
        h.assertTrue(!EchoCast.busy(h.getLevel()),"echo reservation leaked");
        h.succeed();
    }
    @GameTest(template="arena",batch="knight_casts")
    public static void celestialTransitions(GameTestHelper h) {
        CoopRulesTest.main(new String[0]);
        for (int id:new int[]{8,108,301,305}) {
            Pilot p=new Pilot(h);
            var boss=battle(h,p,id);
            try {
                steps(boss,1);
                int expected=id==301?Celestial.MOON:id==305?Celestial.STARS:Celestial.SUN;
                h.assertTrue(boss.aspect()==expected && boss.flying(),"Unexpected initial power "+id);
                if (id==108) {
                    steps(boss,39);
                    h.assertTrue(boss.aspect()==Celestial.SUN,"Premature lunar tell");
                    steps(boss,1);
                    h.assertTrue(boss.aspect()==Celestial.MOON,"No lunar tell during overlap");
                }
                for (int t=0;t<220 && boss.cast!=null;t++) steps(boss,1);
                settle(h,boss,id==305?100:80);
                h.assertTrue(boss.aspect()==0 && !boss.flying(),"Power remained active on landing "+id);
            } finally { boss.discard(); }
        }
        h.succeed();
    }
    @GameTest(template="arena",batch="knight_casts")
    public static void phaseHealthBudgets(GameTestHelper h) {
        var p=new Pilot(h);
        var k=battle(h,p,0);
        try {
            int[] floors={850,650,500,200,0};
            h.assertTrue(k.getHealth()==1000 && k.getMaxHealth()==1000,"Initial pool");
            for(int i=0;i<floors.length;i++) {
                k.rotation.enter(i+1);
                h.assertTrue(k.getMaxHealth()*Rotation.threshold(i+1)==floors[i],"Wrong phase threshold");
                float before=k.getHealth();
                h.assertTrue(WeaponCombat.hurt(p,k,10000) && k.getHealth()==before-20,"Uncapped relic hit");
                k.fixed(p,10000);
                h.assertTrue(k.getHealth()==before-40,"Uncapped reflected hit");
                for(float hp=before-40;hp>floors[i];hp-=20) k.fixed(p,20);
                if(i==4) h.assertTrue(k.inFinale(),"Lethal hit skipped the final trial");
                else {
                    h.assertTrue(k.getHealth()==floors[i],"Passed a phase boundary");
                    k.fixed(p,20);
                    h.assertTrue(!WeaponCombat.hurt(p,k,10000) && k.getHealth()==floors[i],"Damaged the next phase");
                }
            }
        } finally { k.discard(); Fx.take(p); }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void partyHealthScaling(GameTestHelper h) {
        Pilot p=new Pilot(h);
        var boss=battle(h,p,8);
        try {
            boss.countdown=30;
            h.assertTrue(boss.join(new Pilot(h)) && boss.join(new Pilot(h)),"Three-player admission");
            h.assertTrue(boss.getHealth()==1000 && boss.getMaxHealth()==1000,"Three-player health pool");
            boss.countdown=0;
            steps(boss,1);
            h.assertTrue(WeaponCombat.hurt(p,boss,1000),"Rejected aerial attack");
            h.assertTrue(boss.getHealth()==980,"Aerial damage exceeded the 20 HP cap");
            boss.heal(10);
            h.assertTrue(boss.getHealth()==990,"Incorrect recovery after capped hit");
        } finally { boss.discard(); }
        h.succeed();
    }
    @GameTest(template="arena",batch="knight_casts")
    public static void rangedTimings(GameTestHelper h) {
        for (int id=301;id<=306;id++) {
            Pilot p=new Pilot(h);
            var boss=battle(h,p,id);
            try {
                steps(boss,1);
                h.assertTrue(boss.cast.id==id && boss.flying(),"wrong ranged opener");
                for (int i=0;i<220 && boss.cast!=null;i++) steps(boss,1);
                int rest=id==304 || id==305?100:80;
                settle(h,boss,rest);
                h.assertTrue(boss.recovery==rest && !boss.flying(),"no counterplay "+id);
                int expected=new int[]{16,12,40,40,42,120}[id-301];
                h.assertTrue(Math.abs(p.total-expected*KnightConfig.DAMAGE.get())<.01,"damage "+id+" = "+p.total);
            } finally { boss.discard(); }
        }
        h.succeed();
    }
    @GameTest(template="arena",batch="knight_casts")
    public static void arenaAndVictory(GameTestHelper h) {
        var level=h.getLevel();
        if (ModList.get().isLoaded("twilightforest")) {
            h.assertTrue(BuiltInRegistries.STRUCTURE_PIECE.containsKey(
                    ResourceLocation.fromNamespaceAndPath("twilightforest","tffcbogaz")),"gazebo id");
        }
        // A Forge test template can be cut out of bedrock. Place the open-air arena above terrain.
        var origin=h.absolutePos(new BlockPos(10,0,10)).atY(level.getMaxBuildHeight()-84);
        var arena=TowerArena.build(level,origin,10);
        h.assertTrue(arena!=null,"failed arena placement at "+origin);
        h.assertTrue(arena.tiles.size()==1046,"incomplete platforms "+arena.tiles.size());
        var tiles=List.copyOf(arena.tiles);
        Pilot p=new Pilot(h);
        var boss=KnightRegistry.KNIGHT.get().create(level);
        try {
            boss.prepare(arena,0);
            h.assertTrue(boss.join(p),"join failed");
            boss.countdown=0;
            p.setPos(arena.sites[0]);
            h.assertTrue(level.addFreshEntity(boss),"not spawned");
            boss.rotation.enter(5);
            boss.setHealth(20);
            h.assertTrue(WeaponCombat.hurt(p,boss,99999),"attack rejected");
            h.assertTrue(boss.isAlive() && boss.inFinale() && arena.lootChest==null,
                    "Lethal weapon skill bypassed the survival trial");
            for(int i=0;i<640;i++) { steps(boss,1); Fx.take(p); }
            h.assertTrue(!boss.isAlive(),"not defeated after survival");
            LootChecks.chest(h,arena);
            h.assertTrue(!p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).contains("twffinalboss:victory")
                    && Victory.claim(p,1)==0,"Chest victory also credited the old reward account");
        } finally {
            boss.discard();
            LootChecks.clear(arena);
        }
        for (BlockPos pos:tiles) h.assertTrue(level.isEmptyBlock(pos),"tile leaked at "+pos);
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void unspentLegacyRewards(GameTestHelper h) {
        var p=new Pilot(h);
        var saved=new CompoundTag();
        var account=new CompoundTag();
        account.putBoolean("won",true);
        account.putBoolean("tongue",true);
        account.putInt("fragments",3);
        saved.put("twffinalboss:victory",account);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG,saved);
        h.assertTrue(Victory.claim(p,1)==1 && !account.getBoolean("tongue") && account.getInt("fragments")==3,
                "Legacy first victory consumed fragments");
        h.assertTrue(Victory.claim(p,2)==1 && account.getInt("fragments")==1 && Victory.claim(p,3)==0,
                "Legacy fragments were lost or spent twice");
        account.putInt("fragments",8);
        h.assertTrue(Victory.claim(p,11)==0 && account.getInt("fragments")==8,"Invalid choice charged fragments");
        var source=p.createCommandSourceStack().withSuppressedOutput();
        var armor=List.of("starbound_helmet","sundered_bell_chestplate","stormstride_leggings","thorncrown_boots");
        for(int i=0;i<armor.size();i++) {
            h.getLevel().getServer().getCommands().performPrefixedCommand(source,"twfboss reward "+(7+i));
            var item=BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(TwfFinalBoss.ID,armor.get(i)));
            h.assertTrue(p.getInventory().countItem(item)==1 && account.getInt("fragments")==6-2*i,
                    "Wrong legacy reward or cost for "+armor.get(i));
        }
        h.assertTrue(Victory.claim(p,10)==0,"Duplicate armor claim");
        h.succeed();
    }
}
