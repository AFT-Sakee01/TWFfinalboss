package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public class CoopGameTests {
    // Forge fake players ignore connection teleports and incoming damage. Drive their feet and
    // record pre-armour hits, leaving cast timing, permissions, sigils and the arena real.
    private static final class Fighter extends FakePlayer {
        int hits;
        Fighter(GameTestHelper h,String name) {
            super(h.getLevel(),new GameProfile(UUID.randomUUID(),name));
        }
        @Override public boolean hurt(DamageSource source,float amount) {
            hits++;
            return true;
        }
        DamageSource fire() { return new DamageSource(damageSources().inFire().typeHolder(),this); }
        DamageSource blast() { return damageSources().explosion(this,this); }
    }

    private static final class Pair implements AutoCloseable {
        final GameTestHelper h;
        final ApocalypseKnight boss;
        final Fighter a,b;
        int frame;

        Pair(GameTestHelper h,int id) {
            this.h=h;
            Vec3 c=h.absoluteVec(new Vec3(12.5,1,12.5));
            a=new Fighter(h,"MainTower"); b=new Fighter(h,"Relay");
            a.setPos(c); b.setPos(c);
            boss=KnightRegistry.KNIGHT.get().create(h.getLevel());
            TowerArena arena=new TowerArena(h.getLevel(),c,10,true);
            // Keep auxiliary targets in the loaded test chunk, well clear of surrounding tests.
            for (int s=1;s<=5;s++) arena.sites[s]=c.add(7,0,0);
            boss.prepare(arena,0);
            h.assertTrue(boss.join(a) && boss.join(b),"pair admission failed");
            boss.countdown=0;
            boss.cast=new CoopCast(boss,id);
            int prep=CoopRules.prep(id);
            frame=-prep-1;
            run(-prep);
            h.assertTrue(Fx.take(a).paths().stream().anyMatch(p->p.kind()==Fx.Cue.RIFT && p.duration()==prep
                    && p.from().distanceToSqr(boss.origin())<1e-8),"Missing or mistimed portal "+id);
            run(-2);
            h.assertTrue(boss.siteOf(b)==0 && !boss.allowsDamage(a),"Premature warp or opening "+id);
            run(-1);
            h.assertTrue(boss.siteOf(b)>0 && boss.cast.t==prep && boss.flying()==(id!=6 && id!=11),
                    "Late warp or departure "+id);
        }

        void run(int tick) {
            while (frame<tick) {
                int before=boss.siteOf(b);
                h.assertTrue(boss.cast instanceof CoopCast,"premature end at "+frame);
                boss.tickCount++;
                boss.tick();
                frame++;
                if (before!=boss.siteOf(b)) b.setPos(boss.site(boss.siteOf(b)));
            }
        }

        void hit(String label) { hit(b,label); }

        Sigil find(Fighter player,String label) {
            return h.getLevel().getEntitiesOfClass(Sigil.class,player.getBoundingBox().inflate(3.5)).stream()
                    .filter(s->s.isAlive() && s.getName().getString().contains(label)).findFirst().orElse(null);
        }

        Sigil target(Fighter player,String label) {
            Sigil sigil=find(player,label);
            h.assertTrue(sigil!=null,"missing "+label+" at "+frame);
            return sigil;
        }

        void hit(Fighter player,String label) {
            h.assertTrue(target(player,label).hurt(player.damageSources().playerAttack(player),1),"rejected hit on "+label);
        }

        void walk(Fighter player,int ticks) {
            for(int i=0;i<ticks;i++) {
                player.setPos(player.position().add(0,0,.25));
                run(frame+1);
            }
        }

        void finish(int tick,int recovery,int hitsA,int hitsB) {
            run(tick);
            h.assertTrue(boss.cast==null && boss.recovery==recovery,"wrong landing at "+frame);
            h.assertTrue(boss.siteOf(b)==0,"relay stranded");
            h.assertTrue(a.hits==hitsA && b.hits==hitsB,"unexpected hits "+a.hits+"/"+b.hits);
        }

        @Override public void close() { boss.discard(); Fx.take(a); Fx.take(b); }
    }

    @GameTest(template="arena",batch="castle_range")
    public static void towerGateJumpAndLock(GameTestHelper h) {
        try (var r=new Pair(h,1)) {
            r.run(17);
            r.a.setPos(r.boss.center().add(0,1,4));
            r.run(27);
            r.a.setPos(r.boss.center());
            h.assertTrue(r.find(r.b,"方锁")==null,"jump also charged the blast lock");
            // The relay misses only the low wave. A wrong jump cannot remove their lock.
            r.run(40);
            r.a.setShiftKeyDown(true);
            r.b.setShiftKeyDown(true);
            r.run(69);
            r.hit("三角锁");
            r.finish(110,80,0,1);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void towerBlastOwnershipAndThreshold(GameTestHelper h) {
        try (var r=new Pair(h,1)) {
            float hp=r.boss.getHealth();
            r.run(12);
            r.boss.hurt(r.b.blast(),8);
            r.boss.hurt(r.a.damageSources().explosion(null,null),8);
            r.boss.hurt(r.a.fire(),8);
            r.run(27);
            h.assertTrue(r.find(r.b,"锁")==null,"old centre mark, wrong element or non-lead blast opened a lock");
            r.a.setPos(r.boss.center().add(-4,0,4));
            r.run(30);
            var blast=r.a.blast();
            r.boss.hurt(blast,5);
            r.target(r.a,"雷核").hurt(blast,7);
            r.run(41);
            h.assertTrue(r.find(r.b,"锁")==null,"one seven-point blast counted twice on rider and core");
            r.boss.hurt(r.a.blast(),1);
            r.run(43);
            h.assertTrue(r.find(r.b,"三角锁")==null && r.boss.getHealth()==hp,"wrong branch or shield damage leak");
            r.boss.cast.strike(r.a,12);
            r.run(44);
            r.hit("方锁");
            r.a.setPos(r.boss.center());
            r.a.setShiftKeyDown(true);
            r.b.setShiftKeyDown(true);
            r.finish(110,80,1,1);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void towerIdleMarksNoLongerOpenGate(GameTestHelper h) {
        try (var r=new Pair(h,1)) {
            r.run(40);
            r.a.setShiftKeyDown(true);
            r.b.setShiftKeyDown(true);
            r.run(69);
            h.assertTrue(r.find(r.b,"锁")==null,"stationary lead generated a relay lock");
            r.boss.cast.strike(r.b,11);
            r.finish(110,80,2,1);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void towerMirrorWindow(GameTestHelper h) {
        try (var r=new Pair(h,6)) {
            r.run(5);
            h.assertFalse(r.boss.hurt(r.a.damageSources().playerAttack(r.a),4),"trigger hit damaged boss");
            r.run(13); r.hit("镜心");
            r.a.setPos(r.boss.center().add(2,0,0));
            r.run(34);
            h.assertFalse(r.boss.allowsDamage(r.a),"premature damage");
            r.run(35);
            h.assertTrue(r.boss.allowsDamage(r.a) && !r.boss.allowsDamage(r.b),"wrong attacker");
            r.run(59); r.hit("反射炮击");
            r.finish(115,0,0,0);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void towerReins(GameTestHelper h) {
        try (var r=new Pair(h,9)) {
            r.a.setPos(r.boss.center().add(-2.2,0,1.5));
            r.b.setPos(r.boss.site(2).add(-2.2,0,0));
            r.run(75);
            r.b.setPos(r.boss.site(2));
            r.run(89); r.hit("击断金扣");
            r.finish(100,100,0,0);
            h.assertTrue(r.boss.broken(),"successful reins did not break armour");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void towerFlagCracks(GameTestHelper h) {
        try (var r=new Pair(h,11)) {
            float hp=r.boss.getHealth();
            r.run(2);
            r.target(r.b,"魂核 0/2 · 封锁");
            r.hit("魂核");
            r.boss.hurt(r.b.fire(),6);
            r.boss.hurt(r.a.damageSources().inFire(),6);
            r.boss.hurt(r.a.blast(),6);
            r.run(5);
            r.target(r.b,"魂核 0/2 · 封锁");
            r.a.setPos(r.boss.center().add(-4,0,0));
            r.run(6);
            r.target(r.a,"血旗").hurt(r.a.fire(),5);
            r.run(17);
            r.target(r.b,"魂核 0/2 · 封锁");
            r.boss.hurt(r.a.fire(),1);
            r.run(19);
            r.hit("魂核 0/2 · 攻击");
            r.run(22);
            r.hit("魂核");
            h.assertTrue(!r.boss.allowsDamage(r.a) && r.boss.getHealth()==hp,"oath opened before implosion");
            r.b.setPos(r.boss.site(5).add(4,0,0));
            r.run(34);
            r.a.setPos(r.boss.center().add(-2.5,0,0));
            r.b.setPos(r.boss.site(5));
            r.run(64); r.hit("魂核 1/2 · 攻击");
            h.assertTrue(r.boss.allowsDamage(r.a) && !r.boss.allowsDamage(r.b),"second crack did not open");
            r.finish(164,0,0,0);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void towerFlameArrowAndFireAspect(GameTestHelper h) {
        try (var r=new Pair(h,11)) {
            r.run(12);
            var arrow=new Arrow(r.a.level(),r.a,new ItemStack(Items.ARROW),null);
            arrow.igniteForSeconds(10);
            r.boss.hurt(r.a.damageSources().arrow(arrow,r.a),5);
            r.run(13);
            r.target(r.b,"魂核 0/2 · 封锁");
            var sword=new ItemStack(Items.IRON_SWORD);
            sword.enchant(r.a.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                    .getHolderOrThrow(Enchantments.FIRE_ASPECT),1);
            r.a.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,sword);
            r.hit(r.a,"血旗");
            r.run(14);
            r.target(r.b,"魂核 0/2 · 攻击");
            h.assertTrue(!r.boss.allowsDamage(r.a),"finishing a charge bypassed the relay's soul core");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void towerFlagWithoutElementalGear(GameTestHelper h) {
        try (var r=new Pair(h,11)) {
            r.a.setPos(r.boss.center().add(-2,0,-2));
            r.run(2);
            r.hit(r.a,"血旗");
            r.run(11);
            r.boss.hurt(r.a.damageSources().playerAttack(r.a),5);
            r.run(12);
            r.target(r.b,"魂核 0/2 · 封锁");
            r.boss.hurt(r.a.damageSources().playerAttack(r.a),5);
            r.run(13);
            r.hit("魂核 0/2 · 攻击");
            r.a.setPos(r.boss.center().add(-4,0,0));
            r.b.setPos(r.boss.site(5).add(-4,0,0));
            r.run(34);
            r.a.setPos(r.boss.center().add(-2,0,-1));
            r.b.setPos(r.boss.site(5));
            r.run(40);
            r.hit("魂核 1/2 · 攻击");
            h.assertTrue(r.boss.allowsDamage(r.a) && !r.boss.allowsDamage(r.b),"mundane route did not open");
            r.finish(140,0,0,0);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void towerEclipse(GameTestHelper h) {
        try (var r=new Pair(h,108)) {
            r.run(3);
            r.hit("日核");
            r.walk(r.a,16);
            r.run(92);
            h.assertTrue(r.a.hits==0 && r.b.hits==0,"solar cover missed someone off the old shadow");
            r.walk(r.b,8);
            r.hit(r.a,"月核");
            r.finish(140,80,0,0);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void towerEclipseBothRolesRequired(GameTestHelper h) {
        try (var r=new Pair(h,108)) {
            r.run(5);
            r.a.setPos(r.boss.center().add(3,0,0));
            r.b.setPos(r.boss.site(4).add(3,0,0));
            r.run(6);
            r.hit("日核");
            r.walk(r.a,15);
            r.run(91);
            h.assertTrue(r.a.hits==1 && r.b.hits==1,"standing on the old mark or teleporting counted as a run");
            r.walk(r.b,8);
            r.boss.cast.strike(r.b,61);
            r.finish(140,80,2,2);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void towerHorseSweepsInOrder(GameTestHelper h) {
        try (var r=new Pair(h,18)) {
            Vec3 c=r.boss.center();
            r.run(24);
            var paths=Fx.take(r.a).paths();
            h.assertTrue(paths.stream().anyMatch(path->path.kind()==Fx.Cue.HORSE && path.duration()==6
                    && path.from().equals(c.add(-10,0,0)) && path.to().equals(c.add(10,0,0))),
                    "first charge missing or mismatched");
            r.run(26);
            h.assertTrue(r.a.hits==0,"hit before reaching centre");
            r.run(27);
            h.assertTrue(r.a.hits==1,"missed the centre of a fast charge");
            r.run(30);
            h.assertTrue(r.a.hits==1 && r.boss.siteOf(r.b)==2,"centre hit or relay mistimed");
            r.run(43);
            h.assertTrue(r.a.hits==1,"first charge hit twice");
            r.a.setPos(c.add(0,0,8));
            r.run(69);
            h.assertTrue(r.a.hits==1,"second horse hit the entire lane");
            r.run(70);
            h.assertTrue(r.a.hits==2,"second horse missed the far edge");
            r.run(79);
            r.a.setPos(c);
            r.run(81);
            r.a.setPos(c.add(-8.5,0,-8.5));
            r.run(105);
            h.assertTrue(r.a.hits==3,"diagonal horse missed its approach");
            r.run(117);
            h.assertTrue(r.a.hits==3 && r.b.hits==0,"duplicate or off-roof charge");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void towerThreeLocksAndRepair(GameTestHelper h) {
        try (var r=new Pair(h,18)) {
            Vec3 c=r.boss.center();
            r.run(14); r.hit("第 1 锁");
            r.a.setPos(c.add(0,0,3));
            r.run(55);
            h.assertTrue(r.boss.siteOf(r.b)==2,"missed relay to second lock");
            r.a.setPos(c.add(3,0,3));
            r.run(94); r.hit("第 3 锁");
            r.a.setPos(c.add(-5,0,2));
            r.run(135); r.hit("补一锁");
            r.run(155); r.hit(r.a,"盾核");
            r.a.setPos(c.add(-4,0,-4));
            r.b.setPos(r.boss.site(4).add(0,0,3));
            r.run(163);
            r.b.setShiftKeyDown(true);
            r.run(167);
            r.b.setShiftKeyDown(false);
            r.run(174);
            r.b.setPos(r.boss.site(4));
            r.hit("击钟");
            r.finish(200,140,0,0);
            h.assertTrue(r.boss.broken(),"missed full break after repair");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void towerMirrorMissDoesNotRevokeDamage(GameTestHelper h) {
        try (var r=new Pair(h,6)) {
            r.run(3);
            r.boss.hurt(r.a.damageSources().playerAttack(r.a),4);
            r.run(14); r.hit("镜心");
            r.a.setPos(r.boss.center().add(2,0,0));
            r.run(69);
            r.a.setPos(r.boss.center().add(2,0,2));
            r.run(83);
            h.assertTrue(r.boss.allowsDamage(r.a) && !r.boss.allowsDamage(r.b),"failed parry changed permissions");
            r.finish(113,0,0,1);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void towerPartyLoss(GameTestHelper h) {
        try (var r=new Pair(h,18)) {
            r.run(10);
            r.a.setPos(r.boss.center().add(0,0,3));
            r.run(50);
            r.boss.leave(r.a);
            r.finish(51,80,0,0);
            h.assertTrue(r.boss.allowsDamage(r.b),"remaining player could not resume");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_range")
    public static void towerFailedMechanicsGiveNoFreeOpening(GameTestHelper h) {
        try (var r=new Pair(h,6)) {
            r.finish(80,0,0,0);
        }
        try (var r=new Pair(h,6)) {
            r.run(4);
            r.boss.hurt(r.a.damageSources().playerAttack(r.a),4);
            r.a.setPos(r.boss.center().add(2,0,0));
            r.run(113);
            h.assertFalse(r.boss.allowsDamage(r.a) || r.boss.allowsDamage(r.b),"shield fell early");
            r.finish(114,0,0,0);
        }
        try (var r=new Pair(h,11)) {
            r.boss.setHealth(r.boss.getMaxHealth()*.8f);
            float before=r.boss.getHealth();
            r.run(5);
            r.a.setPos(r.boss.center().add(-4,0,0));
            r.b.setPos(r.boss.site(5).add(-4,0,0));
            r.run(38);
            r.a.setPos(r.boss.center());
            r.b.setPos(r.boss.site(5));
            r.finish(80,0,0,0);
            h.assertTrue(r.boss.getHealth()>before,"failed oath did not heal boss");
        }
        h.succeed();
    }
}
