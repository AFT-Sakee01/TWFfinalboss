package dev.twf.finalboss.weapon.shield;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

public final class MirrorBucklerItem extends ShieldItem {
    static final String KEY = "item.twffinalboss.mirror_buckler";

    public MirrorBucklerItem() {
        super(new Properties().durability(336).rarity(Rarity.EPIC));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack shield = player.getItemInHand(hand);
        if (player instanceof ServerPlayer owner && BucklerThrows.interact(owner, shield)) {
            return InteractionResultHolder.consume(shield);
        }
        if (player.isShiftKeyDown()) return InteractionResultHolder.consume(shield);
        // Let ShieldItem handle both hands, block delay, durability and axe disables.
        return super.use(level, player, hand);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, context, lines, flag);
        lines.add(Component.translatable(KEY + ".throw").withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable(KEY + ".path").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable(KEY + ".catch").withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable(KEY + ".fan").withStyle(ChatFormatting.LIGHT_PURPLE));
    }
}
