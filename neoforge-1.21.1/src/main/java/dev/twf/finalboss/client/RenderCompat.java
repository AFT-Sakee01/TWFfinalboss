package dev.twf.finalboss.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;

/** Selected on the render thread before the first shader registration or world pass. */
@EventBusSubscriber(modid="twffinalboss",value=Dist.CLIENT)
public final class RenderCompat {
    public enum Mode { AUTO, MESH, VULKAN, RTX_REMIX }

    private static Mode configured=Mode.AUTO;
    private static volatile Mode selected;

    private RenderCompat() {}

    public static void configure(Mode mode) {
        configured=mode;
        selected=null;
    }

    static Mode detect(Mode requested,Predicate<String> loaded,String description) {
        if(requested!=Mode.AUTO) return requested;
        String api=description.toLowerCase(Locale.ROOT);
        if(loaded.test("rtx_remix_renderer") || loaded.test("rtxremix") || loaded.test("rtx_remix")
                || api.contains("rtx remix")) return Mode.RTX_REMIX;
        if(loaded.test("vulkanmod") || loaded.test("vulkanmodforge") || api.contains("vulkan")
                || api.contains("zink")) return Mode.VULKAN;
        return Mode.AUTO;
    }

    private static Mode select() {
        Mode requested=configured;
        String override=System.getProperty("twffinalboss.renderer");
        if(override!=null) {
            try {
                requested=Mode.valueOf(override.trim().toUpperCase(Locale.ROOT));
            } catch(IllegalArgumentException ex) {
                LogUtils.getLogger().warn("Ignoring unknown twffinalboss.renderer '{}'",override);
            }
        }
        String api=RenderSystem.getApiDescription();
        Mode mode=detect(requested,ModList.get()::isLoaded,api);
        // Known replacement renderers must never touch LWJGL's GL dispatch table.
        if(mode==Mode.AUTO) {
            try {
                if(GLFW.glfwGetCurrentContext()==0 || !GL.getCapabilities().OpenGL32) mode=Mode.MESH;
            } catch(IllegalStateException | LinkageError unavailable) {
                mode=Mode.MESH;
            }
        }
        LogUtils.getLogger().info("TWF rendering: {} (requested {}, API {})",
                mode==Mode.AUTO?"OPENGL":mode,requested,api);
        return mode;
    }

    public static Mode mode() {
        Mode mode=selected;
        if(mode==null) selected=mode=select();
        return mode;
    }

    public static boolean portable() { return mode()!=Mode.AUTO; }

    // NeoForge 1.21.1 already installed the camera rotation in RenderSystem for both passes.
    public static boolean useParticlePass() { return portable() || Minecraft.useShaderTransparency(); }

    private static final ArrayList<Runnable> effects=new ArrayList<>();
    private static final Matrix4f worldProjection=new Matrix4f(),worldView=new Matrix4f();
    private static boolean overlay;
    private static boolean checked;
    private static Method remixWorld;
    private static boolean runtimeChecked;
    private static final String RUNTIME="com.nvidia.rtxremix.minecraft.MinecraftRuntime";
    private static final boolean TEST_OVERLAY=Boolean.getBoolean("twffinalboss.remixOverlay");

    /**
     * Remix 0.2.0 initializes at Minecraft.run HEAD. A missing SDK leaves its master
     * switch on while renderer() is null. In that state chunk buffers are shared
     * even though vanilla must still draw the terrain. Restore them before a join.
     * This only changes the failed session, never the user's saved settings.
     */
    @SubscribeEvent
    public static void checkRuntime(ClientTickEvent.Post event) {
        if(runtimeChecked) return;
        runtimeChecked=true;
        if(!ModList.get().isLoaded("rtx_remix_renderer")) return;
        try {
            var runtime=Class.forName(RUNTIME,false,RenderCompat.class.getClassLoader());
            if(runtime.getMethod("renderer").invoke(null)==null
                    && Boolean.TRUE.equals(runtime.getMethod("isRtxEnabled").invoke(null))) {
                runtime.getMethod("setRtxEnabled",boolean.class).invoke(null,false);
                LogUtils.getLogger().warn("RTX Remix runtime unavailable. Restored vanilla terrain for this session.");
            }
        } catch(ReflectiveOperationException | LinkageError ex) {
            LogUtils.getLogger().warn("Could not inspect RTX Remix startup state",ex);
        }
    }

    /** The official renderer can be switched off in-game. Use its active state if installed. */
    public static boolean remixWorld() {
        if(mode()!=Mode.RTX_REMIX) return false;
        if(TEST_OVERLAY) return true;
        if(!checked) {
            checked=true;
            if(ModList.get().isLoaded("rtx_remix_renderer")) {
                try {
                    var runtime=Class.forName(RUNTIME,false,RenderCompat.class.getClassLoader());
                    remixWorld=runtime.getMethod("isRemixWorldRendering");
                    LogUtils.getLogger().info("TWF attached to official RTX Remix world rendering state");
                } catch(ReflectiveOperationException | LinkageError ex) {
                    LogUtils.getLogger().warn("RTX Remix state unavailable, retaining entity materials and world effects",ex);
                }
            }
        }
        if(remixWorld==null) return false;
        try {
            return Boolean.TRUE.equals(remixWorld.invoke(null));
        } catch(ReflectiveOperationException | LinkageError ex) {
            remixWorld=null;
            LogUtils.getLogger().warn("RTX Remix state query failed, continuing with world effects",ex);
            return false;
        }
    }

    public static boolean drawingOverlay() { return overlay; }

    /**
     * Remix composites over the level framebuffer near the end of GameRenderer.renderLevel.
     * Keep time-critical warnings visible by submitting our own effects again at HUD start,
     * under the same perspective. The actual models are always captured from their renderers.
     */
    public static boolean deferWorldEffects(RenderLevelStageEvent event,Consumer<RenderLevelStageEvent> draw) {
        if(overlay || (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES
                && event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES) || !remixWorld()) return false;
        if(effects.isEmpty()) {
            worldView.set(RenderSystem.getModelViewMatrix());
            worldProjection.set(RenderSystem.getProjectionMatrix());
        }
        effects.add(()->draw.accept(event));
        return true;
    }

    @SubscribeEvent
    public static void frame(RenderFrameEvent.Pre event) {
        // No stale warnings when a frame has no HUD (e.g. panorama, skipped rendering).
        effects.clear();
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void beforeHud(RenderGuiEvent.Pre event) {
        if(effects.isEmpty() || overlay) return;
        event.getGuiGraphics().flush();
        var stack=RenderSystem.getModelViewStack();
        var guiProjection=RenderSystem.getProjectionMatrix();
        var sorting=RenderSystem.getVertexSorting();
        var shader=RenderSystem.getShader();
        stack.pushMatrix();
        overlay=true;
        try {
            stack.set(worldView);
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(worldProjection,VertexSorting.DISTANCE_TO_ORIGIN);
            for(var draw:effects) draw.run();
        } finally {
            overlay=false;
            effects.clear();
            stack.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(guiProjection,sorting);
            RenderSystem.setShader(()->shader);
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            // The HUD starts with clear depth. Keep our world geometry out of its Z range.
            RenderSystem.clear(256,Minecraft.ON_OSX);
        }
    }
}
