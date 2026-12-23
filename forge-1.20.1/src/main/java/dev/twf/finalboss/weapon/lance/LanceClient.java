package dev.twf.finalboss.weapon.lance;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.twf.finalboss.client.RenderCompat;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.joml.Matrix4f;

@Mod.EventBusSubscriber(modid = "twffinalboss", value = Dist.CLIENT)
public final class LanceClient {
    private static final Map<Integer, Cast> CASTS = new LinkedHashMap<>();
    private static final int MAX_CASTS = 24;

    private static final class Cast {
        final long placed;
        final Vec3 center;
        Vec3 pin;
        long start;
        double[] stops;

        Cast(LanceEffects.Cue cue) {
            center = cue.position();
            placed = cue.placed();
            start = placed;
        }
    }

    @Mod.EventBusSubscriber(modid = "twffinalboss", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        @SubscribeEvent
        public static void setup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> LanceEffects.receive = LanceClient::receive);
        }
    }

    private static void receive(LanceEffects.Cue cue) {
        var level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(cue.dimension())) return;
        Cast cast = CASTS.get(cue.owner());
        if (cast != null && cast.placed > cue.placed()) return;
        switch (cue.kind()) {
            case MARK, IMPACT -> {
                // Impact is self-contained for players arriving during the windup.
                cast = new Cast(cue);
                if (cue.kind() == LanceEffects.Kind.IMPACT) {
                    cast.stops = cue.stops();
                    cast.start = Math.min(level.getGameTime(), cue.placed() + LanceRules.IMPACT);
                }
                CASTS.put(cue.owner(), cast);
                if (CASTS.size() > MAX_CASTS) CASTS.remove(CASTS.keySet().iterator().next());
            }
            case REVISE, PIN, CLEAR -> {
                if (cast == null || cast.placed != cue.placed()) return;
                if (cue.kind() == LanceEffects.Kind.REVISE) cast.stops = cue.stops();
                if (cue.kind() == LanceEffects.Kind.PIN) cast.pin = cue.position();
                if (cue.kind() == LanceEffects.Kind.CLEAR) CASTS.remove(cue.owner());
            }
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || CASTS.isEmpty()) return;
        var level = Minecraft.getInstance().level;
        if (level == null) CASTS.clear();
        else CASTS.values().removeIf(c -> level.getGameTime() - c.start >
                (c.stops == null ? LanceRules.IMPACT + 5 : LanceWave.TICKS + 5));
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) CASTS.clear();
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        CASTS.clear();
    }

    // Separate depth-tested, color-only buffers keep the facets and additive light
    // in a stable order without flushing another renderer's pending geometry.
    private static final class Layer extends RenderType {
        private Layer() {
            super("toll_lance", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
                    256, false, false, () -> {}, () -> {});
        }

        static RenderType layer(String name, boolean glow) {
            return create(name, DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
                    65536, false, false, CompositeState.builder()
                            .setShaderState(POSITION_COLOR_SHADER)
                            .setTransparencyState(glow ? LIGHTNING_TRANSPARENCY : TRANSLUCENT_TRANSPARENCY)
                            .setDepthTestState(LEQUAL_DEPTH_TEST).setCullState(NO_CULL)
                            .setWriteMaskState(COLOR_WRITE).setOutputState(PARTICLES_TARGET)
                            .createCompositeState(false));
        }

        static final RenderType METAL = layer("toll_lance_metal", false);
        static final RenderType GLOW = layer("toll_lance_glow", true);
        static final MultiBufferSource.BufferSource FACES = MultiBufferSource.immediate(new BufferBuilder(65536));
        static final MultiBufferSource.BufferSource LIGHT = MultiBufferSource.immediate(new BufferBuilder(262144));
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (CASTS.isEmpty()) return;
        boolean particlePass = RenderCompat.useParticlePass();
        if (event.getStage() != (particlePass ? RenderLevelStageEvent.Stage.AFTER_PARTICLES
                : RenderLevelStageEvent.Stage.AFTER_WEATHER)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        var camera = event.getCamera();
        Vec3 eye = camera.getPosition();
        // The weather pass has already applied the view rotation.
        Matrix4f view = particlePass ? event.getPoseStack().last().pose() : new Matrix4f();
        VertexConsumer metal = Layer.FACES.getBuffer(Layer.METAL);
        VertexConsumer light = Layer.LIGHT.getBuffer(Layer.GLOW);
        LanceArt art = new LanceArt(new Vec3(camera.getLeftVector()), new Vec3(camera.getUpVector()),
                (glow, pos, color) -> (glow ? light : metal)
                        .vertex(view, (float) pos.x, (float) pos.y, (float) pos.z)
                        .color(color >> 16 & 255, color >> 8 & 255, color & 255, color >>> 24).endVertex());
        double now = mc.level.getGameTime() + (double) event.getPartialTick();
        try {
            for (Cast cast : CASTS.values()) {
                Vec3 c = cast.center.subtract(eye);
                if (c.lengthSqr() > LanceEffects.RADIUS * LanceEffects.RADIUS
                        || !event.getFrustum().isVisible(new AABB(cast.center, cast.center)
                        .inflate(9, 1, 9).expandTowards(0, 13, 0))) continue;
                boolean reduced = mc.options.particles().get() != ParticleStatus.ALL || c.lengthSqr() > 28 * 28
                        || CASTS.size() > 4;
                art.draw(c, Math.max(0, now - cast.start), cast.stops,
                        cast.pin == null ? null : cast.pin.subtract(eye), reduced);
            }
        } finally {
            Layer.FACES.endBatch(Layer.METAL);
            Layer.LIGHT.endBatch(Layer.GLOW);
            if (!particlePass) RenderSystem.depthMask(false);
        }
    }
}
