package dev.twf.finalboss.boss.armor.smith;

import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.boss.KnightRegistry;
import dev.twf.finalboss.boss.armor.ArmorGear;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

@EventBusSubscriber(modid = TwfFinalBoss.ID)
public final class ArmorTrim {
    private static final String CROWN = "twffinalboss:crown";
    private static final String CHAIN = "twffinalboss:broken_chain";

    private ArmorTrim() {}

    public static boolean crowned(ItemStack helmet) {
        return helmet.is(ArmorGear.item(EquipmentSlot.HEAD)) && data(helmet).contains(CROWN);
    }

    public static boolean brokenChain(ItemStack chest) {
        return chest.is(ArmorGear.item(EquipmentSlot.CHEST)) && data(chest).contains(CHAIN);
    }

    private static CustomData data(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
    }

    // A netherite input must never supply a cosmetic or a redeemable crown.
    static void clear(ItemStack stack) {
        if (data(stack).contains(CROWN) || data(stack).contains(CHAIN)) {
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
                tag.remove(CROWN);
                tag.remove(CHAIN);
            });
        }
    }

    @SubscribeEvent public static void tooltip(ItemTooltipEvent event) {
        var stack = event.getItemStack();
        String key;
        if (stack.is(ArmorGear.item(EquipmentSlot.HEAD))) key = crowned(stack) ? "detach" : "attach";
        else if (stack.is(ArmorGear.item(EquipmentSlot.CHEST))) key = brokenChain(stack) ? "restore" : "break";
        else return;
        event.getToolTip().add(Component.translatable("smith.twffinalboss." + key).withStyle(ChatFormatting.GRAY));
    }

    @SubscribeEvent public static void use(PlayerInteractEvent.RightClickBlock event) {
        var player = event.getEntity();
        if (event.getHand() != InteractionHand.MAIN_HAND || !player.isShiftKeyDown() || player.isSpectator()
                || !event.getLevel().getBlockState(event.getPos()).is(Blocks.SMITHING_TABLE)) return;
        var gear = player.getMainHandItem();
        if (!gear.is(ArmorGear.item(EquipmentSlot.HEAD)) && !gear.is(ArmorGear.item(EquipmentSlot.CHEST))) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.CONSUME);
        if (player instanceof ServerPlayer owner && change(owner)) {
            owner.serverLevel().levelEvent(1044, event.getPos(), 0);
        }
    }

    // No result preview or extra inventory slot. Validate both hands before replacing
    // either stack. A full backpack is safe because removal requires a free offhand.
    static boolean change(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator() || player.containerMenu != player.inventoryMenu) return false;
        var gear = player.getMainHandItem().copy();
        var offhand = player.getOffhandItem();
        if (gear.getCount() != 1) return false;
        if (gear.is(ArmorGear.item(EquipmentSlot.HEAD))) {
            if (crowned(gear)) {
                if (!offhand.isEmpty()) return hint(player, "detach");
                var original = ItemStack.parse(player.registryAccess(), data(gear).copyTag().getCompound(CROWN))
                        .orElse(ItemStack.EMPTY);
                if (!original.is(KnightRegistry.crownItem()) || original.getCount() != 1) return false;
                CustomData.update(DataComponents.CUSTOM_DATA, gear, tag -> tag.remove(CROWN));
                player.setItemInHand(InteractionHand.OFF_HAND, original);
            } else {
                if (!offhand.is(KnightRegistry.crownItem()) || offhand.getCount() != 1) return hint(player, "attach");
                var saved = offhand.save(player.registryAccess());
                CustomData.update(DataComponents.CUSTOM_DATA, gear, tag -> tag.put(CROWN, saved));
                player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            }
        } else if (gear.is(ArmorGear.item(EquipmentSlot.CHEST))) {
            if (!offhand.isEmpty()) return hint(player, "empty");
            if (!ArmorSmithing.completed(player, ArmorSmithing.LONELY_KING)) return hint(player, "locked");
            boolean restore = brokenChain(gear);
            CustomData.update(DataComponents.CUSTOM_DATA, gear, tag -> {
                if (restore) tag.remove(CHAIN);
                else tag.putBoolean(CHAIN, true);
            });
        } else return false;
        player.setItemInHand(InteractionHand.MAIN_HAND, gear);
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
        return true;
    }

    private static boolean hint(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("smith.twffinalboss." + key), true);
        return false;
    }
}
