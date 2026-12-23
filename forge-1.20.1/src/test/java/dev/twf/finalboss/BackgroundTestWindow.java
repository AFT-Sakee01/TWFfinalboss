package dev.twf.finalboss;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** Test clients render to the framebuffer without taking desktop input. */
@Mod.EventBusSubscriber(modid = TwfFinalBoss.ID, value = Dist.CLIENT)
public final class BackgroundTestWindow {
    // Every interactive Play-Knight launcher sets knightRange, including demos.
    private static final boolean AUTOMATED =
            Boolean.getBoolean("twffinalboss.knightRangeCheck")
            || (!Boolean.getBoolean("twffinalboss.knightRange")
                && (Boolean.getBoolean("twffinalboss.knightBattle")
                    || Boolean.getBoolean("twffinalboss.knightSmoke")
                    || Boolean.getBoolean("twffinalboss.smokeClient")));
    private static long lastWindow;

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeTick(TickEvent.ClientTickEvent event) {
        if (!AUTOMATED || event.phase != TickEvent.Phase.START) return;
        var mc = Minecraft.getInstance();
        long window = mc.getWindow().getWindow();
        if (window == 0) return;
        if (GLFW.glfwGetWindowAttrib(window, GLFW.GLFW_VISIBLE) != 0) {
            GLFW.glfwHideWindow(window);
        }
        // MouseHandler.grabMouse() checks isWindowActive() when screens close.
        // Clear it immediately, even before the native focus event is processed.
        if (mc.isWindowActive()) mc.setWindowActive(false);
        if (mc.mouseHandler.isMouseGrabbed()) mc.mouseHandler.releaseMouse();
        if (GLFW.glfwGetInputMode(window, GLFW.GLFW_CURSOR) == GLFW.GLFW_CURSOR_DISABLED) {
            GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_NORMAL);
        }
        if (lastWindow != window) {
            LogUtils.getLogger().info("Background client test: mouse capture disabled");
            lastWindow = window;
        }
    }
}
