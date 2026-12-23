package dev.twf.finalboss.weapon.greatsword;

import dev.twf.finalboss.combat.WeaponCombat;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = HoofGreatswordItem.MOD_ID)
public final class HoofCombat {
    private record Cast(HoofGreatswordItem item, HoofRun run) {}
    private static final Map<UUID, Cast> ACTIVE = new HashMap<>();

    private HoofCombat() {}

    static void toggle(ServerPlayer player, HoofGreatswordItem sword) {
        Cast cast = ACTIVE.get(player.getUUID());
        if (cast != null) {
            if (cast.run.recording()) record(player, cast, true);
            return;
        }
        if (!HoofCollision.grounded(player)) {
            message(player, "ground");
            return;
        }

        HoofRun run = new HoofRun(player.position(), player.level().getGameTime());
        ACTIVE.put(player.getUUID(), new Cast(sword, run));
        HoofSync.send(player, HoofSync.Kind.START, run.route.snapshot());
        sound(player, player.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.8F, 0.65F);
        progress(player, run.route);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        Cast cast = ACTIVE.get(player.getUUID());
        if (cast == null) return;
        if (!player.isAlive() || player.isRemoved() || player.isSpectator() || player.isChangingDimension()) {
            clear(player);
        } else if (cast.run.recording()) {
            record(player, cast, false);
        } else {
            ride(player, cast.run);
        }
    }

    private static void record(ServerPlayer player, Cast cast, boolean manual) {
        HoofRun run = cast.run;
        HoofRoute route = run.route;
        long now = player.level().getGameTime();
        Vec3 pos = player.position();
        if (!route.continuous(pos) || !HoofCollision.passable(player.serverLevel(), route.last(), pos)) {
            cancel(player, cast, "interrupted");
            return;
        }
        // Never connect two distant landings across an airborne or mounted interval.
        boolean grounded = HoofCollision.grounded(player);
        int before = HoofRoute.marks(route.length());
        if (grounded && route.append(pos)) {
            HoofSync.send(player, HoofSync.Kind.POINT, List.of(route.last()));
            int marks = HoofRoute.marks(route.length());
            if (marks > before) {
                sound(player, pos, SoundEvents.AMETHYST_BLOCK_CHIME, 1F, 0.75F + 0.23F * marks);
            }
            if (marks > before || now % 4 == 0) progress(player, route);
        }

        if (!grounded || manual || run.full(now)) {
            int cooldown = run.seal(now);
            if (cooldown == HoofRun.RETRY_TICKS) {
                cancel(player, cast, "short");
                return;
            }
            player.getCooldowns().addCooldown(cast.item, cooldown);
            HoofSync.send(player, HoofSync.Kind.SEAL, List.of(route.last()));
            sound(player, route.last(), SoundEvents.HORSE_ARMOR, 0.85F, 0.85F);
            message(player, "sealed", HoofRoute.marks(route.length()), route.damage());
        }
    }

    private static void ride(ServerPlayer player, HoofRun run) {
        ServerLevel level = player.serverLevel();
        HoofRun.Step step = run.advance(level.getGameTime(), (from, to) -> {
            if (!HoofCollision.passable(level, from, to)) return false;
            sweep(player, run, from, to);
            return true;
        });
        if (step == HoofRun.Step.WAITING) return;
        Vec3 p = run.position();
        if (step == HoofRun.Step.BLOCKED || step == HoofRun.Step.ARRIVED) {
            boolean blocked = step == HoofRun.Step.BLOCKED;
            sound(player, p, blocked ? SoundEvents.CHAIN_BREAK : SoundEvents.HORSE_LAND, 0.85F, 1.1F);
            ACTIVE.remove(player.getUUID());
            HoofSync.send(player, blocked ? HoofSync.Kind.BLOCK : HoofSync.Kind.FINISH, List.of(p));
            return;
        }
        if (step == HoofRun.Step.LAUNCH) {
            HoofSync.send(player, HoofSync.Kind.RIDE, run.route.snapshot());
            sound(player, p, SoundEvents.HORSE_JUMP, 0.8F, 0.85F);
        }
        for (int mark; (mark = run.pollMark()) != 0;) launchFork(player, run, mark);
        run.blades.removeIf(blade -> advanceBlade(player, run, blade));
        if (level.getGameTime() % 3 == 0) {
            sound(player, p, SoundEvents.HORSE_GALLOP, 0.8F, level.getGameTime() % 2 == 0 ? 1F : 1.23F);
        }
    }

    private static void launchFork(ServerPlayer owner, HoofRun run, int mark) {
        ServerLevel level = owner.serverLevel();
        double distance = mark * 4.0;
        Vec3 origin = run.route.at(distance).add(0, HoofBlade.HEIGHT, 0);
        Vec3 heading = run.route.homeward(distance);
        int id = (mark - 1) * 2;
        Vec3 left = HoofCollision.bladeLimit(level, origin, origin.add(HoofBlade.branch(heading, -1).scale(HoofBlade.RANGE)));
        Vec3 right = HoofCollision.bladeLimit(level, origin, origin.add(HoofBlade.branch(heading, 1).scale(HoofBlade.RANGE)));
        long now = level.getGameTime();
        run.blades.add(new HoofBlade(id, now, origin, left));
        run.blades.add(new HoofBlade(id + 1, now, origin, right));
        HoofSync.send(owner, HoofSync.Kind.FORK, id, List.of(origin, left, right));
        sound(owner, origin, SoundEvents.HORSE_STEP_WOOD, 0.85F, 0.85F + mark * 0.1F);
        sound(owner, origin, SoundEvents.PLAYER_ATTACK_SWEEP, 0.55F, 1.42F);
    }

