package dev.twf.finalboss.gametest.mixin;

import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.WorldLoader;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.PrimaryLevelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep the flat arena overworld, but allow the real Twilight Forest generator to build castles. */
@Mixin(GameTestServer.class)
abstract class GameTestServerMixin {
    @Inject(method = "lambda$create$1", at = @At("HEAD"), cancellable = true, remap = false)
    private static void twffinalboss$loadCastleDimension(
            LevelSettings settings, WorldLoader.DataLoadContext context,
            CallbackInfoReturnable<WorldLoader.DataLoadOutput<PrimaryLevelData>> result) {
        if (!Boolean.getBoolean("twffinalboss.knightCastle")) return;
        // GameTestServer normally bakes a new empty registry and disables structures.
        var dimensions = context.datapackWorldgen().registryOrThrow(Registries.WORLD_PRESET)
                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions()
                .bake(context.datapackDimensions().registryOrThrow(Registries.LEVEL_STEM));
        var data = new PrimaryLevelData(settings, new WorldOptions(0L, true, false),
                dimensions.specialWorldProperty(), dimensions.lifecycle());
        result.setReturnValue(new WorldLoader.DataLoadOutput<>(data, dimensions.dimensionsRegistryAccess()));
    }
}
