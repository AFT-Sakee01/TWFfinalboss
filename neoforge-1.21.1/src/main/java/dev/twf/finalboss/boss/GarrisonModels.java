package dev.twf.finalboss.boss;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.client.RenderCompat;
import net.minecraft.client.renderer.MultiBufferSource;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.*;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The field guide and the game share the same bind pose. See garrison/game-models.cjs. */
final class GarrisonModels {
    static final ResourceLocation ATLAS = ResourceLocation.fromNamespaceAndPath(TwfFinalBoss.ID,"textures/entity/garrison.png");
    private static final ResourceLocation DATA = ResourceLocation.fromNamespaceAndPath(TwfFinalBoss.ID,"models/entity/garrison.json");
    // Forge constructs all renderers against the same context, and replaces it on reload.
    private static final Map<EntityRendererProvider.Context,GarrisonModels> CACHE = new WeakHashMap<>();
    private final Map<GarrisonKind,Map<String,Face[]>> rigs = new EnumMap<>(GarrisonKind.class);

    static synchronized GarrisonModels load(EntityRendererProvider.Context context) {
        return CACHE.computeIfAbsent(context,GarrisonModels::new);
    }

    private GarrisonModels(EntityRendererProvider.Context context) {
        try (var input=context.getResourceManager().openAsReader(DATA)) {
            var shapes=JsonParser.parseReader(input).getAsJsonObject();
            for (var kind:GarrisonKind.values()) {
                var rig=new HashMap<String,Face[]>();
                var shape=shapes.getAsJsonObject(kind.name().toLowerCase(Locale.ROOT));
                for (var part:shape.entrySet()) {
                    var faces=new ArrayList<Face>();
                    for (var box:part.getValue().getAsJsonArray()) bake(faces,box.getAsJsonArray());
                    rig.put(part.getKey(),faces.toArray(Face[]::new));
                }
                rigs.put(kind,rig);
            }
        } catch (IOException ex) {
            throw new UncheckedIOException("Reading "+DATA,ex);
        }
    }

    // Outward winding for a right-handed, feet-at-zero model with +Z forward.
    private static final int[][] QUADS = {
        {1,0,2,3},{4,5,7,6},{0,1,5,4},{6,7,3,2},{0,4,6,2},{5,1,3,7}
    };
    private static void bake(List<Face> out, JsonArray box) {
        float x=box.get(0).getAsFloat(), y=box.get(1).getAsFloat(), z=box.get(2).getAsFloat();
        float w=box.get(3).getAsFloat()/2, h=box.get(4).getAsFloat()/2, d=box.get(5).getAsFloat()/2;
        Quaternionf rotation=new Quaternionf().rotationZYX(box.get(8).getAsFloat(),box.get(7).getAsFloat(),box.get(6).getAsFloat());
        int material=box.get(9).getAsInt(), tile=Math.abs(material)-1;
        float u=((tile&15)*16+.25f)/256, v=((tile>>4)*16+.25f)/256;
        Vector3f[] points=new Vector3f[8];
        for(int i=0;i<8;i++) points[i]=new Vector3f((i&1)==0?-w:w,(i&2)==0?-h:h,(i&4)==0?-d:d)
                .rotate(rotation).add(x,y,z);
        for(int[] q:QUADS) {
            var a=points[q[0]]; var b=points[q[1]]; var c=points[q[2]]; var e=points[q[3]];
            var n=new Vector3f(b).sub(a).cross(new Vector3f(e).sub(a)).normalize();
            out.add(new Face(a,b,c,e,n,u,v,material<0));
        }
    }

    private record Face(Vector3f a, Vector3f b, Vector3f c, Vector3f d, Vector3f normal,
                        float u, float v, boolean lit) {
        private static final float SPAN=15.5f/256;
        void draw(VertexConsumer out, PoseStack.Pose p, int light, int overlay, int tint) {
            vertex(out,p,a,u,v+SPAN,light,overlay,tint);
            vertex(out,p,b,u+SPAN,v+SPAN,light,overlay,tint);
            vertex(out,p,c,u+SPAN,v,light,overlay,tint);
            vertex(out,p,d,u,v,light,overlay,tint);
        }
        private void vertex(VertexConsumer out, PoseStack.Pose p, Vector3f point, float s, float t,
                            int light, int overlay, int tint) {
            out.addVertex(p,point.x,point.y,point.z).setColor(tint,tint,tint,255)
                    .setUv(s,t).setOverlay(overlay).setLight(light)
                    .setNormal(p,normal.x,normal.y,normal.z);
        }
    }

    /** One small frame object per visible mob. All cuboids and normals are baked on reload. */
    final class Frame {
        final PoseStack pose;
        private final Map<String,Face[]> rig;
        private final VertexConsumer out;
        private final RemixMaterial.Pages pages;
        private final int light;
        private final boolean hurt;

        Frame(GarrisonMob mob,PoseStack pose,MultiBufferSource buffers,int light) {
            this.pose=pose;
            var material=RemixMaterial.GARRISON;
            pages=RenderCompat.mode()==RenderCompat.Mode.RTX_REMIX?material.new Pages(buffers):null;
            out=pages==null?buffers.getBuffer(material.layer()):null;
            this.rig=rigs.get(mob.kind());
            this.hurt=mob.hurtTime>0 || mob.deathTime>0;
            this.light=LightTexture.pack(Math.max(10,LightTexture.block(light)),LightTexture.sky(light));
        }
        void draw(String name) { draw(name,0); }
        // A negative charge dims only self-illuminated inlays. Positive charge
        // ramps the entire part to full light and flashes the polished edges.
        void draw(String name,double charge) {
            var p=pose.last();
            int shade=(int)(255*Math.max(.18,1+Math.min(0,charge)));
            int overlay=OverlayTexture.pack((float)Math.min(.56,Math.max(0,charge)*.56),hurt);
            int base=charge>0 ? LightTexture.pack(Math.max(LightTexture.block(light),10+(int)(5*Math.min(1,charge))),
                    LightTexture.sky(light)) : light;
            for (Face f:rig.get(name)) f.draw(pages==null?out:pages.nextQuad(false),p,f.lit?LightTexture.FULL_BRIGHT:base,overlay,f.lit?shade:255);
        }
    }
}
