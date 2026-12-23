package dev.twf.finalboss.weapon.crossbow;

import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraft.core.registries.BuiltInRegistries;

@EventBusSubscriber(modid = "twffinalboss", value = Dist.CLIENT)
public final class StormCrossbowClient {
    private StormCrossbowClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse("twffinalboss:storm_crossbow"));
            if (item instanceof StormCrossbowItem) {
                ItemProperties.register(item, ResourceLocation.parse("twffinalboss:storm_bolts"),
                        (stack, level, holder, seed) -> StormCrossbowItem.bolts(stack) / (float) StormTiming.CAPACITY);
            }
        });
    }
}
