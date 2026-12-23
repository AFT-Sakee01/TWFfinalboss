package dev.twf.finalboss.weapon.crossbow;

import dev.twf.finalboss.combat.WeaponCombat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "twffinalboss")
public final class StormVolley {
    private static final Map<UUID, StormVolley> ACTIVE = new HashMap<>();

    private final ServerPlayer owner;
    private final ServerLevel level;
    private final Item weapon;
    private final UUID session = UUID.randomUUID();
    private final StormTiming clock = new StormTiming();
    private final List<Vec3> pins = new ArrayList<>(3);
    private final List<Tail> tails = new ArrayList<>(3);
    private StormBolt bolt;
    private StormBarrage barrage;
    private StormPattern previous;
    private Vec3 focus;
    private long lastSync;
    private boolean spent;

    private StormVolley(ServerPlayer owner, Item weapon) {
        this.owner = owner;
        this.level = owner.serverLevel();
        this.weapon = weapon;
        this.focus = owner.position();
    }

    static boolean fire(ServerPlayer owner, Item weapon, InteractionHand hand) {
        StormVolley volley = ACTIVE.computeIfAbsent(owner.getUUID(), id -> new StormVolley(owner, weapon));
        long now = owner.serverLevel().getGameTime();
        if (!volley.valid() || volley.bolt != null || !volley.clock.canShoot(now)) return false;
        var bolt = new StormBolt(owner, hand);
        volley.bolt = bolt;
        StormNetwork.send(volley.level, volley.session, bolt.path.from(), StormNetwork.Event.FIRE,
                0, List.of(bolt.path.from(), bolt.path.to(), bolt.muzzle));
        owner.getCooldowns().addCooldown(weapon, volley.clock.shoot(now));
        return true;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && !ACTIVE.isEmpty()) {
            for (StormVolley volley : List.copyOf(ACTIVE.values())) volley.update();
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        clean(event);
    }

