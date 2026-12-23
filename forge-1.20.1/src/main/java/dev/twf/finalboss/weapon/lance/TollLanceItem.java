package dev.twf.finalboss.weapon.lance;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.common.ToolAction;
import net.minecraftforge.common.ToolActions;

public final class TollLanceItem extends SwordItem {
    private static final AttributeModifier REACH = new AttributeModifier(
            UUID.fromString("568dbab6-e10f-47cc-88fe-17b9de1a7cf3"), "Toll lance reach",
            1.0, AttributeModifier.Operation.ADDITION);

    public TollLanceItem() {
        // Base player + tier + weapon = 1 + 4 + 13 = 18. Speed = 4 - 2.9.
        super(Tiers.NETHERITE, 13, -2.9F, new Properties().rarity(Rarity.EPIC).fireResistant());
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(EquipmentSlot slot, ItemStack stack) {
        var base = super.getAttributeModifiers(slot, stack);
        if (slot != EquipmentSlot.MAINHAND) return base;
        return ImmutableMultimap.<Attribute, AttributeModifier>builder()
                .putAll(base).put(ForgeMod.ENTITY_REACH.get(), REACH).build();
    }

    @Override
    public boolean canPerformAction(ItemStack stack, ToolAction action) {
        return action != ToolActions.SWORD_SWEEP && super.canPerformAction(stack, action);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isSpectator() || !player.isAlive() || player.getCooldowns().isOnCooldown(this)) {
            return InteractionResultHolder.fail(stack);
        }
        if (player instanceof ServerPlayer owner) {
            owner.getCooldowns().addCooldown(this, LanceRules.COOLDOWN);
            TollMark.place(owner);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.twffinalboss.toll_lance.mark").withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable("item.twffinalboss.toll_lance.impact").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("item.twffinalboss.toll_lance.pin").withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable("item.twffinalboss.toll_lance.wave").withStyle(ChatFormatting.YELLOW));
    }
}
