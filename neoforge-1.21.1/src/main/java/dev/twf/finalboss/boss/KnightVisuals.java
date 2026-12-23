package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.client.RenderCompat;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.event.config.ModConfigEvent;

@EventBusSubscriber(modid=TwfFinalBoss.ID,value=Dist.CLIENT)
final class KnightVisuals {
    private static final ModConfigSpec.Builder CFG=new ModConfigSpec.Builder();
    static final ModConfigSpec.DoubleValue INTENSITY=CFG.defineInRange("glowIntensity",1.,0.,2.);
    static final ModConfigSpec.DoubleValue RADIUS=CFG.defineInRange("glowRadius",1.,0.,2.);
    static final ModConfigSpec.DoubleValue DECAY=CFG.defineInRange("glowDecay",1.,.35,3.);
    static final ModConfigSpec.IntValue SPARKS=CFG.defineInRange("sparkBudget",384,0,1024);
    private static final ModConfigSpec.EnumValue<RenderCompat.Mode> RENDERER=CFG.comment(
            "AUTO detects the client renderer. MESH skips custom OpenGL effects.",
            "VULKAN and RTX_REMIX select compatibility paths for external renderers.",
            "This option does not install or enable a renderer. Restart after changing it.")
            .defineEnum("renderer",RenderCompat.Mode.AUTO);
    static final ModConfigSpec.BooleanValue GPU=CFG.comment(
            "Use GPU instancing for the knight's light effects and final crystal barrage on OpenGL 3.3+.",
            "Disable for compatibility with external shaders. Does not change hit detection.")
            .define("gpuEffects",true);
    static final ModConfigSpec.BooleanValue SKY=CFG.define("astralSky",true);
    static final ModConfigSpec.BooleanValue CASTLE=CFG.define("castleEffects",true);
    static final ModConfigSpec.BooleanValue FOREST=CFG.define("forestEffects",true);
    private static final ModConfigSpec SPEC=CFG.build();
    @SubscribeEvent
    public static void loaded(ModConfigEvent.Loading e) {
        if(e.getConfig().getSpec()==SPEC) RenderCompat.configure(RENDERER.get());
    }

    static void config(ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT,SPEC,"twffinalboss-visuals.toml");
    }
}
