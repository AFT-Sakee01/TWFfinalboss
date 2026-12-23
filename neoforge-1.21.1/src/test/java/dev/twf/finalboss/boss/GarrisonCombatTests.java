package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import dev.twf.finalboss.TwfFinalBoss;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.twf.finalboss.boss.GarrisonKind.*;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class GarrisonCombatTests {
    /** Record incoming damage before armor and vanilla invulnerability frames.
     * Let the vanilla shield cone and the actual damage type decide blocking. */
    static final class Visitor extends FakePlayer {
        float total;
        Visitor(ServerLevel level) {
            super(level,new GameProfile(UUID.randomUUID(),"GarrisonGuest"));
        }
        void block() {
            setYRot(90);
            setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.SHIELD));
            startUsingItem(InteractionHand.MAIN_HAND);
            useItemRemaining-=6;
        }
        @Override public boolean hurt(DamageSource source,float amount) {
            if(isDamageSourceBlocked(source))return false;
            var hit=new net.neoforged.neoforge.common.damagesource.DamageContainer(source,amount);
            if(net.neoforged.neoforge.common.CommonHooks.onEntityIncomingDamage(this,hit))return false;
            total+=hit.getNewDamage();
            return true;
        }
    }

    static final class Room implements AutoCloseable {
        final GameTestHelper h;
        final ServerLevel level;
        final Vec3 origin;
        final Visitor p;
        final List<GarrisonMob> mobs=new ArrayList<>();
        final Map<BlockPos,BlockState> original=new HashMap<>();
        Room(GameTestHelper h) {
            this.h=h;
            level=h.getLevel();
            origin=h.absoluteVec(new Vec3(12.5,80,12.5));
            p=new Visitor(level);
            stand(2,0,0);
            level.addNewPlayer(p);
        }
        void floor() {
            BlockPos center=BlockPos.containing(origin).below();
            for(int x=-6;x<=6;x++)for(int z=-6;z<=6;z++)stone(center.offset(x,0,z));
        }
        void stone(BlockPos pos) {
            original.putIfAbsent(pos,level.getBlockState(pos));
            level.setBlock(pos,Blocks.STONE.defaultBlockState(),2);
        }
        void stand(double x,double y,double z) {
            p.setPos(origin.add(x,y,z));
            p.setOnGround(y==0);
            p.xo=p.getX();p.yo=p.getY();p.zo=p.getZ();
        }
        GarrisonMob add(GarrisonKind kind,double x) {
            var m=kind.type().create(level);
            m.setPos(origin.add(x,0,0));
            m.setNoAi(true);
            mobs.add(m);
            h.assertTrue(level.addFreshEntity(m),"Could not add "+kind);
            return m;
        }
        void cast(GarrisonMob m,int state) {
            p.total=0;
            m.setTarget(p);
            m.combat.start(p,state);
            h.assertTrue(m.action()==state,"Did not start "+m.kind()+" move "+state);
        }
        void beat(GarrisonMob m,int elapsed) {
            h.assertTrue(m.action()==1||m.action()==2,"Unexpected recovery before "+elapsed);
            m.phase(m.action(),m.duration(),elapsed);
            m.combat.step(p);
        }
        void damage(float expected) {
            h.assertTrue(p.total==expected,"Expected "+expected+" damage, got "+p.total);
        }
        void recovery(GarrisonMob m,boolean open,int duration) {
            h.assertTrue(m.action()==(open?3:4)&&m.duration()==duration,
                    "Bad recovery on "+m.kind()+": "+m.action()+" / "+m.duration());
        }
        @Override public void close() {
            for(var m:mobs) {m.combat.cleanup();m.discard();}
            level.removePlayerImmediately(p,Entity.RemovalReason.DISCARDED);
            original.forEach((pos,state)->level.setBlock(pos,state,2));
        }
    }

    @GameTest(template="arena",batch="garrison")
    public static void guardAndHoundLocks(GameTestHelper h) {
        try(var r=new Room(h)) {
            r.floor();
            var guard=r.add(GUARD,0);
            r.cast(guard,1);r.beat(guard,8);r.beat(guard,21);r.damage(0);
            r.beat(guard,22);r.damage(12);r.recovery(guard,false,24);
            r.cast(guard,1);r.beat(guard,8);r.stand(2,0,1);r.beat(guard,22);r.damage(0);
            r.stand(2,0,0);r.p.block();
            h.assertTrue(r.p.isBlocking(),"Shield not raised");
            r.cast(guard,1);r.beat(guard,22);r.damage(0);
            r.p.stopUsingItem();
            guard.discard();
            var dog=r.add(HOUND,0);
            r.stand(3,0,0);r.cast(dog,1);r.beat(dog,10);r.stand(3,0,2);
            for(int t=22;t<=30;t++)r.beat(dog,t);
            r.damage(0);r.recovery(dog,true,30);
            h.assertTrue(dog.position().distanceTo(r.origin.add(3,0,0))<.05,"Pounce followed a dodge");
            dog.setPos(r.origin);r.stand(3,0,0);r.cast(dog,1);
            for(int t=22;t<30;t++)r.beat(dog,t);
            r.damage(0);r.beat(dog,30);r.damage(10);r.recovery(dog,false,18);
            r.stand(4,0,0);r.cast(dog,2);r.beat(dog,16);r.damage(6);r.recovery(dog,false,24);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="garrison")
    public static void mothCutAndCoat(GameTestHelper h) {
        try(var r=new Room(h)) {
            var ally=r.add(GUARD,4);
            var moth=r.add(MOTH,0);
            r.stand(2,0,1);
            moth.setTarget(r.p);
            h.assertTrue(moth.combat.tryStart(r.p,0)&&moth.action()==1,"No silk target");
            r.beat(moth,7);r.stand(2,0,0);r.beat(moth,8);
            r.recovery(moth,true,40);
            h.assertTrue(!ally.coated()&&ally.getAbsorptionAmount()==0,"Cut thread provided armor");
            moth.discard();
            var weaver=r.add(MOTH,0);
            r.stand(2,0,1);weaver.setTarget(r.p);
            h.assertTrue(weaver.combat.tryStart(r.p,0)&&weaver.action()==1,"No second weave");
            r.beat(weaver,39);
            h.assertTrue(!ally.coated(),"Coat applied early");
            r.beat(weaver,40);
            h.assertTrue(ally.coated()&&ally.getAbsorptionAmount()==8,"Missing eight-point coat");
            weaver.phase(0,0);
            h.assertTrue(weaver.combat.tryStart(r.p,0)&&weaver.action()==2,"Silk stacked or renewed");
            ally.suspend(true);
            h.assertTrue(!ally.coated()&&ally.getAbsorptionAmount()==0,"Coat leaked into tower fight");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="garrison")
    public static void chimesAndCounterWindows(GameTestHelper h) {
        try(var r=new Room(h)) {
            var bug=r.add(BEETLE,0);
            r.cast(bug,1);r.beat(bug,25);r.damage(0);r.beat(bug,26);r.damage(12);
            r.recovery(bug,true,32);
            h.assertTrue(bug.getArmorValue()==0,"Inverted shell kept armor");
            r.cast(bug,1);r.stand(2,.7,0);r.beat(bug,26);r.damage(0);
            bug.discard();
            var bell=r.add(BELL,0);
            r.stand(2,0,0);r.cast(bell,1);
            r.beat(bell,26);r.damage(12);r.beat(bell,56);r.damage(24);r.recovery(bell,false,24);
            r.cast(bell,1);r.p.setShiftKeyDown(true);r.beat(bell,26);r.p.setShiftKeyDown(false);
            r.stand(2,.8,0);r.beat(bell,56);r.damage(0);r.recovery(bell,true,50);
            r.stand(2,0,0);r.p.block();r.cast(bell,1);
            r.beat(bell,26);r.damage(0);r.beat(bell,56);r.damage(12);
            r.p.stopUsingItem();
            r.cast(bell,2);r.stand(3,0,0);r.beat(bell,30);
            r.stand(2,0,0);r.beat(bell,56);r.damage(0);r.recovery(bell,false,32);
            r.cast(bell,2);r.beat(bell,30);r.damage(10);
            r.stand(3,0,0);r.beat(bell,56);r.damage(20);
            r.stone(BlockPos.containing(r.origin.add(1,0,0)));
            r.cast(bell,1);r.beat(bell,26);r.beat(bell,56);r.damage(0);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="garrison")
    public static void hammerStartsCountingAfterImpact(GameTestHelper h) {
        try(var r=new Room(h)) {
            r.floor();
            var forge=r.add(FORGE,0);
            r.cast(forge,1);r.beat(forge,14);r.beat(forge,38);r.damage(20);
            r.beat(forge,42);r.beat(forge,70);r.damage(30);r.recovery(forge,false,24);
            r.cast(forge,1);r.beat(forge,14);r.stand(2,0,3);
            r.beat(forge,38);r.damage(0);r.beat(forge,42);r.beat(forge,70);r.damage(10);
            r.stand(2,0,0);r.cast(forge,1);r.beat(forge,14);
            r.stand(2,0,3);r.beat(forge,38);r.beat(forge,42);
            for(int t=43;t<=46;t++){r.stand(2+(t%2)*.5,0,3);r.beat(forge,t);}
            h.assertTrue(forge.progress()==2,"Backtracking did not light both teeth");
            r.beat(forge,70);r.damage(0);r.recovery(forge,true,60);
            r.stand(2,0,0);r.cast(forge,2);r.beat(forge,12);r.beat(forge,32);
            r.damage(14);r.recovery(forge,false,30);
            r.cast(forge,2);r.beat(forge,12);r.stand(-2,0,0);r.beat(forge,32);r.damage(0);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="garrison")
    public static void spiderPinsAndOneHitPerWeb(GameTestHelper h) {
        try(var r=new Room(h)) {
            r.floor();
            var mother=r.add(SPIDER,0);
            var room=mother.getBoundingBox().inflate(10);
            r.cast(mother,1);r.beat(mother,16);
            var pins=r.level.getEntitiesOfClass(GarrisonPin.class,room);
            h.assertTrue(pins.size()==3,"Not all shuttles landed");
            var near=pins.stream().min(Comparator.comparingDouble(r.p::distanceToSqr)).orElseThrow();
            r.beat(mother,55);
            h.assertTrue(near.hurt(r.p.damageSources().playerAttack(r.p),1)&&mother.brokenMask()==1,
                    "Last legal melee strike failed to break the near pin");
            r.p.setPos(mother.anchor(0));
            for(int t=56;t<=72;t++)r.beat(mother,t);
            r.damage(0);r.recovery(mother,true,48);
            h.assertTrue(r.level.getEntitiesOfClass(GarrisonPin.class,room).isEmpty(),"Pin survived closure");
            r.stand(2,0,0);r.cast(mother,1);r.beat(mother,16);
            h.assertTrue(mother.brokenMask()==0,"Broken pin leaked into new cast");
            r.p.setPos(mother.anchor(0));r.beat(mother,55);r.damage(0);
            for(int t=56;t<=72;t++) {
                r.p.setPos(mother.anchor(0).lerp(r.origin,(t-56)/16.));
                r.beat(mother,t);
            }
            r.damage(16);r.recovery(mother,false,24);
            r.stand(2,0,0);r.cast(mother,1);r.beat(mother,16);
            mother.suspend(true);
            h.assertTrue(mother.action()==0&&!mother.isPickable()&&!mother.isPushable()
                    &&r.level.getEntitiesOfClass(GarrisonPin.class,room).isEmpty(),"Web survived tower suspension");
        }
        h.succeed();
    }

    private static GarrisonBolt launch(Room r,GarrisonMob source,boolean dodge) {
        var kind=source.kind();
        int lock=kind==RAVEN?14:kind==MOTH?10:12;
        r.stand(5,0,0);
        r.cast(source,kind==RAVEN?1:2);r.beat(source,lock);
        if(dodge)r.stand(5,0,2);
        r.beat(source,source.duration());r.damage(0);
        var bolts=r.level.getEntitiesOfClass(GarrisonBolt.class,source.getBoundingBox().inflate(2));
        r.h.assertTrue(bolts.size()==1,"Expected one projectile for "+kind);
        return bolts.get(0);
    }

    @GameTest(template="arena",batch="garrison")
    public static void aimedBoltsAndCover(GameTestHelper h) {
        try(var r=new Room(h)) {
            for(var kind:List.of(RAVEN,MOTH,SPIDER)) {
                var shooter=r.add(kind,0);
                for(boolean dodge:new boolean[]{true,false}) {
                    var bolt=launch(r,shooter,dodge);
                    for(int i=0;i<24&&!bolt.isRemoved();i++)bolt.tick();
                    r.damage(dodge?0:kind==MOTH?8:10);
                    h.assertTrue(bolt.isRemoved(),"Unbounded shot for "+kind);
                }
                var bolt=launch(r,shooter,false);
                shooter.suspend(true);
                h.assertTrue(bolt.isRemoved(),"Live bolt survived suspension");
                shooter.discard();
            }
            var raven=r.add(RAVEN,0);
            var shot=launch(r,raven,false);
            r.stone(BlockPos.containing(r.origin.add(2,0,0)));
            r.stone(BlockPos.containing(r.origin.add(2,1,0)));
            for(int t=0;t<4&&!shot.isRemoved();t++)shot.tick();
            r.damage(0);
            h.assertTrue(shot.isRemoved(),"Shot crossed masonry");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="garrison")
    public static void upgradeWoundedGuardsOnlyOnce(GameTestHelper h) {
        int[] old={32,22,18,16,28,76,84,96,132,108,120};
        for(var kind:values())for(int players=1;players<=4;players++){
            int previous=old[kind.ordinal()];
            if(kind.elite())previous=(int)Math.round(previous*(1+.3*(players-1)));
            var m=kind.type().create(h.getLevel());
            var loaded=kind.type().create(h.getLevel());
            var again=kind.type().create(h.getLevel());
            try {
                m.engage(players);
                h.assertTrue(m.getMaxHealth()==2*previous,"Party rounding changed: "+kind+" / "+players);
                m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(previous);
                m.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(5);
                m.setHealth(previous*.375f);
                var tag=m.saveWithoutId(new CompoundTag());
                tag.remove("GarrisonStatsVersion");
                if(players==1)tag.remove("Attributes");
                loaded.load(tag);
                h.assertTrue(loaded.getMaxHealth()==previous*2&&loaded.getHealth()==previous*.75f
                        &&loaded.getAttributeBaseValue(Attributes.ATTACK_DAMAGE)==10,"Legacy upgrade failed: "+kind+" / "+players);
                again.load(loaded.saveWithoutId(new CompoundTag()));
                h.assertTrue(again.getHealth()==loaded.getHealth()&&again.getMaxHealth()==loaded.getMaxHealth(),
                        "Repeated stat migration for "+kind);
            }finally{m.discard();loaded.discard();again.discard();}
        }
        com.mojang.logging.LogUtils.getLogger().info("Garrison stats passed: 11 guards x 4 party sizes, legacy health fractions and second reload");
        h.succeed();
    }

    @GameTest(template="arena",batch="garrison")
    public static void guardRosterAndReload(GameTestHelper h) {
        try(var r=new Room(h)) {
            int[] health={64,44,36,32,56,152,168,192,264,216,240},armor={6,2,0,0,8,6,8,10,12,8,6};
            for(var kind:values()) {
                int i=kind.ordinal();
                var m=r.add(kind,0);
                h.assertTrue(m.getMaxHealth()==health[i]&&m.getHealth()==health[i]&&m.getArmorValue()==armor[i]
                        &&m.getAttributeBaseValue(Attributes.ATTACK_DAMAGE)==10,"Bad attributes for "+kind);
                m.engage(5);
                int expected=kind.elite()?2*(int)Math.round((health[i]/2)*1.9):health[i];
                h.assertTrue(m.getMaxHealth()==expected,"Incorrect party cap on "+kind);
                m.engage(1);
                h.assertTrue(m.getMaxHealth()==expected,"HP rescaled during fight");
                m.bind(BlockPos.containing(r.origin).below(4),BlockPos.containing(r.origin),314159+i);
                m.phase(1,kind.main);m.suspend(true);
                h.assertTrue(m.isInvisible()&&m.isInvulnerable()&&m.action()==0&&m.getTarget()==null,"Did not suspend "+kind);
                CompoundTag tag=m.saveWithoutId(new CompoundTag());
                var copy=kind.type().create(r.level);
                try {
                    copy.load(tag);
                    h.assertTrue(copy.suspended()&&copy.home().equals(m.home())&&copy.castle().equals(m.castle())
                            &&copy.site()==m.site()&&copy.action()==0,"Lost castle binding or resumed a strike "+kind);
                    copy.suspend(false);
                    h.assertTrue(!copy.isInvulnerable()&&!copy.isInvisible()&&copy.isPickable(),"Could not resume "+kind);
                } finally {copy.discard();}
                m.discard();
            }
        }
        h.succeed();
    }
}
