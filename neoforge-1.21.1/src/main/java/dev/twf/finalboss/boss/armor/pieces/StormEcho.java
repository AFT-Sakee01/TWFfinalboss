package dev.twf.finalboss.boss.armor.pieces;

import dev.twf.finalboss.boss.GarrisonMob;
import dev.twf.finalboss.boss.armor.ArmorSignal;
import dev.twf.finalboss.combat.WeaponCombat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.PatrollingMonster;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A detached, invisible AI target. Never inserted into a level, so it cannot intercept
 * a projectile, collide, be saved, drop loot or count as a hit on a combat objective. */
public final class StormEcho {
    static final int DURATION = 24;
    private static final Set<String> SOLDIERS = Set.of("cracked_halberdier", "briar_hound",
            "bell_beetle", "starfeather_raven", "lantern_moth");
    private static final Set<String> MELEE = Set.of("zombie", "zombie_villager", "husk", "drowned",
            "zombified_piglin", "spider", "cave_spider", "endermite", "silverfish", "vindicator",
            "slime", "magma_cube", "wither_skeleton", "enderman", "vex");
    private static final Set<String> FOREST_MELEE = Set.of("redcap", "kobold", "swarm_spider",
            "hedge_spider", "towerwood_borer", "tower_broodling", "mist_wolf", "hostile_wolf",
            "helmet_crab", "snow_guardian", "minotaur", "maze_slime", "wraith");

    private final ServerPlayer owner;
    private final Image image;
    private final Vec3 origin;
    private final Vec3 stride;
    private final List<Mob> chasing = new ArrayList<>(3);
    private final long end;

    private static final class Image extends ArmorStand {
        Image(ServerPlayer p, Vec3 pos) {
            super(p.level(), pos.x, pos.y, pos.z);
            setInvisible(true);
            setSilent(true);
        }
    }

    static boolean ordinary(ServerPlayer p, Mob mob) {
        if (mob instanceof WeaponCombat.EncounterTarget || !WeaponCombat.canHit(p, mob)
                || mob instanceof PatrollingMonster patrol && patrol.isPatrolLeader()) return false;
        var id = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
        if (mob instanceof GarrisonMob) return SOLDIERS.contains(id.getPath());
        if (mob.getMaxHealth() > 64 || mob.getType() == EntityType.EVOKER
                || mob.getType() == EntityType.ILLUSIONER) return false;
        return (id.getNamespace().equals("minecraft") || id.getNamespace().equals("twilightforest"))
                && mob.getType().builtInRegistryHolder().tags().noneMatch(tag ->
                    tag.location().getPath().equals("bosses") || tag.location().getPath().equals("elites"));
    }

    private static boolean melee(ServerPlayer p, Mob m) {
        if (m.getTarget() != p || !ordinary(p, m)) return false;
        if (m instanceof GarrisonMob g) return g.canChaseStormEcho();
        if (m.getMainHandItem().getItem() instanceof ProjectileWeaponItem || m.isHolding(Items.TRIDENT)) return false;
        var id = BuiltInRegistries.ENTITY_TYPE.getKey(m.getType());
        return (id.getNamespace().equals("minecraft") ? MELEE : FOREST_MELEE).contains(id.getPath());
    }

    static boolean clearPath(ServerPlayer p, Footwork.Heading turn) {
        Vec3 start = turn.corner(), end = start.add(turn.direction().scale(.5));
        AABB sweep = new AABB(start, end).inflate(.25, 0, .25).expandTowards(0, 1.975, 0);
        return !p.level().getBlockCollisions(p, sweep).iterator().hasNext();
    }

    StormEcho(ServerPlayer p, Footwork.Heading turn, long now) {
        owner = p;
        end = now + DURATION;
        origin = turn.corner();
        stride = turn.direction().scale(.5);
        image = new Image(p, origin);
        var near = p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(5),
                m -> m.distanceToSqr(p) <= 25 && melee(p, m) && m.hasLineOfSight(image));
        near.sort(Comparator.comparingDouble((Mob m) -> m.distanceToSqr(p)).thenComparingInt(Mob::getId));
        for (Mob m : near) {
            if (chasing.size() == 3) break;
            m.setTarget(image);
            if (m.getTarget() == image) {
                m.getNavigation().stop();
                chasing.add(m);
            }
        }
        ArmorSignal.emit(p, "echo", turn.corner(), turn.direction(), DURATION, 0);
    }

    /** Garrison attacks use player-only scripts. Only idle melee pursuit can enter here. */
    public static boolean pursue(GarrisonMob mob) {
        if (!(mob.getTarget() instanceof Image target) || !target.isAlive()) return false;
        mob.getLookControl().setLookAt(target, 40, 35);
        if (mob.distanceToSqr(target) <= 2.25) {
            mob.getNavigation().stop();
            if (mob.tickCount % 10 == 0) mob.swing(InteractionHand.MAIN_HAND);
        } else if (mob.tickCount % 4 == 0) mob.getNavigation().moveTo(target, 1);
        return true;
    }

    boolean tick(long now) {
        // Match PieceArt's half-step, including the seven-tick ease in/out.
        double t = Math.min(1, Math.max(0, (now - end + DURATION) / 7.0));
        image.setPos(origin.add(stride.scale(t * t * (3 - 2 * t))));
        if (now >= end || owner.level() != image.level()
                || image.level().getBlockCollisions(image, image.getBoundingBox()).iterator().hasNext()) {
            finish();
            return false;
        }
        chasing.removeIf(m -> {
            if (m.getTarget() != image) return true;
            if (m.isAlive() && m.level() == image.level() && m.hasLineOfSight(image)) return false;
            release(m);
            return true;
        });
        return true;
    }

    private void release(Mob m) {
        if (m.getTarget() != image) return;
        m.getNavigation().stop();
        m.setTarget(m.level() == owner.level() && owner.isAlive() && !owner.isRemoved()
                && m.isAlive() && !m.isAlliedTo(owner) && m.canAttack(owner) && m.hasLineOfSight(owner)
                ? owner : null);
    }

    void finish() {
        chasing.forEach(this::release);
        chasing.clear();
        image.discard();
        if (owner.level() == image.level() && owner.level().getGameTime() < end && !owner.isRemoved())
            ArmorSignal.emit(owner, "echo", image.position(), Vec3.ZERO, 0, 0);
    }
}
