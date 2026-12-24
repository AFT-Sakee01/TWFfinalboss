package dev.twf.finalboss.boss;

import dev.twf.finalboss.RelicRewards;
import dev.twf.finalboss.TwfFinalBoss;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** Redeem outstanding balances from saves predating the shared victory chest. */
final class Victory {
    private static final String KEY="twffinalboss:victory";
    private static CompoundTag account(ServerPlayer p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(KEY);
    }
    static int menu(ServerPlayer p) {
        CompoundTag data=account(p);
        if(!data.getBoolean("tongue") && data.getInt("fragments")<2) {
            p.sendSystemMessage(Component.literal("没有可兑换的旧版奖励。新战利品请从战后宝箱领取。"));
            return 0;
        }
        p.sendSystemMessage(Component.literal("§6无声钟舌 × "+(data.getBoolean("tongue")?1:0)+"   §d钟片 × "+
                data.getInt("fragments")+"   §7点击领取，或 /twfboss reward 编号"));
        var equipment=TwfFinalBoss.equipment();
        for (int i=0;i<equipment.size();i++) {
            String number=String.valueOf(i+1);
            p.sendSystemMessage(Component.literal("§e["+number+"] §f").append(equipment.get(i).get().getDescription())
                    .withStyle(s -> s.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,"/twfboss reward "+number))));
        }
        return 1;
    }
    static int claim(ServerPlayer p,int choice) {
        var equipment=TwfFinalBoss.equipment();
        if (choice<1 || choice>equipment.size()) return 0;
        CompoundTag data=account(p);
        boolean first=data.getBoolean("tongue");
        RelicRewards reward=first ? RelicRewards.FIRST_VICTORY : RelicRewards.REMATCH;
        var stack=reward.selection(equipment.get(choice-1).getId());
        int fragments=data.getInt("fragments");
        if (stack.isEmpty() || fragments<reward.fragmentCost()) {
            p.sendSystemMessage(Component.literal("§c需要无声钟舌或两枚钟片。"));
            return 0;
        }
        if (p.getInventory().getFreeSlot()<0) {
            p.sendSystemMessage(Component.literal("§e背包已满，奖励已保留。"));
            return 0;
        }
        data.putBoolean("tongue",false);
        data.putInt("fragments",fragments-reward.fragmentCost());
        if (!p.addItem(stack.get())) {
            data.putBoolean("tongue",first);
            data.putInt("fragments",fragments);
            return 0;
        }
        p.sendSystemMessage(Component.literal("§a已领取").append(equipment.get(choice-1).get().getDescription()));
        return 1;
    }
}
