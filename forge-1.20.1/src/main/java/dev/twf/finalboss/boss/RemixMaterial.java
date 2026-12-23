package dev.twf.finalboss.boss;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.client.RenderCompat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/**
 * Remix's entity capture skips untextured debug quads. Give each procedural model
 * its own neutral albedo so resource packs can address it without losing vertex tint.
 * Always submit through the entity renderer's supplied buffer source.
 */
enum RemixMaterial {
    KNIGHT("knight",false), SIGIL("sigil",false), TARGET("target",false),
    BOLT("bolt",true), WARD("ward",true);

    final ResourceLocation texture;
    private final boolean emissive;

    RemixMaterial(String name,boolean emissive) {
        texture=ResourceLocation.fromNamespaceAndPath(TwfFinalBoss.ID,"textures/entity/remix/"+name+".png");
        this.emissive=emissive;
    }

    RenderType layer() {
        return emissive ? RenderType.entityTranslucentEmissive(texture,false) : RenderType.entityTranslucent(texture,false);
    }

    KnightClient.Mesh mesh(PoseStack pose,MultiBufferSource buffers,RenderType fallback) {
        if(RenderCompat.mode()!=RenderCompat.Mode.RTX_REMIX)
            return new KnightClient.Mesh(pose,buffers.getBuffer(fallback));
        return new KnightClient.Mesh(pose,buffers.getBuffer(layer()),true);
    }
}
