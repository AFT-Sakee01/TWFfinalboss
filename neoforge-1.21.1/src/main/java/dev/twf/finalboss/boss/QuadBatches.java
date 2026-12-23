package dev.twf.finalboss.boss;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;

/**
 * Keep each portable draw inside the 16-bit index range, even during the final volley.
 * Queue full pages until finish so all solid facets still precede additive light.
 */
final class QuadBatches {
    private static final int VERTICES=32768;
    private final ArrayList<MultiBufferSource.BufferSource> pages=new ArrayList<>();
    private final RenderType type;
    private VertexConsumer current;
    private int used,remaining;

    QuadBatches(RenderType type) { this.type=type; }

    VertexConsumer next() {
        if(remaining==0) {
            if(used==pages.size())
                pages.add(MultiBufferSource.immediate(new ByteBufferBuilder(VERTICES*type.format().getVertexSize())));
            current=pages.get(used++).getBuffer(type);
            remaining=VERTICES;
        }
        remaining--;
        return current;
    }

    void finish() {
        for(int i=0;i<used;i++) pages.get(i).endBatch(type);
        current=null;
        used=remaining=0;
    }
}
