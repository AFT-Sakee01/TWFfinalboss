package dev.twf.finalboss.weapon.bell;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

public final class FourRidersBellItem extends Item {
    static final String KEY = "item.twffinalboss.four_riders_bell";

    public FourRidersBellItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.EPIC));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.pass(stack);
        if (player instanceof ServerPlayer owner) {
            if (!BellEvents.call(owner)) return InteractionResultHolder.fail(stack);
            owner.getCooldowns().addCooldown(this, BellSequence.COOLDOWN);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable(KEY + ".call").withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable(KEY + ".mark").withStyle(ChatFormatting.LIGHT_PURPLE));
        lines.add(Component.translatable(KEY + ".strike").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable(KEY + ".star").withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable(KEY + ".cooldown").withStyle(ChatFormatting.DARK_GRAY));
    }
}
