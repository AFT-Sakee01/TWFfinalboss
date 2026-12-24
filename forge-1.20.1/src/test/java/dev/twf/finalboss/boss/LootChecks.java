package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

final class LootChecks {
    static Container chest(GameTestHelper h,TowerArena arena) {
        return check(h,arena,false);
    }

    static Container empty(GameTestHelper h,TowerArena arena) {
        return check(h,arena,true);
    }

    private static Container check(GameTestHelper h,TowerArena arena,boolean empty) {
        var pos=arena.lootChest;
        h.assertTrue(pos!=null,"Missing victory chest");
        var block=arena.level.getBlockEntity(pos);
        h.assertTrue(block instanceof Container,"No container at "+pos);
        var chest=(Container)block;
        int count=0,trophies=0,treasure=0;
        for(int slot=0;slot<chest.getContainerSize();slot++) {
            var stack=chest.getItem(slot);
            if(stack.isEmpty()) continue;
            if(stack.is(KnightRegistry.TROPHY.get())) {
                trophies+=stack.getCount();
                continue;
            }
            if(BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals("twilightforest")) {
                treasure+=stack.getCount();
                continue;
            }
            h.assertTrue(stack.getCount()==1 && TwfFinalBoss.equipment().stream().anyMatch(item->stack.is(item.get())),
                    "Unexpected victory loot "+stack);
            count++;
        }
        h.assertTrue(empty ? count==0 && trophies==0 : count>=1 && count<=3 && trophies==1,
                "Invalid chest at "+pos+": "+count+" equipment, "+trophies+" trophies");
        boolean forest=BuiltInRegistries.ITEM.containsKey(ResourceLocation.fromNamespaceAndPath("twilightforest","fiery_ingot"));
        h.assertTrue(empty || !forest ? treasure==0 : treasure>=2 && treasure<=4,"Wrong bonus drops: "+treasure);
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
