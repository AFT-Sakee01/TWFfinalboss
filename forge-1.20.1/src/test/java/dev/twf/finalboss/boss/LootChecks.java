package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;

final class LootChecks {
    static Container chest(GameTestHelper h,TowerArena arena,int expected) {
        var pos=arena.lootChest;
        h.assertTrue(pos!=null,"Missing victory chest");
        var block=arena.level.getBlockEntity(pos);
        h.assertTrue(block instanceof Container,"No container at "+pos);
        var chest=(Container)block;
        int count=0;
        for(int slot=0;slot<chest.getContainerSize();slot++) {
            var stack=chest.getItem(slot);
            if(stack.isEmpty()) continue;
            h.assertTrue(stack.getCount()==1 && TwfFinalBoss.RELICS.stream().anyMatch(item->stack.is(item.get())),
                    "Unexpected victory loot "+stack);
            count++;
        }
        h.assertTrue(count==expected,"Expected "+expected+" relics, found "+count+" at "+pos);
        return chest;
    }

    static void clear(TowerArena arena) {
        if(arena==null || arena.lootChest==null) return;
        if(arena.level.getBlockEntity(arena.lootChest) instanceof Container chest) {
            chest.clearContent();
            arena.level.removeBlock(arena.lootChest,false);
        }
    }
}
