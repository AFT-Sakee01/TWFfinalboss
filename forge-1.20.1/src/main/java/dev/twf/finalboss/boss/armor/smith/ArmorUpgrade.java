package dev.twf.finalboss.boss.armor.smith;

import com.google.gson.JsonObject;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.Container;
import net.minecraftforge.server.ServerLifecycleHooks;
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
record ArmorUpgrade(ResourceLocation id, Item template, Item base, Item addition, Item result) implements SmithingRecipe {
    @Override public ResourceLocation getId() { return id; }
    @Override public RecipeSerializer<?> getSerializer() { return ArmorSmithing.SERIALIZER; }
    @Override public ItemStack getResultItem(RegistryAccess registries) { return new ItemStack(result); }
    @Override public boolean isTemplateIngredient(ItemStack stack) { return stack.is(template); }
    @Override public boolean isBaseIngredient(ItemStack stack) { return stack.is(base); }
    @Override public boolean isAdditionIngredient(ItemStack stack) { return stack.is(addition); }

    @Override public NonNullList<Ingredient> getIngredients() {
        return NonNullList.of(Ingredient.EMPTY, Ingredient.of(template), Ingredient.of(base), Ingredient.of(addition));
    }

    private boolean valid(Container input) {
        if (input.getContainerSize() != 3) return false;
        var armor = input.getItem(1);
        return isTemplateIngredient(input.getItem(0)) && isBaseIngredient(armor) && isAdditionIngredient(input.getItem(2))
                && armor.getCount() == 1 && armor.getDamageValue() >= 0 && armor.getDamageValue() < armor.getMaxDamage();
    }

    // SmithingRecipe has no player argument. Only a live menu holding these exact
    // inputs can authorize it. Equal stacks in another player's menu never count.
    private static boolean authorized(Container input) {
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !server.isSameThread()) return false;
        for (var player : server.getPlayerList().getPlayers()) {
            if (player.containerMenu instanceof SmithingMenu menu && menu.getSlot(0).container == input) {
                return player.isAlive() && !player.isSpectator() && menu.stillValid(player) && ArmorSmithing.unlocked(player);
            }
        }
        return false;
    }

    @Override public boolean matches(Container input, Level level) {
        // Keep vanilla's client slot selection. Only the server supplies an output.
        // The menu calls matches again in mayPickup, including shift-clicks.
        return valid(input) && (level.isClientSide || authorized(input));
    }

    @Override public ItemStack assemble(Container input, RegistryAccess registries) {
        if (!valid(input) || !authorized(input)) return ItemStack.EMPTY;
        var source = input.getItem(1);
        var upgraded = new ItemStack(result);
        if (source.hasTag()) upgraded.setTag(source.getTag().copy());
        ArmorTrim.clear(upgraded);
        int max = source.getMaxDamage();
        long left = Math.round((max - source.getDamageValue()) * (double) upgraded.getMaxDamage() / max);
        upgraded.setDamageValue(upgraded.getMaxDamage() - (int) Math.max(1, left));
        return upgraded;
    }

    static final class Serializer implements RecipeSerializer<ArmorUpgrade> {
        @Override public ArmorUpgrade fromJson(ResourceLocation id, JsonObject json) {
            return new ArmorUpgrade(id, GsonHelper.getAsItem(json, "template"), GsonHelper.getAsItem(json, "base"),
                    GsonHelper.getAsItem(json, "addition"), GsonHelper.getAsItem(json, "result"));
        }

        @Override public ArmorUpgrade fromNetwork(ResourceLocation id, FriendlyByteBuf buf) {
            var items = BuiltInRegistries.ITEM;
            return new ArmorUpgrade(id, buf.readById(items), buf.readById(items), buf.readById(items), buf.readById(items));
        }

        @Override public void toNetwork(FriendlyByteBuf buf, ArmorUpgrade recipe) {
            var items = BuiltInRegistries.ITEM;
            buf.writeId(items, recipe.template);
            buf.writeId(items, recipe.base);
            buf.writeId(items, recipe.addition);
            buf.writeId(items, recipe.result);
        }
    }
}
