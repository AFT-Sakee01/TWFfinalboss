package dev.twf.finalboss.boss;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.minecraft.core.registries.BuiltInRegistries;

/** No client-provided ray or target. All positions, timestamps and inventory changes are authoritative. */
@EventBusSubscriber(modid = "twffinalboss")
final class EchoThrows {
    static final double DEPTH = 12;
    private record Shot(UUID owner, ItemStack paid, int start, Vec3 eye, Vec3 step, Vec3 shift, Vec3 normal) {}
    private final List<Shot> shots = new ArrayList<>();
    private final Map<UUID,Integer> last = new HashMap<>();

    static boolean trophy(ItemStack stack) {
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return key!=null && key.getNamespace().equals("twilightforest") && key.getPath().endsWith("_trophy");
    }

    private static boolean use(PlayerInteractEvent e) {
        return e.getEntity() instanceof ServerPlayer p && trophy(e.getItemStack()) && EchoCast.attempt(p,e.getHand());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void useItem(PlayerInteractEvent.RightClickItem e) {
        if (use(e)) { e.setCancellationResult(InteractionResult.CONSUME); e.setCanceled(true); }
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void useBlock(PlayerInteractEvent.RightClickBlock e) {
        if (use(e)) { e.setCancellationResult(InteractionResult.CONSUME); e.setCanceled(true); }
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void useEntity(PlayerInteractEvent.EntityInteract e) {
        if (use(e)) { e.setCancellationResult(InteractionResult.CONSUME); e.setCanceled(true); }
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void useEntityPart(PlayerInteractEvent.EntityInteractSpecific e) {
        if (use(e)) { e.setCancellationResult(InteractionResult.CONSUME); e.setCanceled(true); }
    }

    void launch(ServerPlayer player, InteractionHand hand, ApocalypseKnight boss,
                EchoPattern pattern, Vec3 normal, int tick) {
        UUID owner = player.getUUID();
        if (last.getOrDefault(owner,-4)+3>tick) return;
        last.put(owner,tick);
        ItemStack stack = player.getItemInHand(hand);
        boolean practice=boss.range!=null;
        boolean emptyPractice=practice && hand==InteractionHand.MAIN_HAND && stack.isEmpty();
        ResourceLocation expected = ResourceLocation.fromNamespaceAndPath("twilightforest",pattern.trophy);
        if (!emptyPractice && (stack.isEmpty() || !expected.equals(BuiltInRegistries.ITEM.getKey(stack.getItem())))) {
            if(!practice) player.displayClientMessage(Component.literal("§e战利品不匹配，未消耗"),true);
            return;
        }
        Vec3 eye = player.getEyePosition(), target = boss.getBoundingBox().getCenter();
        Vec3 shift = normal==null ? Vec3.ZERO : target.subtract(eye.add(normal.scale(DEPTH)));
        double distance = normal==null ? eye.distanceTo(target) : DEPTH;
        Vec3 step = player.getLookAngle().scale((distance+.15)/10);
        // Rehearse the same trajectory without ever moving a trophy through inventory or saved data.
        shots.add(new Shot(owner,practice?ItemStack.EMPTY:stack.split(1),tick,eye,step,shift,normal));
        if (practice) return;
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
        player.swing(hand,true);
        player.playNotifySound(SoundEvents.TRIDENT_THROW.value(),SoundSource.PLAYERS,.9f,1.14f);
    }

    boolean advance(ApocalypseKnight boss, int tick) {
        ServerLevel level = boss.world();
        var it = shots.iterator();
        while (it.hasNext()) {
            Shot shot = it.next();
            if (boss.range!=null && !boss.arena.slots.containsKey(shot.owner)) {
                it.remove();
                continue;
            }
            int age = tick-shot.start;
            if (age <= 0) continue;
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(shot.owner);
            Vec3 to = shot.eye.add(shot.step.scale(age)), from = to.subtract(shot.step);
            boolean rift = shot.normal!=null, blocked = false;
            // Map the last 30% of a portal throw to the actual tower, never trace across intervening chunks.
            if (rift && age>7) {
                blocked = shot.step.normalize().dot(shot.normal)<.975;
                from = from.add(shot.shift);
                to = to.add(shot.shift);
            }
            if (!blocked && (!rift || age>7)) {
                blocked = !level.hasChunkAt(BlockPos.containing(from)) || !level.hasChunkAt(BlockPos.containing(to));
                if (!blocked) {
                    var wall = level.clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,boss));
                    if (wall.getType()!=HitResult.Type.MISS) {
                        to = wall.getLocation();
                        blocked = true;
                    }
                    var box = boss.getBoundingBox();
                    if (box.contains(from) || box.clip(from,to).isPresent()) {
                        it.remove();
                        refund(level);
                        return true;
                    }
                }
            }
            if (!blocked) {
                Fx fx = rift && age<=7 && player!=null && player.level()==level ? Fx.of(player) : boss.fx();
                if (!rift || age>7 || player!=null && player.level()==level) {
                    fx.line(from,to,0xB150FF,.18);
                    fx.dot(to,.29,0xFFEB85);
                }
            }
            if (blocked || age>=10) {
                miss(player);
                it.remove();
            }
        }
        return false;
    }

    private static void miss(ServerPlayer p) {
        if (p!=null) p.displayClientMessage(Component.literal("§c未命中"),true);
    }

    void expire(ApocalypseKnight boss) {
        for (Shot shot : shots) if (boss.range==null || boss.arena.slots.containsKey(shot.owner))
            miss(boss.world().getServer().getPlayerList().getPlayer(shot.owner));
        shots.clear();
    }

    void refund(ServerLevel level) {
        for (Shot shot : shots) {
            if (shot.paid.isEmpty()) continue;
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(shot.owner);
            if (p!=null && p.isAlive() && !p.isRemoved()) give(p,shot.paid);
            else {
                Returns pending = Returns.get(level);
                pending.stacks.computeIfAbsent(shot.owner,k -> new ArrayList<>()).add(shot.paid);
                pending.setDirty();
            }
        }
        shots.clear();
    }

    private static void give(ServerPlayer p, ItemStack stack) {
        if (!p.getInventory().add(stack)) p.drop(stack,false);
        p.displayClientMessage(Component.literal("§a投掷已取消，战利品已退还"),true);
    }

    /** A teammate can win while another thrower's client is disconnecting or on the death screen. */
    private static final class Returns extends SavedData {
        private final Map<UUID,List<ItemStack>> stacks = new HashMap<>();

        static Returns get(ServerLevel level) {
            return level.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(Returns::new,Returns::new),
                    "twffinalboss_echo_returns");
        }

        Returns() {}
        Returns(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag items = tag.getList("Items",Tag.TAG_COMPOUND);
            for (int i=0; i<items.size(); i++) {
                CompoundTag row = items.getCompound(i);
                if(row.hasUUID("Owner"))
                    ItemStack.parse(registries,row).ifPresent(stack ->
                            stacks.computeIfAbsent(row.getUUID("Owner"),k -> new ArrayList<>()).add(stack));
            }
        }

        @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag items = new ListTag();
            stacks.forEach((uuid,list) -> list.forEach(stack -> {
                CompoundTag row = (CompoundTag)stack.save(registries);
                row.putUUID("Owner",uuid);
                items.add(row);
            }));
            tag.put("Items",items);
            return tag;
        }
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) { returnPending(event); }
    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent event) { returnPending(event); }
    static void returnPending(PlayerEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Returns pending = Returns.get(p.serverLevel());
        List<ItemStack> stacks = pending.stacks.remove(p.getUUID());
        if (stacks!=null) {
            pending.setDirty();
            stacks.forEach(stack -> give(p,stack));
        }
    }
}
