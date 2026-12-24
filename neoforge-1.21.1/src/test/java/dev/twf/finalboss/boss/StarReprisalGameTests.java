package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.boss.armor.ArmorGear;
import dev.twf.finalboss.boss.armor.stars.StarCatch;
import dev.twf.finalboss.boss.armor.stars.StarCatchChecks;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class StarReprisalGameTests {
    private static final class Target extends FakePlayer {
        int hits;
        Target(GameTestHelper h,Vec3 at) {
            super(h.getLevel(),new GameProfile(UUID.randomUUID(),"StarFan"));
            setPos(at);
            for(var slot:new EquipmentSlot[]{EquipmentSlot.HEAD,EquipmentSlot.LEGS})
                setItemSlot(slot,new ItemStack(ArmorGear.item(slot)));
        }
        @Override public boolean isCreative() { return false; }
        @Override public boolean hurt(DamageSource src,float damage) {
            if(!StarCatch.isProjectile(this,src)) throw new AssertionError("unmarked reprisal");
            hits++;
            return true;
        }
    }

    @GameTest(template="arena",batch="armor_stars")
    public static void fiveRaysShareOneCatch(GameTestHelper h) {
        Vec3 center=h.absoluteVec(new Vec3(10.5,66,10.5));
        var k=KnightRegistry.KNIGHT.get().create(h.getLevel());
        var arena=new TowerArena(h.getLevel(),center,10,true);
        k.prepare(arena,0);
        k.setPos(center.add(0,0,-8));
        var fan=new RelicReprisal();
        var dodge=new Target(h,center.add(0,0,2));
        var hit=new Target(h,center.add(0,0,2));
        try {
            for(var player:new Target[]{dodge,hit}) {
                arena.slots.put(player.getUUID(),0);
                fan.respond(k,player);
            }
            dodge.setPos(dodge.position().add(1.05,0,0));
            for(int tick=0;tick<36;tick++) {
                fan.tick(k);
                StarCatchChecks.end(dodge);
                StarCatchChecks.end(hit);
                if(tick<18) h.assertTrue(StarCatch.count(dodge)==0,"rewarded a live fan");
            }
            h.assertTrue(hit.hits==1 && StarCatch.count(hit)==0,"contact did not veto the fan");
            h.assertTrue(dodge.hits==0 && StarCatch.count(dodge)==1,"expected one graze after five rays");
            StarCatchChecks.perfect(dodge);
            h.assertTrue(StarCatch.count(dodge)==1,"double reward in a single tick");
            dodge.setItemSlot(EquipmentSlot.LEGS,ItemStack.EMPTY);
            h.assertTrue(StarCatch.count(dodge)==0,"unequip did not clear stars");
        } finally {
            StarCatchChecks.leave(hit);
            StarCatchChecks.leave(dodge);
            Fx.take(hit); Fx.take(dodge);
            k.discard();
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="armor_stars")
    public static void noPracticeStars(GameTestHelper h) {
        Vec3 center=h.absoluteVec(new Vec3(10.5,66,10.5));
        var p=new Target(h,center);
        var k=KnightRegistry.KNIGHT.get().create(h.getLevel());
        k.prepare(new TowerArena(h.getLevel(),center,10,true),703);
        try {
            TowerEvents.attach(p,k);
            StarCatchChecks.perfect(p);
            h.assertTrue(StarCatch.watch(p,k)==null && StarCatch.count(p)==0,"practice granted a star");
            TowerEvents.detach(p,k);
            StarCatchChecks.perfect(p);
            h.assertTrue(StarCatch.count(p)==1 && !StarCatch.spend(p),"normal perfect catch or partial spend");
        } finally {
            TowerEvents.detach(p,k);
            StarCatchChecks.leave(p);
            k.discard();
        }
        h.succeed();
    }
}
