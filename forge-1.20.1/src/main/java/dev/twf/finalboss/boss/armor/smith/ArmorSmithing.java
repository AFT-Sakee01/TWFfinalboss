package dev.twf.finalboss.boss.armor.smith;

import dev.twf.finalboss.TwfFinalBoss;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;

public final class ArmorSmithing {
    private static final ResourceLocation VICTORY = ResourceLocation.fromNamespaceAndPath(TwfFinalBoss.ID, "armor/final_toll");
    static final ResourceLocation LONELY_KING = ResourceLocation.fromNamespaceAndPath(TwfFinalBoss.ID, "seals/lonely_king");
    static final ArmorUpgrade.Serializer SERIALIZER = new ArmorUpgrade.Serializer();

    private ArmorSmithing() {}

    public static void register(IEventBus bus) {
        DeferredRegister<RecipeSerializer<?>> recipes = DeferredRegister.create(Registries.RECIPE_SERIALIZER, TwfFinalBoss.ID);
        recipes.register("armor_upgrade", () -> SERIALIZER);
        recipes.register(bus);
    }

    // Called only with the final party from the live encounter, regardless of seal state.
    public static void victory(List<ServerPlayer> survivors) {
        for (var player : survivors) {
            if (!player.isAlive() || player.isRemoved() || player.isCreative() || player.isSpectator()) continue;
            var advancement = player.serverLevel().getServer().getAdvancements().getAdvancement(VICTORY);
            var progress = player.getAdvancements();
            if (advancement != null && progress != null && progress.award(advancement, "done")) {
                player.sendSystemMessage(Component.translatable("smith.twffinalboss.learned").withStyle(ChatFormatting.GOLD));
            }
        }
    }

    static boolean unlocked(ServerPlayer player) {
        return completed(player, VICTORY);
    }

    static boolean completed(ServerPlayer player, ResourceLocation id) {
        var advancement = player.serverLevel().getServer().getAdvancements().getAdvancement(id);
        var progress = player.getAdvancements();
        return advancement != null && progress != null && progress.getOrStartProgress(advancement).isDone();
    }
}
