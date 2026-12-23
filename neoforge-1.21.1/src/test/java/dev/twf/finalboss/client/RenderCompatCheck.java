package dev.twf.finalboss.client;

import java.util.Set;
import static dev.twf.finalboss.client.RenderCompat.Mode.*;

/** Renderer selection must not depend on the installed GPU or driver alone. */
public final class RenderCompatCheck {
    public static void run() {
        expect(AUTO,AUTO,"NVIDIA GeForce RTX 4090 GL version 4.6");
        expect(VULKAN,AUTO,"Vulkan 1.3.301, Qualcomm");
        expect(VULKAN,AUTO,"Mesa Zink");
        expect(RTX_REMIX,AUTO,"NVIDIA GeForce RTX 4090 GL version 4.6", "rtx_remix_renderer");
        expect(VULKAN,AUTO,"", "vulkanmod");
        expect(RTX_REMIX,AUTO,"Vulkan", "rtx_remix_renderer","vulkanmod");
        expect(MESH,MESH,"Vulkan");
        expect(RTX_REMIX,RTX_REMIX,"GL 4.6");
    }

    private static void expect(RenderCompat.Mode expected,RenderCompat.Mode requested,String api,String... ids) {
        if(RenderCompat.detect(requested,Set.of(ids)::contains,api)!=expected)
            throw new AssertionError("Unexpected renderer for "+api+" "+Set.of(ids));
    }
}
