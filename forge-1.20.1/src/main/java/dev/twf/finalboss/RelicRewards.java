package dev.twf.finalboss;

import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Selection lookup for legacy victory balances. New encounters use the knight chest loot table.
 */
public enum RelicRewards {
    FIRST_VICTORY(0), REMATCH(2);

    private final int fragmentCost;

    RelicRewards(int fragmentCost) {
        this.fragmentCost = fragmentCost;
    }

    public int fragmentCost() {
        return fragmentCost;
    }

    public Optional<ItemStack> selection(ResourceLocation choice) {
        return TwfFinalBoss.equipment().stream()
                .filter(item -> item.getId().equals(choice))
                .findFirst()
                .map(item -> new ItemStack(item.get()));
    }
}