    private static boolean advanceBlade(ServerPlayer owner, HoofRun run, HoofBlade blade) {
        ServerLevel level = owner.serverLevel();
        long age = level.getGameTime() - blade.launch();
        if (age <= 0) return blade.duration() <= 0;
        Vec3 from = blade.at(age - 1);
        Vec3 next = blade.at(age);
        // Doors and pistons can change between the launch snapshot and the next sweep.
        Vec3 end = HoofCollision.bladeLimit(level, from, next);
        boolean blocked = end.distanceToSqr(next) > 1e-10;
        if (blocked && from.distanceToSqr(end) < 1e-10) {
            HoofSync.send(owner, HoofSync.Kind.BLOCK, blade.id(), List.of(from));
            return true;
        }
        AABB swept = new AABB(from, end).inflate(HoofBlade.RADIUS, HoofBlade.HALF_HEIGHT, HoofBlade.RADIUS);
        LivingEntity first = null;
        Vec3 hit = end;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, swept)) {
            AABB body = target.getBoundingBox();
            Vec3 contact = HoofBlade.contact(body, from, end);
            if (contact == null || contact.distanceToSqr(from) > hit.distanceToSqr(from)
                    || !WeaponCombat.canHit(owner, target) || run.claimed(WeaponCombat.hitId(target))
                    || run.route.inLane(target.position(), body)
                    || !HoofCollision.bladeVisible(level, contact, body)) continue;
            hit = contact;
            first = target;
        }
        if (first != null && run.claim(WeaponCombat.hitId(first))) {
            boolean dealt = WeaponCombat.hurt(owner, first, HoofBlade.DAMAGE);
            HoofSync.send(owner, dealt ? HoofSync.Kind.HIT : HoofSync.Kind.BLOCK, blade.id(), List.of(hit));
            if (dealt) sound(owner, hit, SoundEvents.AMETHYST_BLOCK_HIT, 0.64F, 1.45F);
            return true;
        }
        if (blocked) HoofSync.send(owner, HoofSync.Kind.BLOCK, blade.id(), List.of(end));
        return blocked || age >= blade.duration();
    }

    private static void sweep(ServerPlayer owner, HoofRun run, Vec3 from, Vec3 to) {
        ServerLevel level = owner.serverLevel();
        AABB area = new AABB(from, to).inflate(1.001, 0.01, 1.001).expandTowards(0, 1.8, 0);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area)) {
            UUID id = WeaponCombat.hitId(target);
            if (run.claimed(id)) continue;
            Vec3 point = HoofRoute.closest(from, to, target.position());
            AABB bounds = target.getBoundingBox();
            if (!HoofCollision.inReach(point, target.position(), bounds)
                    || !WeaponCombat.canHit(owner, target)
                    || !HoofCollision.visible(level, point, target.position(), bounds)
                    || !run.claim(id)) continue;
            if (WeaponCombat.hurt(owner, target, run.route.damage())) {
                HoofSync.send(owner, HoofSync.Kind.HIT, List.of(target.position().add(0, 0.68, 0)));
                sound(owner, target.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.6F, 0.95F);
            }
        }
    }

    private static void sound(ServerPlayer owner, Vec3 pos, SoundEvent sound, float volume, float pitch) {
        owner.serverLevel().playSound(null, pos.x, pos.y, pos.z, sound, SoundSource.PLAYERS, volume, pitch);
    }

    private static void message(ServerPlayer owner, String key, Object... args) {
        owner.displayClientMessage(Component.translatable(HoofGreatswordItem.KEY + key, args)
                .withStyle(ChatFormatting.GOLD), true);
    }

    private static void progress(ServerPlayer owner, HoofRoute route) {
        int tenths = (int) Math.floor(route.length() * 10 + 1e-6);
        message(owner, "progress", HoofRoute.marks(route.length()), tenths / 10 + "." + tenths % 10);
    }

    private static void cancel(ServerPlayer player, Cast cast, String key) {
        player.getCooldowns().addCooldown(cast.item, HoofRun.RETRY_TICKS);
        sound(player, player.position(), SoundEvents.ARMOR_EQUIP_NETHERITE, 0.7F, 0.8F);
        message(player, key);
        clear(player);
    }

    private static void clear(ServerPlayer player) {
        if (ACTIVE.remove(player.getUUID()) != null) HoofSync.send(player, HoofSync.Kind.CLEAR, List.of());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void teleport(EntityTeleportEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Cast cast = ACTIVE.get(player.getUUID());
            if (cast != null && cast.run.recording()) cancel(player, cast, "interrupted");
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) clear(player);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) clear(player);
    }

    @SubscribeEvent
    public static void changeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) clear(player);
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        ACTIVE.clear();
    }
}
