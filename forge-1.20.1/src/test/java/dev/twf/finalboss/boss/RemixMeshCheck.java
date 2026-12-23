package dev.twf.finalboss.boss;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;

/** Inspect what an entity capture provider actually receives. Runs without the external renderer. */
final class RemixMeshCheck {
    static void run(Minecraft client) {
        for(var material:RemixMaterial.values()) {
            if(client.getResourceManager().getResource(material.texture).isEmpty())
                throw new AssertionError("Missing material "+material);
            var buffer=new BufferBuilder(2048);
            var pose=new PoseStack();
            pose.scale(2,3,4);
            var mesh=material.mesh(pose,layer->{
                if(layer!=material.layer() || layer.format()!=DefaultVertexFormat.NEW_ENTITY
                        || layer.mode()!=VertexFormat.Mode.QUADS) throw new AssertionError("Wrong layer for "+material);
                buffer.begin(layer.mode(),layer.format());
                return buffer;
            },RenderType.debugQuads());
            mesh.box(0,0,0,1,1,1,0xffbadaff);
            mesh.quad(Vec3.ZERO,new Vec3(1,0,0),new Vec3(0,1,0),Vec3.ZERO,0xff00ff00);
            var rendered=buffer.end();
            try {
                var bytes=rendered.vertexBuffer().order(java.nio.ByteOrder.nativeOrder());
                int stride=DefaultVertexFormat.NEW_ENTITY.getVertexSize();
                if(bytes.remaining()!=28*stride) throw new AssertionError("Missing vertices");
                for(int i=0;i<28;i++) {
                    int start=i*stride;
                    if(bytes.getInt(start+24)!=OverlayTexture.NO_OVERLAY || bytes.getInt(start+28)!=LightTexture.FULL_BRIGHT
                            || bytes.getFloat(start+16)!=(i%4==1||i%4==2?1:0)
                            || bytes.getFloat(start+20)!=(i%4<2?1:0))
                        throw new AssertionError("Missing light or UVs at vertex "+i);
                    int x=bytes.get(start+32),y=bytes.get(start+33),z=bytes.get(start+34);
                    if(x*x+y*y+z*z<126*126) throw new AssertionError("Non-unit face normal for "+material);
                }
            } finally { rendered.release(); }
        }
    }
}
