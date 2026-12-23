package dev.twf.finalboss.weapon.greatsword;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

public final class HoofGreatswordItem extends SwordItem {
    static final String MOD_ID = "twffinalboss";
    static final String KEY = "item.twffinalboss.hoof_greatsword.";

    public HoofGreatswordItem() {
        // Base 1 + netherite 4 + 17 = 22. Base speed 4 - 3.1 = 0.9.
        super(Tiers.NETHERITE, new Properties().rarity(Rarity.EPIC).fireResistant()
                .attributes(SwordItem.createAttributes(Tiers.NETHERITE, 17, -3.1F)));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isSpectator() || player.getCooldowns().isOnCooldown(this)) {
            return InteractionResultHolder.fail(stack);
        }
        if (player instanceof ServerPlayer owner) HoofCombat.toggle(owner, this);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flags) {
        lines.add(Component.translatable(KEY + "skill").withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable(KEY + "record").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable(KEY + "marks").withStyle(ChatFormatting.YELLOW));
        lines.add(Component.translatable(KEY + "return").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable(KEY + "fork").withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable(KEY + "flavor").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }
}
