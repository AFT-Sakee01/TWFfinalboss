package dev.twf.finalboss.boss;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

/** Check vertex layout, layer paging and, when installed, the official renderer's actual consumer. */
final class RemixMeshCheck {
    static void run(Minecraft client) {
        for(var material:RemixMaterial.values()) {
            var specular=material.texture.withPath(path->path.replace(".png","_s.png"));
            if(client.getResourceManager().getResource(material.texture).isEmpty()
                    || client.getResourceManager().getResource(specular).isEmpty())
                throw new AssertionError("Missing material "+material);
            inspect(material);
        }
        int knightVertices=countKnight();
        LogUtils.getLogger().info("Knight RTX materials, normals and 4096-vertex layer paging verified, flying knight {} vertices",knightVertices);
        if(ModList.get().isLoaded("rtx_remix_renderer") || Boolean.getBoolean("twffinalboss.remixProviderCheck"))
            officialCapture(knightVertices);
    }

    private static void geometry(RemixMaterial material,MultiBufferSource buffers) {
        var pose=new PoseStack();
        pose.scale(2,3,4);
        var mesh=material.mesh(pose,buffers,RenderType.debugQuads());
        for(int i=0;i<171;i++) mesh.box(i,0,0,1,1,1,0xffbadaff);
        mesh.quad(Vec3.ZERO,new Vec3(1,0,0),new Vec3(0,1,0),Vec3.ZERO,0xff00ff00);
    }

    private static void inspect(RemixMaterial material) {
        var builders=new ArrayList<BufferBuilder>();
        var layers=new IdentityHashMap<RenderType,Boolean>();
        try(var first=new ByteBufferBuilder(4096*36); var second=new ByteBufferBuilder(1024)) {
            geometry(material,layer->{
                if((builders.isEmpty() && layer!=material.layer()) || layers.put(layer,true)!=null
                        || layer.format()!=DefaultVertexFormat.NEW_ENTITY || layer.mode()!=VertexFormat.Mode.QUADS)
                    throw new AssertionError("Wrong or repeated capture layer for "+material);
                var builder=new BufferBuilder(builders.isEmpty()?first:second,layer.mode(),layer.format());
                builders.add(builder);
                return builder;
            });
            if(builders.size()!=2) throw new AssertionError("Incorrect capture page count for "+material);
            for(int page=0;page<2;page++) try(var rendered=builders.get(page).buildOrThrow()) {
                var bytes=rendered.vertexBuffer().order(java.nio.ByteOrder.nativeOrder());
                int stride=DefaultVertexFormat.NEW_ENTITY.getVertexSize(),count=page==0?4096:12;
                if(bytes.remaining()!=count*stride) throw new AssertionError("Missing vertices");
                for(int i=0;i<count;i++) {
                    int start=i*stride;
                    if(bytes.getInt(start+24)!=OverlayTexture.NO_OVERLAY || bytes.getInt(start+28)!=LightTexture.FULL_BRIGHT
                            || bytes.getFloat(start+16)!=(i%4==1||i%4==2?1:0)
                            || bytes.getFloat(start+20)!=(i%4<2?1:0))
                        throw new AssertionError("Missing light or UVs at vertex "+i);
                    int x=bytes.get(start+32),y=bytes.get(start+33),z=bytes.get(start+34);
                    if(x*x+y*y+z*z<126*126) throw new AssertionError("Non-unit face normal for "+material);
                }
            }
        }
    }

    private static void flyingKnight(MultiBufferSource buffers) {
        var mesh=RemixMaterial.KNIGHT.mesh(new PoseStack(),buffers,RenderType.debugQuads());
        Firmament.draw(mesh,13,Celestial.STARS,true,false);
        KnightModel.draw(mesh,13,true,false,Celestial.STARS);
    }

    private static int countKnight() {
        var storage=new ArrayList<ByteBufferBuilder>();
        var builders=new IdentityHashMap<RenderType,BufferBuilder>();
        try {
            flyingKnight(type->builders.computeIfAbsent(type,layer->{
                var bytes=new ByteBufferBuilder(4096*DefaultVertexFormat.NEW_ENTITY.getVertexSize());
                storage.add(bytes);
                var builder=new BufferBuilder(bytes,layer.mode(),layer.format());
                return builder;
            }));
            int total=0;
            for(var builder:builders.values()) try(var mesh=builder.buildOrThrow()) {
                int n=mesh.drawState().vertexCount();
                if(n>4096 || n%4!=0) throw new AssertionError("Knight page truncated or misaligned");
                total+=n;
            }
            if(total<=4096) throw new AssertionError("Knight model missing");
            return total;
        } finally {
            storage.forEach(ByteBufferBuilder::close);
        }
    }

    private static void officialCapture(int knightVertices) {
        try {
            String pkg="com.nvidia.rtxremix.minecraft.entity.";
            var provider=Class.forName(pkg+"RemixVertexConsumerProvider");
            var context=Class.forName(pkg+"EntityRenderContext");
            var buffers=(MultiBufferSource)provider.getConstructor().newInstance();
            var ctx=context.getMethod("get").invoke(null);
            for(var material:RemixMaterial.values()) {
                context.getMethod("begin",boolean.class).invoke(ctx,true);
                try {
                    provider.getMethod("beginEntity").invoke(buffers);
                    geometry(material,buffers);
                    var result=(List<?>)provider.getMethod("endEntity").invoke(buffers);
                    if(result.size()!=2) throw new AssertionError("Remix skipped "+material);
                    for(int i=0;i<2;i++) {
                        var layer=result.get(i);
                        int n=(int)layer.getClass().getMethod("vertexCount").invoke(layer);
                        if(n!=(i==0?4096:12)) throw new AssertionError("Remix truncated "+material);
                    }
                } finally {
                    context.getMethod("end").invoke(ctx);
                }
            }
            context.getMethod("begin",boolean.class).invoke(ctx,true);
            try {
                provider.getMethod("beginEntity").invoke(buffers);
                flyingKnight(buffers);
                var result=(List<?>)provider.getMethod("endEntity").invoke(buffers);
                int total=0;
                for(var layer:result) total+=(int)layer.getClass().getMethod("vertexCount").invoke(layer);
                if(total!=knightVertices)
                    throw new AssertionError("Remix captured "+total+" of "+knightVertices+" knight vertices");
                LogUtils.getLogger().info("Official RTX Remix vertex provider captured all six materials and overflow pages, flying knight {} vertices across {} layers",total,result.size());
            } finally {
                context.getMethod("end").invoke(ctx);
            }
        } catch(ReflectiveOperationException e) {
            throw new AssertionError("Official Remix capture provider check failed",e);
        }
    }
}
