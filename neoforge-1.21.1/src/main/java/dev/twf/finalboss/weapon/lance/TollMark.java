package dev.twf.finalboss.weapon.lance;

import dev.twf.finalboss.combat.WeaponCombat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid = "twffinalboss")
public final class TollMark {
    // Server thread only. Nothing is written to the item or the pinned mob.
    private static final Map<ServerPlayer, TollMark> ACTIVE = new HashMap<>();
    private final ServerPlayer owner;
    private final ServerLevel level;
    private final Vec3 center;
    private final long placed;
    private final Map<Mob, Vec3> pins = new HashMap<>();
    private final Set<UUID> struck = new HashSet<>();
    private final double[] stops = new double[LanceWave.LANES];
    private int waveHits;
    private boolean landed;
    private Mob thrust;

    private TollMark(ServerPlayer owner) {
        this.owner = owner;
        level = owner.serverLevel();
        center = owner.position();
        placed = level.getGameTime();
    }

    static void place(ServerPlayer owner) {
        cancel(owner);
        TollMark mark = new TollMark(owner);
        ACTIVE.put(owner, mark);
        mark.sync(LanceEffects.Kind.MARK);
        LanceEffects.place(mark.level, mark.center);
    }

    private void sync(LanceEffects.Kind kind) {
        LanceEffects.send(level, owner, placed, center, kind, stops);
    }

    private static void cancel(ServerPlayer owner) {
        TollMark mark = ACTIVE.remove(owner);
        if (mark != null) mark.sync(LanceEffects.Kind.CLEAR);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onAttack(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        TollMark mark = ACTIVE.get(player);
        if (mark == null) return;
        // Match Player.attack's damage scale, before the vanilla attack cooldown resets.
        mark.thrust = event.getTarget() instanceof Mob mob
                && player.getMainHandItem().getItem() instanceof TollLanceItem
                && LanceRules.pinWindow(mark.age(), player.getAttackStrengthScale(0.5F))
                ? mob : null;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent.Pre event) {
        var source = event.getSource();
        if (!(source.getDirectEntity() instanceof ServerPlayer player) || source.getEntity() != player
                || !source.is(DamageTypes.PLAYER_ATTACK) || WeaponCombat.isSkillDamage(source)) return;
        TollMark mark = ACTIVE.get(player);
        if (mark == null || mark.thrust != event.getEntity()) return;
        Mob mob = mark.thrust;
        mark.thrust = null;
        if (event.getNewDamage() > 0 && event.getNewDamage() < mob.getHealth() && mark.canPin(mob)
                && player.canInteractWithEntity(mob, 0) && mark.clearPath(player.getEyePosition(), mob.getEyePosition())
                && mark.damageAt(mob) != 0) {
            mark.pins.put(mob, mob.position());
            mob.setDeltaMovement(Vec3.ZERO);
            mob.hurtMarked = true;
            LanceEffects.pin(mark.level, player, mob, mark.placed);
        }
    }

    private boolean canPin(Mob mob) {
        return !(mob instanceof WeaponCombat.EncounterTarget) && !mob.getType().is(Tags.EntityTypes.BOSSES)
                && !mob.isPassenger() && WeaponCombat.canHit(owner, mob);
    }

    @SubscribeEvent
    public static void onKnockback(LivingKnockBackEvent event) {
        if (event.getEntity().level().isClientSide) return;
        // Both the damage reaction and a sprint/enchantment bonus can apply knockback.
        for (TollMark mark : ACTIVE.values()) {
            if (mark.pins.containsKey(event.getEntity())) {
                event.setCanceled(true);
                return;
            }
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (ACTIVE.isEmpty()) return;
        // Damage callbacks may remove a player while an impact is being resolved.
        for (TollMark mark : List.copyOf(ACTIVE.values())) {
            if (ACTIVE.get(mark.owner) == mark) mark.tick();
        }
    }

    private long age() {
        return level.getGameTime() - placed;
    }

    private void tick() {
        thrust = null;
        if (!owner.isAlive() || owner.isRemoved() || owner.isSpectator() || owner.level() != level
                || !level.isLoaded(BlockPos.containing(center))) {
            cancel(owner);
            return;
        }
        long age = age();
        if (landed) {
            int time = (int) (age - LanceRules.IMPACT);
            if (time > 0 && time <= LanceWave.TICKS) advance(time);
            if (time >= LanceWave.TICKS) ACTIVE.remove(owner, this);
            return;
        }
        // Correct movement after AI and collisions, including the final tick before sampling hits.
        pins.entrySet().removeIf(pin -> !hold(pin.getKey(), pin.getValue()));
        if (age >= LanceRules.IMPACT) {
            pins.clear();
            landed = true;
            impact();
        } else if (age == LanceRules.PIN_START) {
            LanceEffects.toll(level, center);
        }
    }

    private boolean hold(Mob mob, Vec3 anchor) {
        if (!canPin(mob) || !level.isLoaded(BlockPos.containing(anchor))) return false;
        AABB box = mob.getBoundingBox().move(anchor.subtract(mob.position()));
        if (level.getBlockCollisions(mob, box.deflate(1.0E-6)).iterator().hasNext()) return false;
        mob.setDeltaMovement(Vec3.ZERO);
        mob.setPos(anchor);
        return true;
    }

    private void impact() {
        for (int i = 0; i < stops.length; i++) stops[i] = limit(i, 0, LanceWave.RANGE);
        sync(LanceEffects.Kind.IMPACT);
        LanceEffects.impact(level, center);
        Map<UUID, LanceRules.Hit<LivingEntity>> hits = new HashMap<>();
        AABB bounds = new AABB(center, center).inflate(LanceRules.OUTER, LanceRules.STEP + 0.01, LanceRules.OUTER);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, bounds)) {
            if (!WeaponCombat.canHit(owner, target)) continue;
            int amount = damageAt(target);
            if (amount > 0) {
                hits.merge(WeaponCombat.hitId(target), new LanceRules.Hit<>(target, amount), LanceRules.Hit::stronger);
            }
        }
        // All direct contacts reserve their shared ID, including a blocked damage attempt.
        struck.addAll(hits.keySet());
        for (var hit : hits.values()) {
            if (ACTIVE.get(owner) != this) break;
            WeaponCombat.hurt(owner, hit.target(), hit.damage());
        }
    }

