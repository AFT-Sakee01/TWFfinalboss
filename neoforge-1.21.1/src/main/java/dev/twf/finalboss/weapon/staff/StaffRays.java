package dev.twf.finalboss.weapon.staff;

import dev.twf.finalboss.combat.WeaponCombat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Only the server selects targets and calculates damage. */
final class StaffRays extends StaffTrace {
    private static final double PLACEMENT_RANGE = 12;
    private static final double MOON_HEIGHT = 1.15;
    private final ServerPlayer owner;

    StaffRays(ServerPlayer owner) {
        super(owner);
        this.owner = owner;
    }

    Vec3 placement() {
        Stop floor = trace(eye, eye.add(look.scale(PLACEMENT_RANGE + 1.0e-6)));
        if (!floor.ground() || eye.distanceTo(floor.point()) > PLACEMENT_RANGE + 1.0e-7) return null;
        Vec3 moon = floor.point().add(0, MOON_HEIGHT, 0);
        if (level.isOutsideBuildHeight(BlockPos.containing(moon))
                || trace(floor.point().add(0, 0.001, 0), moon.add(0, 0.32, 0)).blocked()
                || trace(eye, moon).blocked()) return null;
        return moon;
    }

    record Pick(Vec3 point, LivingEntity enemy, boolean ground, boolean blocked) {}

    Pick pick() {
        Stop block = trace(eye, eye.add(look.scale(StaffBeam.RANGE + 1.0e-6)));
        Vec3 end = block.point();
        LivingEntity nearest = null;
        Vec3 point = block.blocked() ? end : eye.add(look.scale(StaffBeam.RANGE));
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class,
                new AABB(eye, end).inflate(0.001), entity -> WeaponCombat.canHit(owner, entity))) {
            AABB box = target.getBoundingBox();
            Vec3 hit = box.contains(eye) ? eye : box.clip(eye, end).orElse(null);
            if (hit != null && eye.distanceToSqr(hit) <= eye.distanceToSqr(point)) {
                nearest = target;
                point = hit;
            }
        }
        return new Pick(point, nearest, block.ground(), block.blocked() && nearest == null);
    }

    Focus focus(Vec3 anchor) {
        Pick pick = pick();
        return new Focus(anchor, pick.point, pick.enemy != null || pick.ground);
    }

    StaffBeam.Sight aim(Vec3 anchor, InteractionHand hand) {
        return resolve(focus(anchor), hand);
    }

    Set<UUID> strike(StaffBeam.Sight sight) {
        Map<UUID, Hit> hits = new LinkedHashMap<>();
        collect(hits, sight.sun(), 1);
        collect(hits, sight.moon(), 2);
        // Compute both passes before knockback/death can change the second pass.
        hits.values().forEach(hit -> WeaponCombat.hurt(owner, hit.target, hit.damage()));
        return hits.keySet();
    }

    record Hit(LivingEntity target, int mask) {
        Hit merge(Hit other) {
            return new Hit(target, mask | other.mask);
        }

        float damage() {
            return 14f * Integer.bitCount(mask);
        }
    }

    private void collect(Map<UUID, Hit> hits, StaffBeam beam, int mask) {
        AABB area = new AABB(beam.from(), beam.to()).inflate(StaffBeam.RADIUS + 1.0e-6);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area,
                entity -> WeaponCombat.canHit(owner, entity))) {
            Vec3 contact = beam.contact(target.getBoundingBox());
            if (contact == null) continue;
            // Even a grazing hit needs a clear path from its own emitter.
            Stop stop = trace(beam.from(), contact);
            if (stop.blocked() && stop.point().distanceToSqr(contact) > 1.0e-8) continue;
            hits.merge(WeaponCombat.hitId(target), new Hit(target, mask), Hit::merge);
        }
    }
}
