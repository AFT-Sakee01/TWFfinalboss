package dev.twf.finalboss.mixin;

import dev.twf.finalboss.boss.KnightClient;
import net.minecraft.client.renderer.entity.DisplayRenderer;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Twilight Forest 4.8 replaced the gazebo's four marker stands with text displays. */
@Mixin(DisplayRenderer.TextDisplayRenderer.class)
abstract class GazeboTextMixin {
    @Inject(method="getSubState(Lnet/minecraft/world/entity/Display$TextDisplay;)Lnet/minecraft/world/entity/Display$TextDisplay$TextRenderState;",
            at=@At("RETURN"),cancellable=true,require=0)
    private void twffinalboss$hideGazeboLabel(Display.TextDisplay display,
            CallbackInfoReturnable<Display.TextDisplay.TextRenderState> result) {
        if(result.getReturnValue()!=null && KnightClient.gazeboText(display)) result.setReturnValue(null);
    }
}
