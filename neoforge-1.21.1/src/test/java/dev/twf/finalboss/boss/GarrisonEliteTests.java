package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.boss.GarrisonCombatTests.Room;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.twf.finalboss.boss.GarrisonKind.*;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class GarrisonEliteTests {
    @GameTest(template="arena",batch="garrison")
    public static void sealedCellsAndReload(GameTestHelper h) {
        try(var r=new Room(h)) {
            int seen=0;
            for(var kind:List.of(GOLEM,JAILER,BEAST)) {
                var m=r.add(kind,0);
                h.assertTrue(kind.elite()&&Integer.bitCount(kind.seal())==1,"Missing room bit for "+kind);
                seen|=kind.seal();
                m.setTarget(r.p);
                m.phase(1,kind.main);
                m.setDeltaMovement(.1,.2,.3);
                m.projected(true);
                m.sealed(true);
                h.assertTrue(m.action()==0&&m.getTarget()==null&&m.getDeltaMovement().lengthSqr()==0,
                        "Seal failed to cancel "+kind);
                h.assertTrue(!m.hurt(r.p.damageSources().playerAttack(r.p),12)&&m.getHealth()==m.getMaxHealth(),
                        "Weapon penetrated a sealed cell");
                m.suspend(true);m.suspend(false);
                h.assertTrue(m.isInvulnerable()&&!m.isInvisible()&&!m.isPushable(),"Tower cleanup unsealed "+kind);
                var copy=kind.type().create(r.level);
                try {
                    copy.load(m.saveWithoutId(new CompoundTag()));
                    h.assertTrue(copy.sealed()&&copy.projected()&&copy.isInvulnerable(),"Lost force field on reload");
                    copy.sealed(false);
                    h.assertTrue(!copy.sealed()&&!copy.isInvulnerable()&&copy.isPushable(),"Cell could not open");
                } finally {copy.discard();}
                m.discard();
            }
            h.assertTrue(seen==7,"Seals overlap");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="garrison")
    public static void gravityAndChainAnnulus(GameTestHelper h) {
        try(var r=new Room(h)) {
            var m=r.add(GOLEM,0);
            r.stand(4,0,0);r.cast(m,1);
            r.beat(m,7);r.damage(0);
            r.p.setDeltaMovement(Vec3.ZERO);r.beat(m,8);
            double pull=r.p.getDeltaMovement().x;
            r.p.setShiftKeyDown(true);r.p.setDeltaMovement(Vec3.ZERO);r.beat(m,22);
            h.assertTrue(pull<-.08&&r.p.getDeltaMovement().x>pull&&r.p.getDeltaMovement().x<0,
                    "Sneaking should resist gravity");
            r.p.setShiftKeyDown(false);r.p.setDeltaMovement(Vec3.ZERO);
            r.beat(m,24);r.beat(m,37);r.damage(0);
            r.beat(m,38);r.damage(20);r.beat(m,50);r.damage(32);r.recovery(m,false,28);
            r.cast(m,1);r.beat(m,24);r.stand(4,0,3);r.beat(m,38);
            r.stand(4,.6,3);r.beat(m,50);r.damage(0);r.recovery(m,true,52);
            r.stand(5,0,0);r.cast(m,1);r.beat(m,24);r.stand(2,0,0);
            r.beat(m,38);r.beat(m,50);r.damage(0);r.recovery(m,true,52);
            r.cast(m,2);r.beat(m,10);r.beat(m,28);r.damage(14);r.recovery(m,false,25);
            r.p.block();r.cast(m,2);r.beat(m,28);r.damage(0);
            r.p.stopUsingItem();
            r.cast(m,2);r.beat(m,10);r.stand(2,0,1);r.beat(m,28);r.damage(0);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="garrison")
    public static void blinkSlashAndObstruction(GameTestHelper h) {
        try(var r=new Room(h)) {
            r.floor();
            var m=r.add(JAILER,0);
            r.stand(3,0,0);r.cast(m,1);r.beat(m,14);
            Vec3 end=m.anchor(1);
            h.assertTrue(end.x>r.p.getX()&&m.anchor(0).distanceTo(r.origin)<.02,"Invalid blink path");
            r.beat(m,22);r.beat(m,29);r.damage(0);
            h.assertTrue(m.position().distanceTo(end)<.02,"Teleport missed the projected exit");
            r.beat(m,30);r.damage(16);r.beat(m,44);r.damage(26);r.recovery(m,false,24);
            m.setPos(r.origin);r.cast(m,1);r.beat(m,14);r.stand(3,0,2);
            r.beat(m,22);r.beat(m,30);r.beat(m,44);
            r.damage(0);r.recovery(m,true,46);
            m.setPos(r.origin);r.stand(3,0,0);r.cast(m,1);r.beat(m,14);
            r.stone(BlockPos.containing(r.origin.add(2,1,0)));
            r.beat(m,22);r.damage(0);
            h.assertTrue(m.position().distanceTo(r.origin)<.02,"New wall failed to cancel teleport");
            r.recovery(m,true,36);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="garrison")
    public static void crossAxesAndJump(GameTestHelper h) {
        try(var r=new Room(h)) {
            var m=r.add(JAILER,0);
            for(double[] trial:new double[][]{{3,0,0,16},{0,0,-3,16},{1,0,1,0},{3,.7,0,0},{4.8,0,0,0}}) {
                r.stand(2,0,0);r.cast(m,2);r.beat(m,12);
                r.stand(2+trial[0],trial[1],trial[2]);
                r.beat(m,37);r.damage(0);r.beat(m,38);
                r.damage((float)trial[3]);r.recovery(m,false,26);
            }
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="garrison")
    public static void toxicMistAndLifeDrain(GameTestHelper h) {
        try(var r=new Room(h)) {
            var m=r.add(BEAST,0);
            m.setHealth(80);
            r.stand(3,0,0);r.cast(m,1);r.beat(m,14);r.beat(m,25);r.damage(0);
            r.beat(m,26);r.damage(6);
            h.assertTrue(r.p.hasEffect(MobEffects.POISON)&&r.p.getEffect(MobEffects.POISON).getDuration()==40,
                    "Mist did not poison for two seconds");
            r.beat(m,46);r.damage(18);
            h.assertTrue(m.getHealth()==86&&m.progress()==1&&m.anchor(0).distanceTo(r.p.position())<.02,
                    "Overlapping mist and bite must resolve as one six-point heal");
            r.beat(m,64);r.damage(24);r.recovery(m,false,30);
            r.p.removeEffect(MobEffects.POISON);
            r.cast(m,1);r.beat(m,14);r.stand(0,0,3);r.beat(m,26);
            r.stand(0,.6,3);r.beat(m,46);r.stand(0,0,3);r.beat(m,64);
            r.damage(0);r.recovery(m,true,54);
            h.assertTrue(!r.p.hasEffect(MobEffects.POISON)&&m.progress()==0&&m.getHealth()==86,"Missed bite healed");
            r.stand(5,0,0);r.cast(m,2);r.beat(m,10);r.beat(m,30);r.damage(16);r.recovery(m,false,25);
            r.cast(m,2);r.beat(m,10);r.stand(5,.6,0);r.beat(m,30);r.damage(0);
            r.stand(5,0,0);r.cast(m,2);r.beat(m,10);r.stand(5,0,1.1);r.beat(m,30);r.damage(0);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="garrison")
    public static void doubledMistTickKeepsPoisonNonlethal(GameTestHelper h) {
        try(var r=new Room(h)){
            var beast=r.add(BEAST,0);
            r.cast(beast,1);r.beat(beast,26);r.damage(6);
            var poison=r.p.getEffect(MobEffects.POISON);
            for(int i=0;i<40;i++)poison.tick(r.p,()->{});
            r.damage(8);
            r.p.removeEffect(MobEffects.POISON);
            r.cast(beast,1);r.beat(beast,26);
            r.p.setHealth(2);
            poison=r.p.getEffect(MobEffects.POISON);
            // At level I the pulse is applied when the remaining duration reaches 25.
            for(int i=0;i<16;i++)poison.tick(r.p,()->{});
            r.damage(7);
            r.cast(beast,1);r.beat(beast,26);
            r.p.setHealth(1);
            poison=r.p.getEffect(MobEffects.POISON);
            for(int i=0;i<16;i++)poison.tick(r.p,()->{});
            r.damage(6);
            r.p.setHealth(20);
            r.p.addEffect(new net.minecraft.world.effect.MobEffectInstance(MobEffects.POISON,100));
            r.p.getEffect(MobEffects.POISON).tick(r.p,()->{});r.damage(7);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="garrison")
    public static void twoBitesOneHeal(GameTestHelper h) {
        try(var r=new Room(h)) {
            var other=new GarrisonCombatTests.Visitor(r.level);
            other.setPos(r.origin.add(-3,0,0));
            other.setOnGround(true);
            r.level.addNewPlayer(other);
            try {
                var m=r.add(BEAST,0);
                m.setHealth(65);
                r.stand(3,0,0);r.cast(m,1);r.beat(m,14);
                r.beat(m,46);r.damage(12);
                h.assertTrue(other.total==12&&m.getHealth()==71,"Drain must strike both players but heal only once");
                r.stand(0,0,-5);r.beat(m,64);
                r.recovery(m,false,30);
            } finally {r.level.removePlayerImmediately(other,Entity.RemovalReason.DISCARDED);}
        }
        h.succeed();
    }
}
