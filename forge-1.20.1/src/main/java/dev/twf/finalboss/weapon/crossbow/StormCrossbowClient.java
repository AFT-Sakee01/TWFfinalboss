package dev.twf.finalboss.weapon.crossbow;

import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.registries.ForgeRegistries;

@Mod.EventBusSubscriber(modid = "twffinalboss", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class StormCrossbowClient {
    private StormCrossbowClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            Item item = ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("twffinalboss:storm_crossbow"));
            if (item instanceof StormCrossbowItem) {
                ItemProperties.register(item, ResourceLocation.parse("twffinalboss:storm_bolts"),
                        (stack, level, holder, seed) -> StormCrossbowItem.bolts(stack) / (float) StormTiming.CAPACITY);
            }
        });
    }
}
