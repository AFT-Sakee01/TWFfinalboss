package dev.twf.finalboss.weapon.crossbow;

import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

public final class StormCrossbowItem extends CrossbowItem {
    private static final String KEY = "item.twffinalboss.storm_crossbow.";

    public StormCrossbowItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.EPIC));
    }

    @Override
    public Predicate<ItemStack> getAllSupportedProjectiles() {
        return stack -> stack.is(Items.ARROW);
    }

    @Override
    public Predicate<ItemStack> getSupportedHeldProjectiles() {
        return getAllSupportedProjectiles();
    }

    @Override
    public int getDefaultProjectileRange() {
        return StormBolt.RANGE;
    }

    static int bolts(ItemStack stack) {
        var ammo = stack.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY);
        return Math.min(StormTiming.CAPACITY, ammo.getItems().size());
    }

    /** Vanilla's component drives the hold pose, the model predicate and inventory sync together. */
    public static void setBolts(ItemStack stack, int count) {
        if (count < 0 || count > StormTiming.CAPACITY) throw new IllegalArgumentException("Storm bolt count");
        stack.set(DataComponents.CHARGED_PROJECTILES, count == 0 ? ChargedProjectiles.EMPTY
                : ChargedProjectiles.of(Collections.nCopies(count, new ItemStack(Items.ARROW))));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.getCooldowns().isOnCooldown(this) || player.isUsingItem()) {
            return InteractionResultHolder.fail(stack);
        }
        int count = bolts(stack);
        if (count == 0 || (count < StormTiming.CAPACITY && player.isShiftKeyDown())) {
            if (player instanceof ServerPlayer server) {
                if (!enoughArrows(server, StormTiming.CAPACITY - count)) return InteractionResultHolder.fail(stack);
                StormEffects.sound(server.serverLevel(), server.position(), SoundEvents.CROSSBOW_LOADING_START.value(), 0.8f, 0.8f);
            }
        } else if (player instanceof ServerPlayer server) {
            if (!StormVolley.fire(server, this, hand)) return InteractionResultHolder.fail(stack);
            setBolts(stack, count - 1);
            server.awardStat(Stats.ITEM_USED.get(this));
            StormEffects.sound(server.serverLevel(), server.position(), SoundEvents.CROSSBOW_SHOOT, 1, 0.82f);
        }
        // Keep the use action until button-up so one sustained click cannot fire another bolt.
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    private boolean enoughArrows(ServerPlayer player, int needed) {
        if (player.getAbilities().instabuild || player.getInventory().countItem(Items.ARROW) >= needed) return true;
        player.displayClientMessage(Component.translatable(KEY + "missing", needed), true);
        return false;
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remaining) {
        if (!(user instanceof ServerPlayer player) || player.getCooldowns().isOnCooldown(this)) return;
        int count = bolts(stack);
        if (count == StormTiming.CAPACITY || (count > 0 && !player.isShiftKeyDown())) return;
        int elapsed = getUseDuration(stack, user) - remaining + 1;
        if (elapsed == 14) {
            StormEffects.sound(player.serverLevel(), user.position(), SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), 0.7f, 1);
        }
        if (elapsed != StormTiming.LOAD) return;
        int needed = StormTiming.CAPACITY - count;
        if (!enoughArrows(player, needed)) return;

        // Recheck the entire inventory before consuming any stack. Tipped/spectral arrows are never used.
        if (!player.getAbilities().instabuild) {
            Inventory inventory = player.getInventory();
            for (int slot = 0; slot < inventory.getContainerSize() && needed > 0; slot++) {
                if (inventory.getItem(slot).is(Items.ARROW)) {
                    needed -= inventory.removeItem(slot, needed).getCount();
                }
            }
            inventory.setChanged();
        }
        setBolts(stack, StormTiming.CAPACITY);
        StormEffects.sound(player.serverLevel(), user.position(), SoundEvents.CROSSBOW_LOADING_END.value(), 0.95f, 0.92f);
        player.displayClientMessage(Component.translatable(KEY + "loaded", StormTiming.CAPACITY), true);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return 72000;
    }

    @Override
    public boolean useOnRelease(ItemStack stack) {
        // LivingEntity would otherwise call onUseTick once more on button-up (23 ticks would pass).
        return false;
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity user, int remaining) {
        // Loading commits at tick 24. Do not run the vanilla crossbow's second ammo transaction on release.
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable(KEY + "loaded", bolts(stack)).withStyle(ChatFormatting.LIGHT_PURPLE));
        lines.add(Component.translatable(KEY + "load").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable(KEY + "pins").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable(KEY + "shock").withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable(KEY + "feathers").withStyle(ChatFormatting.LIGHT_PURPLE));
        lines.add(Component.translatable(KEY + "strike").withStyle(ChatFormatting.GOLD));
    }
}
