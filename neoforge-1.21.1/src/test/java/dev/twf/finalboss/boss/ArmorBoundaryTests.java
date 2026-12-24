package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.boss.armor.ArmorGear;
import dev.twf.finalboss.boss.armor.stars.StarCatch;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class ArmorBoundaryTests {
    private static class Target extends FakePlayer {
        int ordinary, flight, bypass;
        DamageSource last;
        Target(GameTestHelper h) {
            super(h.getLevel(), new GameProfile(UUID.randomUUID(), "TollBoundary"));
        }
        @Override public boolean isCreative() { return false; }
        @Override public boolean hurt(DamageSource source, float amount) {
            last = source;
            if (ArmorGear.exempt(source)) bypass++;
            else if (StarCatch.isProjectile(this, source)) flight++;
            else ordinary++;
            return true;
        }
    }

    @GameTest(template="arena", batch="armor_gear")
    public static void distinguishFieldMeleeAndCrystal(GameTestHelper h) {
        var boss = KnightRegistry.KNIGHT.get().create(h.getLevel());
        var center = h.absoluteVec(new Vec3(12.5, 54, 12.5));
        boss.prepare(new TowerArena(h.getLevel(), center, 10, true), 0);
        Target target = new Target(h);
        target.setPos(center);
        boss.hurtByField(target, 20);
        h.assertTrue(target.bypass == 1 && !target.last.scalesWithDifficulty(), "field must bypass guard");
        boss.hurtPlayer(target, 20);
        h.assertTrue(target.ordinary == 1 && target.last.is(DamageTypeTags.BYPASSES_SHIELD),
                "melee must retain vanilla shield exemption but allow wards");
        boss.hurtProjectile(target, 20);
        h.assertTrue(target.flight == 1 && !StarCatch.isProjectile(target, target.last),
                "only the actual projectile damage call gets the star discount");
        boss.discard();
        h.succeed();
    }
}
