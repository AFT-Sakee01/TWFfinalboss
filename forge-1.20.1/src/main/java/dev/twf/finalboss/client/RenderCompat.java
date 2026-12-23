package dev.twf.finalboss.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import java.util.Locale;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.ModList;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;

/** Selected on the render thread before the first shader registration or world pass. */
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

    // This pass supplies its own view transform and needs no weather depth-mask repair.
    public static boolean useParticlePass() { return portable() || Minecraft.useShaderTransparency(); }
}
