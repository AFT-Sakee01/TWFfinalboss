package dev.twf.finalboss.weapon.lance;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.ItemAbility;
import net.neoforged.neoforge.common.ItemAbilities;

public final class TollLanceItem extends SwordItem {
    private static final AttributeModifier REACH = new AttributeModifier(
            ResourceLocation.fromNamespaceAndPath("twffinalboss", "toll_lance_reach"),
            1.0, AttributeModifier.Operation.ADD_VALUE);

    public TollLanceItem() {
        // Base player + tier + weapon = 1 + 4 + 13 = 18. Speed = 4 - 2.9.
        super(Tiers.NETHERITE, new Properties().rarity(Rarity.EPIC).fireResistant()
                .attributes(SwordItem.createAttributes(Tiers.NETHERITE, 13, -2.9F)
                        .withModifierAdded(Attributes.ENTITY_INTERACTION_RANGE, REACH, EquipmentSlotGroup.MAINHAND)));
    }

    @Override
    public boolean canPerformAction(ItemStack stack, ItemAbility action) {
        return action != ItemAbilities.SWORD_SWEEP && super.canPerformAction(stack, action);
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
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.twffinalboss.toll_lance.mark").withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable("item.twffinalboss.toll_lance.impact").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("item.twffinalboss.toll_lance.pin").withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable("item.twffinalboss.toll_lance.wave").withStyle(ChatFormatting.YELLOW));
    }
}