    private double limit(int lane, double from, double to) {
        AABB sweep = LanceWave.sweep(center, lane, from, to);
        AABB terrain = sweep.expandTowards(0, -LanceWave.FLOOR - LanceWave.GAP - LanceWave.EPS, 0);
        // BlockCollisions uses getChunkForCollisions (create=false). Missing floor cuts the wave.
        List<AABB> boxes = new ArrayList<>();
        for (var shape : level.getBlockCollisions(null, terrain)) boxes.addAll(shape.toAabbs());
        return LanceWave.limit(center, lane, from, to, boxes);
    }

    private void advance(int time) {
        double from = LanceWave.distance(time - 1);
        double to = LanceWave.distance(time);
        boolean changed = false;
        for (int lane = 0; lane < stops.length; lane++) {
            if (stops[lane] <= from + LanceWave.EPS) continue;
            // Recheck the swept segment for a new wall. At a predicted stop, also
            // check whether a door opened before the blade got there.
            boolean atStop = stops[lane] <= to + LanceWave.EPS;
            double end = limit(lane, from, atStop ? LanceWave.RANGE : to);
            if ((atStop || end < to) && Math.abs(end - stops[lane]) > LanceWave.EPS) {
                stops[lane] = end;
                changed = true;
            }
            double head = Math.min(to, stops[lane]);
            if (head > from && waveHits < LanceWave.MAX_HITS) sweep(lane, from, head);
            if (ACTIVE.get(owner) != this) return;
        }
        if (changed) sync(LanceEffects.Kind.REVISE);
    }

    private void sweep(int lane, double from, double to) {
        Vec3 dir = LanceWave.direction(lane);
        AABB path = LanceWave.sweep(center, lane, from, to);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, path)) {
            if (waveHits >= LanceWave.MAX_HITS || ACTIVE.get(owner) != this) break;
            UUID id = WeaponCombat.hitId(target);
            if (struck.contains(id) || !WeaponCombat.canHit(owner, target)) continue;
            double along = Math.max(from, Math.min(to, target.position().subtract(center).dot(dir)));
            Vec3 contact = center.add(dir.scale(along)).add(0, .46, 0);
            Vec3 body = target.position().add(0, Math.min(.46, target.getBbHeight() * .5), 0);
            if (!clearPath(contact, body)) continue;
            struck.add(id);
            if (WeaponCombat.hurt(owner, target, LanceWave.DAMAGE)) {
                waveHits++;
                LanceEffects.hit(level, contact);
            }
        }
    }

    private int damageAt(LivingEntity target) {
        Vec3 delta = target.position().subtract(center);
        int damage = LanceRules.damageAt(delta.x, delta.y, delta.z);
        if (damage == 0) return 0;
        Vec3 end = target.position().add(0, Math.min(1.0, target.getBbHeight() * 0.5), 0);
        return clearPath(center.add(0, 1.0, 0), end) ? damage : 0;
    }

    private boolean clearPath(Vec3 start, Vec3 end) {
        AABB span = new AABB(start, end).inflate(1.0E-5);
        for (int x = SectionPos.blockToSectionCoord(span.minX); x <= SectionPos.blockToSectionCoord(span.maxX); x++) {
            for (int z = SectionPos.blockToSectionCoord(span.minZ); z <= SectionPos.blockToSectionCoord(span.maxZ); z++) {
                if (!level.getChunkSource().hasChunk(x, z)) return false;
            }
        }
        return level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, owner)).getType() == HitResult.Type.MISS;
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) cancel(player);
    }

    @SubscribeEvent
    public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) cancel(player);
    }

    @SubscribeEvent
    public static void onStop(ServerStoppedEvent event) {
        ACTIVE.clear();
    }
}
