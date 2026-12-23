package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.client.RenderCompat;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLConstructModEvent;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod.EventBusSubscriber(modid=TwfFinalBoss.ID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
final class KnightVisuals {
    private static final ForgeConfigSpec.Builder CFG=new ForgeConfigSpec.Builder();
    static final ForgeConfigSpec.DoubleValue INTENSITY=CFG.defineInRange("glowIntensity",1.,0.,2.);
    static final ForgeConfigSpec.DoubleValue RADIUS=CFG.defineInRange("glowRadius",1.,0.,2.);
    static final ForgeConfigSpec.DoubleValue DECAY=CFG.defineInRange("glowDecay",1.,.35,3.);
    static final ForgeConfigSpec.IntValue SPARKS=CFG.defineInRange("sparkBudget",384,0,1024);
    private static final ForgeConfigSpec.EnumValue<RenderCompat.Mode> RENDERER=CFG.comment(
            "AUTO detects the client renderer. MESH skips custom OpenGL effects.",
            "VULKAN and RTX_REMIX select compatibility paths for external renderers.",
            "This option does not install or enable a renderer. Restart after changing it.")
            .defineEnum("renderer",RenderCompat.Mode.AUTO);
    static final ForgeConfigSpec.BooleanValue GPU=CFG.comment(
            "Use GPU instancing for the knight's light effects and final crystal barrage on OpenGL 3.3+.",
            "Disable for compatibility with external shaders. Does not change hit detection.")
            .define("gpuEffects",true);
    static final ForgeConfigSpec.BooleanValue SKY=CFG.define("astralSky",true);
    static final ForgeConfigSpec.BooleanValue CASTLE=CFG.define("castleEffects",true);
    static final ForgeConfigSpec.BooleanValue FOREST=CFG.define("forestEffects",true);
    private static final ForgeConfigSpec SPEC=CFG.build();
    @SubscribeEvent
    public static void loaded(ModConfigEvent.Loading e) {
        if(e.getConfig().getSpec()==SPEC) RenderCompat.configure(RENDERER.get());
    }
    @SubscribeEvent @SuppressWarnings("removal")
    public static void config(FMLConstructModEvent e) {
        FMLJavaModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT,SPEC,"twffinalboss-visuals.toml");
    }
}