    @SubscribeEvent
    public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        clean(event);
    }

    private static void clean(PlayerEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            StormVolley volley = ACTIVE.get(player.getUUID());
            if (volley != null) volley.close();
        }
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        for (StormVolley volley : List.copyOf(ACTIVE.values())) volley.close();
    }

    private boolean valid() {
        return owner.isAlive() && !owner.isRemoved() && !owner.isSpectator() && owner.level() == level
                && ACTIVE.get(owner.getUUID()) == this;
    }

    private void close() {
        StormNetwork.send(level, session, focus, StormNetwork.Event.CLEAR, 0, List.of());
        if (bolt != null && bolt.path.from().distanceToSqr(focus) > 1)
            StormNetwork.send(level, session, bolt.path.from(), StormNetwork.Event.CLEAR, 0, List.of());
        bolt = null;
        barrage = null;
        finishCage();
        ACTIVE.remove(owner.getUUID(), this);
    }

    private void finishCage() {
        // A two-pin timeout can be struck while the third bolt is still flying.
        // Keep that bolt alive for direct damage only, without extending the placement window.
        spent = true;
        for (Tail tail : tails) tail.discard();
        tails.clear();
    }

    private void update() {
        if (!valid()) {
            close();
            return;
        }
        long now = level.getGameTime();
        boolean landed = bolt != null && bolt.advance(level, owner);
        if (landed) {
            StormNetwork.send(level, session, bolt.path.from(), StormNetwork.Event.STOP,
                    bolt.struck ? 1 : 0, List.of(bolt.stop));
        }
        if (spent) {
            if (landed) bolt = null;
            if (barrage != null && barrage.advance(level, owner, session, now)) barrage = null;
            if (bolt == null && barrage == null) ACTIVE.remove(owner.getUUID(), this);
            return;
        }
        if (landed) {
            Vec3 point = bolt.anchor();
            bolt = null;
            // A shot already in flight still deals direct damage after the placement window closes.
            if (!clock.armed() && !clock.expired(now)) {
                clock.landed(now, point != null);
                if (point != null) {
                    pins.add(point);
                    StormEffects.pin(level, point, pins.size());
                }
            }
        }

        if (clock.expired(now) || (!clock.armed() && clock.lastShot() && bolt == null)) {
            if (!clock.lastShot()) {
                owner.getCooldowns().addCooldown(weapon, StormTiming.COOLDOWN);
                owner.displayClientMessage(Component.translatable("item.twffinalboss.storm_crossbow.timeout"), true);
            }
            clock.arm(now);
            StormCage cage = snapshot();
            if (cage.edges.isEmpty()) {
                sync(new StormPattern(List.of(), 0), StormNetwork.Event.PINS);
                finishCage();
                return;
            }
            for (Vec3 point : pins) {
                Tail tail = new Tail(point);
                if (level.addFreshEntity(tail)) tails.add(tail);
            }
            StormEffects.arm(level, cage);
            sync(cage.pattern, StormNetwork.Event.ARM);
        } else if (clock.due(now)) {
            discharge();
        } else if (landed || now % 4 == 0) {
            StormPattern layout = snapshot().pattern;
            // Only send changes, plus a slow refresh for spectators who join during placement.
            if (!layout.equals(previous) || (!pins.isEmpty() && now - lastSync >= 32)) {
                sync(layout, clock.armed() ? StormNetwork.Event.ARM : StormNetwork.Event.PINS);
            }
        }
    }

    private void sync(StormPattern pattern, StormNetwork.Event event) {
        previous = pattern;
        lastSync = level.getGameTime();
        for (int i = 0; i < pattern.pins().size(); i++) {
            if (pattern.linked(i) || pattern.flags() == 0) {
                focus = pattern.pins().get(i);
                break;
            }
        }
        StormNetwork.send(level, session, focus, event, pattern.flags(), pattern.pins());
    }

    private boolean supported(Vec3 pin) {
        Vec3 floor = StormBolt.ground(level, owner, pin);
        return floor != null && floor.distanceToSqr(pin) < 1.0e-6;
    }

    private StormCage snapshot() {
        pins.removeIf(pin -> !supported(pin));
        tails.removeIf(tail -> {
            if (pins.contains(tail.anchor)) return false;
            tail.discard();
            return true;
        });
        return new StormCage(pins, (a, b) -> StormBolt.clear(level, owner, a, b));
    }

    private record Hit(LivingEntity entity, int damage) {}

    private void discharge() {
        if (!valid() || spent || !clock.armed()) return;
        StormCage cage = snapshot();
        finishCage(); // consume before damage events or a second melee packet can re-enter
        if (cage.edges.isEmpty()) {
            sync(new StormPattern(List.of(), 0), StormNetwork.Event.PINS);
            return;
        }
        sync(cage.pattern, StormNetwork.Event.PULSE);
        StormEffects.discharge(level, cage);

        Map<UUID, Hit> hits = new HashMap<>();
        // Only include endpoints of conducting edges. An isolated third pin can be very far away.
        AABB area = new AABB(cage.edges.get(0).from(), cage.edges.get(0).to());
        for (StormCage.Edge edge : cage.edges) area = area.minmax(new AABB(edge.from(), edge.to()));
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area.inflate(0.51, 1.1, 0.51))) {
            if (!WeaponCombat.canHit(owner, target)) continue;
            int damage = cage.damage(target.position());
            if (damage > 0) {
                hits.merge(WeaponCombat.hitId(target), new Hit(target, damage),
                        (a, b) -> a.damage >= b.damage ? a : b);
            }
        }
        barrage = new StormBarrage(cage.pattern, hits.keySet(), level.getGameTime());
        for (Hit hit : hits.values()) {
            if (WeaponCombat.hurt(owner, hit.entity, hit.damage)) StormEffects.shock(level, hit.entity);
        }
    }

    /** A tiny vanilla interaction hitbox. No custom entity type, projectile collision, plate triggers or saves. */
    private final class Tail extends Interaction {
        private final Vec3 anchor;

        Tail(Vec3 anchor) {
            super(EntityType.INTERACTION, StormVolley.this.level);
            this.anchor = anchor;
            CompoundTag shape = new CompoundTag();
            shape.putFloat("width", 0.55f);
            shape.putFloat("height", 0.65f);
            readAdditionalSaveData(shape);
            setPos(anchor);
        }

        @Override
        public boolean shouldBeSaved() {
            return false;
        }

        @Override
        public boolean skipAttackInteraction(Entity attacker) {
            if (attacker instanceof ServerPlayer striker && valid() && striker.isAlive() && !striker.isSpectator()
                    && striker.level() == level() && (striker == owner || owner.isAlliedTo(striker))
                    && striker.canReach(this, 0) && supported(anchor)) {
                Vec3 eye = striker.getEyePosition();
                Vec3 end = eye.add(striker.getLookAngle().scale(striker.getEntityReach()));
                if (getBoundingBox().inflate(0.05).clip(eye, end).isPresent()
                        && StormBolt.clear(StormVolley.this.level, striker, eye, anchor.add(0, 0.4, 0))) {
                    discharge();
                }
            }
            return true;
        }
    }
}
