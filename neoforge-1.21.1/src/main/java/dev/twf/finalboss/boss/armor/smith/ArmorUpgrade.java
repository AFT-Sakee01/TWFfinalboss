package dev.twf.finalboss.boss.armor.smith;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.level.Level;

/** Exact items only. Vanilla's smithing menu consumes one from each slot on take. */
record ArmorUpgrade(Item template, Item base, Item addition, Item result) implements SmithingRecipe {
    @Override public RecipeSerializer<?> getSerializer() { return ArmorSmithing.SERIALIZER; }
    @Override public ItemStack getResultItem(HolderLookup.Provider registries) { return new ItemStack(result); }
    @Override public boolean isTemplateIngredient(ItemStack stack) { return stack.is(template); }
    @Override public boolean isBaseIngredient(ItemStack stack) { return stack.is(base); }
    @Override public boolean isAdditionIngredient(ItemStack stack) { return stack.is(addition); }

    @Override public NonNullList<Ingredient> getIngredients() {
        return NonNullList.of(Ingredient.EMPTY, Ingredient.of(template), Ingredient.of(base), Ingredient.of(addition));
    }

    private boolean valid(SmithingRecipeInput input) {
        var armor = input.getItem(1);
        return isTemplateIngredient(input.getItem(0)) && isBaseIngredient(armor) && isAdditionIngredient(input.getItem(2))
                && armor.getCount() == 1 && armor.getDamageValue() >= 0 && armor.getDamageValue() < armor.getMaxDamage();
    }

    // SmithingRecipe has no player argument. Only a live menu holding these exact
    // inputs can authorize it. Equal stacks in another player's menu never count.
    private static boolean authorized(SmithingRecipeInput input) {
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !server.isSameThread()) return false;
        for (var player : server.getPlayerList().getPlayers()) {
            if (player.containerMenu instanceof SmithingMenu menu && menu.getSlot(0).getItem() == input.template()
                    && menu.getSlot(1).getItem() == input.base() && menu.getSlot(2).getItem() == input.addition()) {
                return player.isAlive() && !player.isSpectator() && menu.stillValid(player) && ArmorSmithing.unlocked(player);
            }
        }
        return false;
    }

    @Override public boolean matches(SmithingRecipeInput input, Level level) {
        // Keep vanilla's client slot selection. Only the server supplies an output.
        // The menu calls matches again in mayPickup, including shift-clicks.
        return valid(input) && (level.isClientSide || authorized(input));
    }

    @Override public ItemStack assemble(SmithingRecipeInput input, HolderLookup.Provider registries) {
        if (!valid(input) || !authorized(input)) return ItemStack.EMPTY;
        var source = input.getItem(1);
        var upgraded = source.transmuteCopy(result, 1);
        ArmorTrim.clear(upgraded);
        int max = source.getMaxDamage();
        long left = Math.round((max - source.getDamageValue()) * (double) upgraded.getMaxDamage() / max);
        upgraded.setDamageValue(upgraded.getMaxDamage() - (int) Math.max(1, left));
        return upgraded;
    }

    static final class Serializer implements RecipeSerializer<ArmorUpgrade> {
        private static final MapCodec<ArmorUpgrade> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                BuiltInRegistries.ITEM.byNameCodec().fieldOf("template").forGetter(ArmorUpgrade::template),
                BuiltInRegistries.ITEM.byNameCodec().fieldOf("base").forGetter(ArmorUpgrade::base),
                BuiltInRegistries.ITEM.byNameCodec().fieldOf("addition").forGetter(ArmorUpgrade::addition),
                BuiltInRegistries.ITEM.byNameCodec().fieldOf("result").forGetter(ArmorUpgrade::result)
        ).apply(instance, ArmorUpgrade::new));
        private static final StreamCodec<RegistryFriendlyByteBuf, Item> ITEM = ByteBufCodecs.registry(Registries.ITEM);
        private static final StreamCodec<RegistryFriendlyByteBuf, ArmorUpgrade> STREAM = StreamCodec.composite(
                ITEM, ArmorUpgrade::template, ITEM, ArmorUpgrade::base, ITEM, ArmorUpgrade::addition,
                ITEM, ArmorUpgrade::result, ArmorUpgrade::new);

        @Override public MapCodec<ArmorUpgrade> codec() { return CODEC; }
        @Override public StreamCodec<RegistryFriendlyByteBuf, ArmorUpgrade> streamCodec() { return STREAM; }
    }
}
