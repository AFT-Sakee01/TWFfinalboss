package dev.twf.finalboss.boss;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.util.ArrayList;
import static net.minecraft.client.renderer.RenderStateShard.*;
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
    BOLT("bolt",true), WARD("ward",true), GARRISON("garrison",false);

    final ResourceLocation texture;
    private final boolean emissive;
    private final ArrayList<RenderType> pages=new ArrayList<>(),transparentPages=new ArrayList<>();

    RemixMaterial(String name,boolean emissive) {
        texture=name.equals("garrison") ? GarrisonModels.ATLAS : ResourceLocation.fromNamespaceAndPath(TwfFinalBoss.ID,"textures/entity/remix/"+name+".png");
        this.emissive=emissive;
    }

    RenderType layer() {
        if(this==GARRISON) return RenderType.entityCutout(texture);
        return emissive ? RenderType.entityTranslucentEmissive(texture,false) : RenderType.entityCutoutNoCull(texture,false);
    }

    KnightClient.Mesh mesh(PoseStack pose,MultiBufferSource buffers,RenderType fallback) {
        if(RenderCompat.mode()!=RenderCompat.Mode.RTX_REMIX)
            return new KnightClient.Mesh(pose,buffers.getBuffer(fallback));
        return new KnightClient.Mesh(pose,new Pages(buffers));
    }

    /**
     * NVIDIA's 1.21.1 CapturedEntityGeometry limits each consumer to 4096 vertices.
     * Keep the texture key constant and request a fresh layer at quad boundaries.
     * The provider keys consumers by RenderType, so reusing vanilla's memoized
     * entityTranslucent here would silently clip large models after face 1024.
     */
    final class Pages {
        private final MultiBufferSource buffers;
        private int opaque,blended;
        private RenderType currentLayer;
        private VertexConsumer current;

        Pages(MultiBufferSource buffers) { this.buffers=buffers; }

        VertexConsumer nextQuad(boolean transparent) {
            // In Remix a translucent entity layer sends even opaque armor through
            // unordered blending. Keep those facets on a cutout layer.
            transparent&=!emissive && RemixMaterial.this!=GARRISON;
            int quads=transparent?blended++:opaque++;
            RenderType layer=page(quads>>>10,transparent);
            if(layer!=currentLayer) {
                currentLayer=layer;
                current=buffers.getBuffer(layer);
            }
            return current;
        }
    }

    private RenderType page(int index,boolean transparent) {
        var cache=transparent?transparentPages:pages;
        if(cache.isEmpty()) cache.add(transparent?RenderType.entityTranslucent(texture,false):layer());
        if(index==cache.size()) {
            boolean cutout=!transparent && !emissive;
            var state=RenderType.CompositeState.builder()
                    .setTextureState(new TextureStateShard(texture,false,false))
                    .setShaderState(this==GARRISON ? RENDERTYPE_ENTITY_CUTOUT_SHADER
                            : cutout ? RENDERTYPE_ENTITY_CUTOUT_NO_CULL_SHADER
                            : emissive ? RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER : RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                    .setOverlayState(OVERLAY);
            if(this!=GARRISON) state.setCullState(NO_CULL);
            if(!cutout) state.setTransparencyState(TRANSLUCENT_TRANSPARENCY);
            if(emissive) state.setWriteMaskState(COLOR_WRITE);
            else state.setLightmapState(LIGHTMAP);
            cache.add(RenderType.create("twf_"+texture.getPath()+(transparent?"_alpha_":"_")+index,DefaultVertexFormat.NEW_ENTITY,
                    VertexFormat.Mode.QUADS,1536,true,!cutout,state.createCompositeState(this==GARRISON)));
        }
        return cache.get(index);
    }
}
