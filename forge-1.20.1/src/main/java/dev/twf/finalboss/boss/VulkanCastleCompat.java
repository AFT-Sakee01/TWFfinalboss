package dev.twf.finalboss.boss;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import dev.twf.finalboss.TwfFinalBoss;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLConstructModEvent;

/** Workaround specific to the 0.8 Forge port's shared quad index buffer. */
@Mod.EventBusSubscriber(modid=TwfFinalBoss.ID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class VulkanCastleCompat {
    private VulkanCastleCompat() {}

    @SubscribeEvent
    public static void construct(FMLConstructModEvent event) {
        var mods=ModList.get();
        if(mods.isLoaded("twilightforest") && mods.getModContainerById("vulkanmod")
                .map(mod->mod.getModInfo().getVersion().toString().equals("0.8-forge-1.20.1")).orElse(false))
            event.enqueueWork(VulkanCastleCompat::reserve);
    }

    private static void reserve() {
        if(!RenderSystem.isOnRenderThread() || !RenderSystem.getApiDescription().startsWith("Vulkan ")) return;
        // DrawBuffers uploads can exceed 65536 vertices in a castle section. In 0.8
        // resizing retires the index buffer still referenced by the static sky VBOs.
        // Reserve space before those VBOs are created, using the port's own allocator.
        try {
            var renderer=Class.forName("net.vulkanmod.vulkan.Renderer");
            var drawer=renderer.getMethod("getDrawer").invoke(null);
            if(drawer==null) return;
            var indices=drawer.getClass().getMethod("getQuadsIndexBuffer").invoke(drawer);
            if(indices==null) return;
            indices.getClass().getMethod("checkCapacity",int.class).invoke(indices,131072);
            LogUtils.getLogger().info("Reserved VulkanMod 0.8 quad indices before Twilight Forest sky setup");
        } catch(ReflectiveOperationException | LinkageError ex) {
            LogUtils.getLogger().warn("Could not reserve VulkanMod castle indices",ex);
        }
    }
}
