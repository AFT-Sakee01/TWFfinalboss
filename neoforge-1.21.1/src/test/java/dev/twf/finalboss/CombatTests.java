package dev.twf.finalboss;

import com.mojang.authlib.GameProfile;
import dev.twf.finalboss.combat.WeaponCombat;
import java.util.UUID;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameRules;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public class CombatTests {
    @BeforeBatch(batch = "defaultBatch")
    public static void prepareArenas(ServerLevel level) {
        // Only spawn the mobs specified by each test. Random underground packs can
        // intercept bolts and explode next to a target when multiple players join.
        if (level.getServer() instanceof GameTestServer && Boolean.getBoolean("twffinalboss.lootTests")) {
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
        }
    }

    private static ServerPlayer player(GameTestHelper h) {
        return new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "RelicTester"));
    }

    @GameTest(template = "arena")
    public static void protectedTargets(GameTestHelper h) {
        var owner = player(h);
        var wolf = h.spawnWithNoFreeWill(EntityType.WOLF, 3, 1, 3);
        wolf.tame(owner);
        h.assertFalse(WeaponCombat.canHit(owner, wolf), "Pet allowed");
        h.assertFalse(WeaponCombat.canHit(owner, player(h)), "PvP allowed");
        h.assertFalse(WeaponCombat.canHit(owner, h.spawnWithNoFreeWill(EntityType.COW, 5, 1, 4)), "Cow allowed");
        var enemy = h.spawnWithNoFreeWill(EntityType.HUSK, 8, 1, 3);
        h.assertTrue(WeaponCombat.canHit(owner, enemy), "Enemy rejected");
        var board = h.getLevel().getScoreboard();
        var team = board.addPlayerTeam("twf_relic_test");
        try {
            board.addPlayerToTeam(owner.getScoreboardName(), team);
            board.addPlayerToTeam(enemy.getScoreboardName(), team);
            h.assertFalse(WeaponCombat.hurt(owner, enemy, 4), "Ally damaged");
        } finally {
            board.removePlayerTeam(team);
        }
        h.succeed();
    }

    @GameTest(template = "arena")
    public static void independentHits(GameTestHelper h) {
        var owner = player(h);
        var enemy = h.spawnWithNoFreeWill(EntityType.CREEPER, 5, 1, 5);
        var normal = owner.damageSources().playerAttack(owner);
        h.assertFalse(WeaponCombat.isSkillDamage(normal), "Ordinary hit tagged as skill");
        h.assertTrue(enemy.hurt(normal, 5), "First normal hit failed");
        int previous = enemy.invulnerableTime;
        h.assertTrue(WeaponCombat.hurt(owner, enemy, 3), "First pass lost");
        h.assertTrue(WeaponCombat.hurt(owner, enemy, 3), "Second pass lost");
        h.assertTrue(WeaponCombat.isSkillDamage(enemy.getLastDamageSource()), "Missing marker");
        h.assertTrue(enemy.invulnerableTime == previous, "Normal invulnerability changed");
        h.assertFalse(enemy.hurt(normal, 4), "Normal protection bypassed");
        h.assertTrue(enemy.hurt(normal, 6), "Increased normal damage rejected");
        h.assertTrue(enemy.getHealth() == 8, "Expected 5+3+3+1, health was " + enemy.getHealth());
        h.succeed();
    }

    @GameTest(template = "arena")
    public static void armorAndAbsorption(GameTestHelper h) {
        var owner = player(h);
        var enemy = h.spawnWithNoFreeWill(EntityType.CREEPER, 4, 1, 6);
        enemy.getAttribute(Attributes.ARMOR).setBaseValue(20);
        enemy.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(2);
        enemy.setAbsorptionAmount(2);
        h.assertTrue(WeaponCombat.hurt(owner, enemy, 8), "Absorption hit failed");
        h.assertTrue(enemy.getAbsorptionAmount() == 0 && enemy.getHealth() > 14 && enemy.getHealth() < 20,
                "Armor / absorption ignored");
        h.assertTrue(enemy.invulnerableTime == 0, "A skill suppressed the next normal attack");
        h.succeed();
    }
}
