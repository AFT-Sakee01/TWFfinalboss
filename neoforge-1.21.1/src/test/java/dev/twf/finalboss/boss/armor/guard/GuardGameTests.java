package dev.twf.finalboss.boss.armor.guard;

import com.mojang.authlib.GameProfile;
import dev.twf.finalboss.boss.armor.ArmorGear;
import dev.twf.finalboss.boss.armor.stars.StarCatch;
import dev.twf.finalboss.boss.armor.stars.StarEvents;
import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public class GuardGameTests {
    static ServerPlayer player(GameTestHelper h, double x, double z) {
        UUID id = UUID.randomUUID();
        ServerPlayer p = new FakePlayer(h.getLevel(), new GameProfile(id, id.toString().substring(0, 12))) {
            @Override public boolean isBlocking() { return true; }
            @Override public int getTicksUsingItem() { return 5; }
        };
        p.setPos(h.absoluteVec(new Vec3(x, 1, z)));
        p.setYRot(0);
        return p;
    }

    private static void dress(ServerPlayer p) {
        for (var slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
            p.setItemSlot(slot, new ItemStack(ArmorGear.item(slot)));
        }
    }

    private static PlayerTeam team(GameTestHelper h, ServerPlayer... players) {
        var board = h.getLevel().getScoreboard();
        PlayerTeam team = board.addPlayerTeam(players[0].getScoreboardName());
        for (ServerPlayer p : players) board.addPlayerToTeam(p.getScoreboardName(), team);
        return team;
    }

    // Forge and NeoForge fake players ignore incoming damage. Supply successful block events
    // to the real star ledger; use server time for every cast and cooldown assertion.
    private static void parry(ServerPlayer p, Creeper attacker) {
        var source = p.damageSources().mobAttack(attacker);
        StarEvents.block(new LivingShieldBlockEvent(p, new DamageContainer(source, 3), true));
    }

    private static Creeper prepare(GameTestHelper h, ServerPlayer... players) {
        var attacker = h.spawnWithNoFreeWill(EntityType.CREEPER, 6, 1, 6);
        for (ServerPlayer p : players) {
            dress(p);
            parry(p, attacker);
            h.runAfterDelay(21, () -> parry(p, attacker));
            h.runAfterDelay(42, () -> parry(p, attacker));
        }
        return attacker;
    }

    private static void leave(ServerPlayer player) {
        var logout = new PlayerEvent.PlayerLoggedOutEvent(player);
        GuardEvents.logout(logout);
        StarEvents.leave(logout);
    }

    @GameTest(template = "arena", batch = "armor_guard", timeoutTicks = 90)
    public static void guardSpend(GameTestHelper h) {
        ServerPlayer p = player(h, 12.5, 12.5);
        Creeper attacker = prepare(h, p);
        h.runAfterDelay(22, () -> {
            StarGuard.press(p);
            h.assertTrue(StarCatch.count(p) == 2 && !StarGuard.active(p), "Opened or spent at two stars");
        });
        h.runAfterDelay(43, () -> {
            p.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
            StarGuard.press(p);
            h.assertTrue(!StarGuard.active(p) && StarCatch.count(p) == 3, "Spent with three pieces");
            dress(p);
            StarGuard.press(p);
            h.assertTrue(StarGuard.active(p) && StarCatch.count(p) == 0, "Three stars not spent exactly once");
        });
        h.runAfterDelay(64, () -> {
            parry(p, attacker);
            h.assertTrue(StarCatch.count(p) == 0, "Gained a star during guard");
            leave(p);
            h.assertTrue(!StarGuard.active(p) && StarGuard.absorb(p, 1) == 1, "Logout retained guard");
            h.succeed();
        });
    }

    @GameTest(template = "arena", batch = "armor_guard", timeoutTicks = 580)
    public static void guardClock(GameTestHelper h) {
        ServerPlayer p = player(h, 12.5, 12.5), stranger = player(h, 13, 12.5);
        Creeper attacker = prepare(h, p);
        h.runAfterDelay(43, () -> {
            StarGuard.press(p, List.of(stranger));
            h.assertTrue(StarGuard.active(p) && StarGuard.absorb(stranger, 1) == 1, "Solo ward escaped");
            h.assertTrue(StarGuard.absorb(p, 10) == 4 && StarGuard.active(p), "Breaking shield closed wings");
        });
        h.runAfterDelay(50, () -> {
            StarGuard.press(p);
            h.assertTrue(StarGuard.active(p), "Early release before tick 8");
        });
        h.runAfterDelay(51, () -> {
            StarGuard.press(p);
            h.assertFalse(StarGuard.active(p), "No release at tick 8");
            leave(p);
            p.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
            dress(p);
        });
        h.runAfterDelay(480, () -> parry(p, attacker));
        h.runAfterDelay(501, () -> parry(p, attacker));
        h.runAfterDelay(522, () -> parry(p, attacker));
        h.runAfterDelay(542, () -> {
            StarGuard.press(p);
            h.assertTrue(!StarGuard.active(p) && StarCatch.count(p) == 3, "Spent on tick 499");
        });
        h.runAfterDelay(543, () -> {
            StarGuard.press(p);
            h.assertTrue(StarGuard.active(p) && StarCatch.count(p) == 0, "Cooldown missed tick 500");
            leave(p);
            h.succeed();
        });
    }

    @GameTest(template = "arena", batch = "armor_guard")
    public static void guardNearestVisible(GameTestHelper h) {
        ServerPlayer a = player(h, 12.5, 12.5), close = player(h, 13.5, 12.5),
                second = player(h, 12.5, 14), third = player(h, 10.5, 12.5),
                fourth = player(h, 12.5, 15), hidden = player(h, 12.5, 10.6),
                other = player(h, 13, 12.5);
        prepare(h, a);
        h.setBlock(12, 2, 11, Blocks.STONE);
        h.runAfterDelay(43, () -> {
            var group = team(h, a, close, second, third, fourth, hidden);
            try {
                StarGuard.press(a, List.of(other, a, hidden, fourth, third, second, close));
                for (var ally : List.of(close, second, third)) {
                    h.assertTrue(StarGuard.absorb(ally, 2.5f) == 0, "Nearest visible ally missed");
                }
                for (var missed : List.of(other, hidden, fourth)) {
                    h.assertTrue(StarGuard.absorb(missed, 1) == 1, "Invalid recipient");
                }
                close.setPos(close.position().add(15, 0, 0));
                h.assertTrue(StarGuard.absorb(close, 5) == 1.5f, "Shield followed the area or lost precision");
                leave(second);
                h.assertTrue(StarGuard.absorb(second, 2) == 2 && StarGuard.absorb(third, 4) == .5f,
                        "Leaving removed another ally's shield");
            } finally {
                leave(a);
                h.getLevel().getScoreboard().removePlayerTeam(group);
            }
            h.succeed();
        });
    }

    @GameTest(template = "arena", batch = "armor_guard")
    public static void guardOwnership(GameTestHelper h) {
        ServerPlayer a = player(h, 12.5, 12.5), b = player(h, 13.5, 12.5),
                c = player(h, 12.5, 13.5), d = player(h, 11.5, 12.5);
        var group = team(h, a, b, c, d);
        var players = List.of(a, b, c, d);
        prepare(h, a, b, c);
        h.runAfterDelay(43, () -> {
            StarGuard.press(a, players);
            StarGuard.absorb(a, 5);
            StarGuard.press(b, players);
        });
        h.runAfterDelay(51, () -> {
            // Only a's damaged ward was replaced. Equal wards still belong to a.
            StarGuard.press(a);
            h.assertTrue(StarGuard.absorb(a, 5) == 0 && StarGuard.absorb(d, 1) == 1,
                    "Strength or equal-deadline ownership was lost");
            h.assertTrue(StarGuard.active(b), "Withdrawing a's ward closed b's wings");
            StarGuard.press(c, players);
            b.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
            StarGuard.equipment(b);
            h.assertTrue(!StarGuard.active(b) && StarGuard.absorb(b, 5) == 0, "Unequip stole c's shield");
            leave(c);
            h.assertTrue(StarGuard.absorb(a, 1) == 1 && StarGuard.absorb(b, 1) == 1, "Orphan after logout");
            players.forEach(GuardGameTests::leave);
            h.getLevel().getScoreboard().removePlayerTeam(group);
            h.succeed();
        });
    }

    @GameTest(template = "arena", batch = "armor_guard")
    public static void guardLaterExpiry(GameTestHelper h) {
        ServerPlayer a = player(h, 12.5, 12.5), b = player(h, 13.5, 12.5), c = player(h, 12.5, 16.5);
        var group = team(h, a, b, c);
        prepare(h, a, b);
        h.runAfterDelay(43, () -> StarGuard.press(a, List.of(b, c)));
        h.runAfterDelay(44, () -> {
            StarGuard.press(b, List.of(a, c));
            leave(b);
            h.assertTrue(StarGuard.absorb(a, 1) == 1 && StarGuard.active(a), "Earlier ward revived");
            h.assertTrue(StarGuard.absorb(c, 7) == 1, "4-block inclusive boundary failed");
            leave(a);
            h.getLevel().getScoreboard().removePlayerTeam(group);
            h.succeed();
        });
    }

    @GameTest(template = "arena", batch = "armor_guard", timeoutTicks = 130)
    public static void guardInterruptions(GameTestHelper h) {
        ServerPlayer stripped = player(h, 12.5, 12.5), dying = player(h, 12.5, 12.5),
                moving = player(h, 12.5, 12.5), leaving = player(h, 12.5, 12.5);
        var all = List.of(stripped, dying, moving, leaving);
        prepare(h, stripped, dying, moving, leaving);
        var target = h.spawnWithNoFreeWill(EntityType.CREEPER, 12, 1, 17);
        target.setPos(stripped.position().add(0, 0, 5));
        h.runAfterDelay(43, () -> {
            all.forEach(StarGuard::press);
            h.assertTrue(all.stream().allMatch(StarGuard::active), "Failed to start concurrent casts");
        });
        h.runAfterDelay(51, () -> {
            stripped.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
            StarGuard.press(stripped);
            GuardEvents.death(new LivingDeathEvent(dying, dying.damageSources().genericKill()));
            GuardEvents.dimension(new PlayerEvent.PlayerChangedDimensionEvent(moving, Level.OVERWORLD, Level.NETHER));
            StarGuard.press(leaving);
            h.assertTrue(all.stream().noneMatch(StarGuard::active), "Stale cast on interrupt");
            for (var player : all) h.assertTrue(StarGuard.absorb(player, 1) == 1, "Stale ward on interrupt");
        });
        h.runAfterDelay(54, () -> leave(leaving));
        h.runAfterDelay(114, () -> {
            h.assertTrue(target.getHealth() == 20, "Orphaned projectile dealt delayed damage");
            all.forEach(GuardGameTests::leave);
            h.succeed();
        });
    }

    @GameTest(template = "arena", batch = "armor_guard", timeoutTicks = 130)
    public static void guardScheduledFlight(GameTestHelper h) {
        ServerPlayer a = player(h, 12.5, 12.5);
        prepare(h, a);
        var mob = h.spawnWithNoFreeWill(EntityType.CREEPER, 12, 1, 20);
        mob.setPos(a.position().add(0, 0, 8));
        h.runAfterDelay(43, () -> StarGuard.press(a));
        h.runAfterDelay(102, () -> h.assertTrue(StarGuard.active(a), "Wings ended before three seconds"));
        h.runAfterDelay(104, () -> h.assertTrue(!StarGuard.active(a) && StarGuard.absorb(a, 1) == 1,
                "Automatic release kept a ward"));
        h.runAfterDelay(112, () -> h.assertTrue(mob.getHealth() == 20, "Lance hit too soon"));
        h.runAfterDelay(114, () -> {
            h.assertTrue(mob.getHealth() == 12, "No automatic 10-step flight");
            leave(a);
            h.succeed();
        });
    }
}
