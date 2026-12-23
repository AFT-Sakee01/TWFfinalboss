package dev.twf.finalboss.weapon.staff;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public final class EclipseStaffItem extends Item {
    public EclipseStaffItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.EPIC));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (player instanceof ServerPlayer owner && !StaffServer.use(owner, hand, this)) {
            return InteractionResultHolder.fail(held);
        }
        return InteractionResultHolder.sidedSuccess(held, level.isClientSide);
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Player player = context.getPlayer();
        return player == null ? InteractionResult.PASS
                : use(context.getLevel(), player, context.getHand()).getResult();
    }

    @Override
    public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) {
        return false;
    }

    @Override
    public boolean onLeftClickEntity(ItemStack stack, Player player, Entity entity) {
        // Only the star request can deal damage. Never stack a vanilla melee hit on top.
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable(getDescriptionId() + ".spark").withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable(getDescriptionId() + ".moon").withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable(getDescriptionId() + ".focus").withStyle(ChatFormatting.LIGHT_PURPLE));
        lines.add(Component.translatable(getDescriptionId() + ".cooldown").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable(getDescriptionId() + ".petals").withStyle(ChatFormatting.LIGHT_PURPLE));
    }
}
