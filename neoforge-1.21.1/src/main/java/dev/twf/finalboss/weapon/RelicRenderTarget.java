package dev.twf.finalboss.weapon;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.twf.finalboss.client.RenderCompat;
import java.util.OptionalDouble;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.RenderStateShard;

/** Follow vanilla particles in-world. Remix replays effects on the composited main target. */
public final class RelicRenderTarget extends RenderStateShard.OutputStateShard {
    public static final RelicRenderTarget INSTANCE = new RelicRenderTarget();

    // Vanilla lines can target the item framebuffer in Fabulous, which has already been composited.
    public static final RenderType OVERLAY_LINES = RenderType.create("twffinalboss_staff_sight",
            DefaultVertexFormat.POSITION_COLOR_NORMAL, VertexFormat.Mode.LINES, 1536,
            RenderType.CompositeState.builder()
                    .setShaderState(RENDERTYPE_LINES_SHADER)
                    .setLineState(new LineStateShard(OptionalDouble.empty()))
                    .setLayeringState(VIEW_OFFSET_Z_LAYERING)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setOutputState(MAIN_TARGET)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    private RelicRenderTarget() {
        super("twffinalboss_relics", () -> target().setupRenderState(), () -> target().clearRenderState());
    }

    private static OutputStateShard target() {
        return RenderCompat.drawingOverlay() ? MAIN_TARGET : PARTICLES_TARGET;
    }
}
