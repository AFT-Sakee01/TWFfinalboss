package dev.twf.finalboss.boss.armor.guard;

import dev.twf.finalboss.combat.WeaponCombat;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public class SpearGameTests {
    private static final Vec3 FORWARD = new Vec3(0, 0, 1);

    private static Creeper target(GameTestHelper h, Vec3 feet) {
        Creeper mob = h.spawnWithNoFreeWill(EntityType.CREEPER, 12, 1, 12);
        mob.setPos(feet);
        return mob;
    }

    private static void finish(GameTestHelper h, StarSpears flight) {
        for (int i = 1; i <= 10; i++) if (flight.advance()) return;
        h.fail("Flight did not finish after ten steps");
    }

    @GameTest(template = "arena", batch = "armor_guard")
    public static void spearGeometry(GameTestHelper h) {
        for (int i = 0; i < 12; i++) {
            Vec3 a = StarSpears.direction(FORWARD, i);
            Vec3 b = StarSpears.direction(FORWARD, (i + 1) % 12);
            h.assertTrue(Math.abs(a.length() - 1) < 1e-10 && a.y == 0
                    && Math.abs(a.dot(b) - Math.cos(Math.PI / 6)) < 1e-10
                    && a.cross(b).y < 0, "Wrong flight basis");
        }
        Vec3 start = new Vec3(0, 0, 0);
        AABB body = new AABB(-.1, -.1, .6, .1, .1, .65);
        h.assertTrue(Math.abs(StarSpears.contact(body, start, FORWARD) - .35) < 1e-8, "Thin face missed");
        h.assertTrue(StarSpears.contact(body, new Vec3(0, 0, .6), FORWARD) == 0, "Start inside missed");
        h.assertTrue(Math.abs(StarSpears.contact(body, new Vec3(.25, 0, 0), FORWARD) - .4) < 1e-8,
                "Rounded edge intersection");
        h.assertTrue(Double.isInfinite(StarSpears.contact(body, new Vec3(.3, .3, 0), FORWARD)),
                "Outside radius at corner");
        h.assertTrue(Double.isInfinite(StarSpears.contact(body, new Vec3(0, .351, 0), FORWARD)),
                "Outside vertical radius");
        h.succeed();
    }

    @GameTest(template = "arena", batch = "armor_guard")
    public static void spearPointBlank(GameTestHelper h) {
        ServerPlayer owner = GuardGameTests.player(h, 12.5, 12.5);
        Creeper touching = target(h, owner.position()), behind = target(h, owner.position().add(0, 0, 3));
        StarSpears flight = new StarSpears(owner, 1);
        h.assertTrue(flight.advance() && touching.getHealth() == 12, "Twelve contacts must resolve once");
        h.assertTrue(WeaponCombat.isSkillDamage(touching.getLastDamageSource()), "Ordinary hit could ring bell");
        h.assertTrue(Math.abs(touching.getDeltaMovement().horizontalDistance() - .22) < 1e-5, "Wrong impulse");
        touching.setHealth(1);
        finish(h, new StarSpears(owner, 2));
        h.assertTrue(!touching.isAlive() && behind.getHealth() == 20, "Kill let same-tick lanes pierce");
        h.succeed();
    }

    @GameTest(template = "arena", batch = "armor_guard")
    public static void spearTravel(GameTestHelper h) {
        ServerPlayer owner = GuardGameTests.player(h, 12.5, 12.5);
        owner.setXRot(90);
        Vec3 start = owner.position();
        Creeper far = target(h, start.add(0, 0, 8));
        Creeper beyond = target(h, start.add(8.6, 0, 0));
        StarSpears flight = new StarSpears(owner, 3);
        owner.setPos(start.add(2, 0, 10));
        for (int i = 0; i < 9; i++) h.assertFalse(flight.advance(), "Stopped early");
        h.assertTrue(far.getHealth() == 20, "Early damage");
        h.assertTrue(flight.advance() && far.getHealth() == 12 && beyond.getHealth() == 20, "Range or clock");
        h.assertTrue(Math.abs(far.getDeltaMovement().z - .22) < 1e-5, "Push followed caster");
        h.succeed();
    }

    @GameTest(template = "arena", batch = "armor_guard")
    public static void spearDynamicWall(GameTestHelper h) {
        ServerPlayer owner = GuardGameTests.player(h, 12.5, 12.5);
        var blocked = target(h, owner.position().add(0, 0, 4));
        var near = target(h, owner.position().add(2, 0, 0));
        var far = target(h, owner.position().add(4, 0, 0));
        var edge = target(h, owner.position().add(-4, 0, 0));
        StarSpears flight = new StarSpears(owner, 4);
        flight.advance();
        h.setBlock(12, 1, 15, Blocks.STONE);
        // A slab top .40 below waist height must not act as a full cube.
        h.setBlock(10, 1, 12, Blocks.STONE_SLAB);
        finish(h, flight);
        h.assertTrue(blocked.getHealth() == 20 && edge.getHealth() == 12, "Wrong collision shape or stale wall");
        h.assertTrue(near.getHealth() == 12 && far.getHealth() == 20, "First enemy did not stop a spear");
        h.succeed();
    }

    @GameTest(template = "arena", batch = "armor_guard")
    public static void spearCap(GameTestHelper h) {
        ServerPlayer owner = GuardGameTests.player(h, 12.5, 12.5);
        List<Creeper> ring = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            ring.add(target(h, owner.position().add(StarSpears.direction(FORWARD, i).scale(4))));
        }
        finish(h, new StarSpears(owner, 5));
        h.assertTrue(ring.stream().filter(e -> e.getHealth() == 12).count() == 6
                && ring.stream().filter(e -> e.getHealth() == 20).count() == 6, "Six-target budget");
        h.succeed();
    }

    private static final class Body extends Creeper implements WeaponCombat.EncounterTarget {
        private final UUID shared;
        private final boolean allowed;

        Body(GameTestHelper h, UUID shared, boolean allowed, Vec3 feet) {
            super(EntityType.CREEPER, h.getLevel());
            this.shared = shared;
            this.allowed = allowed;
            setNoAi(true);
            setPos(feet);
            h.getLevel().addFreshEntity(this);
        }

        @Override public boolean allowsDamage(ServerPlayer player) { return allowed; }
        @Override public float adjustSkillDamage(ServerPlayer player, float amount) { return amount; }
        @Override public UUID sharedHitId() { return shared; }
    }

    @GameTest(template = "arena", batch = "armor_guard")
    public static void spearSharedHealth(GameTestHelper h) {
        ServerPlayer owner = GuardGameTests.player(h, 12.5, 12.5);
        UUID shared = UUID.randomUUID();
        var front = new Body(h, shared, true, owner.position().add(0, 0, 2));
        var side = new Body(h, shared, true, owner.position().add(4, 0, 0));
        var immune = new Body(h, UUID.randomUUID(), false, owner.position().add(-2, 0, 0));
        var behind = target(h, owner.position().add(-4, 0, 0));
        var shielded = target(h, owner.position().add(6, 0, 0));
        finish(h, new StarSpears(owner, 6));
        h.assertTrue(front.getHealth() == 12 && side.getHealth() == 20 && shielded.getHealth() == 20,
                "Duplicate hit or piercing shared body");
        h.assertTrue(immune.getHealth() == 20 && behind.getHealth() == 12, "Target permission failed");
        h.succeed();
    }
}
