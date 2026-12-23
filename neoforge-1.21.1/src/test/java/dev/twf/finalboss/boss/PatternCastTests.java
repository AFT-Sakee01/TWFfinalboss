package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public class PatternCastTests {
    // FakePlayer ordinarily ignores hurt. Record the pre-armour packets instead, with no knockback.
    private static final class Witness extends FakePlayer {
        float damage;
        boolean blocking;
        @Override public boolean isBlocking() { return blocking; }
        Witness(GameTestHelper h) {
            super(h.getLevel(), new GameProfile(UUID.randomUUID(), "RoofTester"));
        }
        @Override public boolean hurt(DamageSource source, float amount) {
            damage += amount;
            return true;
        }
    }

    private static final class Battle implements AutoCloseable {
        final ApocalypseKnight boss;
        final Witness player;
        final PatternCast cast;
        Battle(GameTestHelper h, int id) {
            Vec3 center = h.absoluteVec(new Vec3(12.5, 1, 12.5));
            player = new Witness(h);
            player.setPos(center);
            boss = KnightRegistry.KNIGHT.get().create(h.getLevel());
            boss.prepare(new TowerArena(h.getLevel(), center, 10, false), id);
            h.assertTrue(boss.join(player), "Failed to admit witness");
            boss.countdown = 0;
            boss.cast = cast = new PatternCast(boss, id);
        }
        void until(int exclusive) {
            while (boss.cast == cast && cast.t < exclusive) {
                boss.tickCount++;
                boss.tick();
            }
        }
        @Override public void close() { boss.discard(); }
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void elementalCountersOnRider(GameTestHelper h) {
        try(var b=new Battle(h,9)) {
            b.until(8);
            var p=b.player;
            b.boss.hurt(p.damageSources().explosion(p,p),5);
            b.until(25);
            b.boss.hurt(p.damageSources().explosion(p,p),3);
            b.until(100);
            h.assertTrue(b.boss.cast==null && b.boss.broken() && b.boss.recovery==100,
                    "Explosive hits on the rider must break reins away from posts");
        }
        try(var b=new Battle(h,11)) {
            b.until(4);
            var p=b.player;
            b.boss.hurt(p.damageSources().inFire(),20);
            b.boss.hurt(new DamageSource(p.damageSources().inFire().typeHolder(),p),5);
            b.until(18);
            h.assertTrue(b.boss.cast==b.cast,"Fire from the environment counted toward the flag");
            b.boss.hurt(new DamageSource(p.damageSources().inFire().typeHolder(),p),1);
            b.until(19);
            h.assertTrue(b.boss.cast==null && b.boss.getHealth()<=b.boss.getMaxHealth()-20,
                    "Six fire damage did not burn the flag and retaliate");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_range")
    public static void knightPatternTimings(GameTestHelper h) {
        // id, ticks from arrival through final impact, damage at the centre, landing recovery
        int[][] cases = {
                {1,70,20,80}, {2,80,16,80}, {3,82,18,80}, {4,41,32,80}, {5,26,20,24}, {6,40,0,30},
                {101,98,40,80}, {104,21,32,80}, {7,101,74,80}, {8,61,30,80}, {9,130,24,80},
                {10,80,0,80}, {11,80,0,0}, {12,51,16,40}, {107,139,74,80}, {108,91,50,80},
                {13,140,54,80}, {14,50,24,100}, {15,100,22,80}, {16,70,28,80}, {17,26,0,32}, {18,110,96,140}
        };
        for (int[] row : cases) {
            try (Battle b = new Battle(h, row[0])) {
                b.until(221);
                String msg = "Pattern " + row[0] + " ";
                h.assertTrue(b.cast.t == row[1] && b.boss.cast == null, msg + "ended on tick " + b.cast.t);
                h.assertTrue(Math.abs(b.player.damage - row[2] * KnightConfig.DAMAGE.get()) < .001,
                        msg + "unexpected damage " + b.player.damage);
                h.assertTrue(b.boss.recovery == row[3], msg + "recovery " + b.boss.recovery);
            }
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void secondPhaseWindows(GameTestHelper h) {
        double scale=KnightConfig.DAMAGE.get();
        try(Battle b=new Battle(h,7)) {
            b.until(100);
            h.assertTrue(Math.abs(b.player.damage-54*scale)<.001,"Pin links discharged too early");
            b.until(101);
            h.assertTrue(Math.abs(b.player.damage-74*scale)<.001,"Missing pin link damage");
        }
        try(Battle b=new Battle(h,8)) {
            b.until(1);
            b.player.setPos(b.boss.center().add(7,0,0));
            for(int i=0;i<3;i++) {
                b.until(20+20*i);
                h.assertTrue(Math.abs(b.player.damage-i*10*scale)<.001,"Solar pulse arrived early");
                b.until(21+20*i);
                h.assertTrue(Math.abs(b.player.damage-(i+1)*10*scale)<.001,"Missed solar pulse");
            }
        }
        try(Battle b=new Battle(h,10)) {
            b.player.setPos(b.boss.center().add(0,0,9));
            b.until(20);
            h.assertTrue(b.player.damage==0,"Wind hit before the horn");
            b.until(21);
            h.assertTrue(Math.abs(b.player.damage-20*scale)<.001,"Wind missed the rim");
        }
        try(Battle b=new Battle(h,12)) {
            b.until(20);
            h.assertTrue(b.player.damage==0,"Inner bell landed early");
            b.until(21);
            h.assertTrue(Math.abs(b.player.damage-16*scale)<.001,"Inner bell missed the centre");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void movingChargeAndMoonGuard(GameTestHelper h) {
        double scale=KnightConfig.DAMAGE.get();
        try(Battle b=new Battle(h,108)) {
            Witness second=new Witness(h);
            second.setPos(b.boss.center().add(4,0,3));
            b.boss.countdown=1;
            h.assertTrue(b.boss.join(second),"Second eclipse participant");
            b.boss.countdown=0;
            try {
                // Return to the same spot after each solar pulse. The second player cannot borrow strides.
                for (int t=0;t<=50;t++) {
                    int beat=t<=10?t:(t-10)%20;
                    int travel=t<=10?Math.min(beat,10-beat):Math.min(beat,20-beat);
                    b.player.setPos(b.boss.center().add(0,0,.2*travel));
                    b.until(t+1);
                }
                h.assertTrue(b.player.damage==0 && Math.abs(second.damage-30*scale)<.001,"Solar charge was positional or shared");
                b.player.setShiftKeyDown(true);
                second.blocking=true;
                b.until(71);
                h.assertTrue(b.player.damage==0 && Math.abs(second.damage-30*scale)<.001,"Guarding a lunar strike failed");
                b.player.setShiftKeyDown(false);
                second.blocking=false;
                b.until(91);
                h.assertTrue(Math.abs(b.player.damage-10*scale)<.001 && Math.abs(second.damage-40*scale)<.001,
                        "A released guard blocked the next lunar strike");
            } finally { Fx.take(second); }
        }
        try(Battle b=new Battle(h,8)) {
            for(int t=0;t<=20;t++) {
                b.player.setPos(b.boss.center().add(.22*t,0,0));
                b.until(t+1);
            }
            h.assertTrue(b.player.damage==0,"Solar charge rejected normal walking");
            b.until(41);
            h.assertTrue(Math.abs(b.player.damage-10*scale)<.001,"Solar charge carried over into another pulse");
            b.player.setPos(b.player.position().add(0,1.2,0));
            b.until(51);
            b.player.setPos(b.player.position().add(0,-1.2,0));
            b.until(61);
            h.assertTrue(Math.abs(b.player.damage-20*scale)<.001,"Vertical movement charged a solar ward");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void knightCounterplay(GameTestHelper h) {
        for(int id:new int[]{4,104}) try (Battle b = new Battle(h, id)) {
            int lock=id==4?20:4, impact=id==4?40:20;
            b.until(lock+1);
            // A normal walking pace must still clear the hit circle after the lock.
            for (int t=lock+1;t<=impact;t++) {
                double d=.15*(t-lock);
                b.player.setPos(b.boss.center().add(d,0,d));
                b.until(t+1);
            }
            h.assertTrue(b.player.damage == 0 && b.boss.broken(), "Diagonal withdrawal or lock failed");
        }
        for (int sign:new int[]{-1,1}) try (Battle b = new Battle(h,104)) {
            b.until(5);
            for(int t=5;t<=20;t++) {
                double d=sign*.15*(t-4);
                b.player.setPos(b.boss.center().add(d,0,d));
                b.until(t+1);
            }
            h.assertTrue(b.player.damage==0 && b.boss.broken() && b.boss.recovery==120,"Escape required a particular direction");
        }
        try (Battle b = new Battle(h,104)) {
            b.until(5);
            b.player.setPos(b.boss.center().add(5,0,5));
            b.until(21);
            h.assertTrue(b.player.damage==0 && !b.boss.broken(),"Teleport earned a dodge");
        }
        try (Battle b = new Battle(h,4)) {
            b.until(21);
            for (int t=1;t<=20;t++) {
                b.player.setPos(b.boss.center().add(.4*Math.min(t,20-t),0,0));
                b.until(21+t);
            }
            h.assertTrue(b.player.damage>0 && !b.boss.broken(),"Re-entering the crater still granted a dodge");
        }
        try (Battle b = new Battle(h, 9)) {
            b.until(10);
            b.player.setPos(b.boss.center().add(2, 0, -3));
            b.until(100);
            h.assertTrue(b.boss.recovery == 100 && b.boss.broken(), "Reins failed to catch");
        }
        try (Battle b = new Battle(h, 3)) {
            b.until(1); // Lock the shield to z=0. Dodge the outbound blade and stand in the return arc.
            b.player.setPos(b.boss.center().add(0,0,6.5));
            b.until(82);
            h.assertTrue(b.player.damage==0 && b.boss.cast==null,"Shield recall still dealt damage");
        }
        try (Battle b = new Battle(h, 6)) {
            b.until(4);
            h.assertTrue(b.cast.block(b.player, b.player.damageSources().playerAttack(b.player)), "No parry");
            b.player.setPos(b.boss.center().add(3, 0, 0));
            b.until(57);
            h.assertTrue(b.player.damage == 0 && b.boss.cast == null && b.cast.t == 57, "Parry recovery");
        }
        try (Battle b = new Battle(h, 6)) {
            b.until(39);
            var attack=b.player.damageSources().playerAttack(b.player);
            h.assertTrue(b.cast.block(b.player,attack) && !b.cast.block(b.player,attack),"Double or missing parry");
            b.until(61);
            h.assertTrue(b.player.damage==0 && b.boss.cast==b.cast,"Late guard fired before its windup");
            b.until(62);
            h.assertTrue(Math.abs(b.player.damage-24*KnightConfig.DAMAGE.get())<.001 && b.boss.cast==null,
                    "Late guard did not counter exactly once");
        }
        try (Battle b = new Battle(h, 11)) {
            b.until(2);
            float hp = b.boss.getHealth();
            b.cast.strike(b.player, 0);
            b.until(14);
            h.assertTrue(b.boss.getHealth() == hp, "Single strike broke the banner");
            b.cast.strike(b.player, 0);
            b.until(15);
            h.assertTrue(b.boss.cast == null && b.boss.getHealth() < hp, "Broken banner did not retaliate");
        }
        h.succeed();
    }
}
