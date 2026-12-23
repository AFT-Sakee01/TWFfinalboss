package dev.twf.finalboss.boss;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

final class GarrisonRenderer extends EntityRenderer<GarrisonMob> {
    private final GarrisonModels models;

    GarrisonRenderer(EntityRendererProvider.Context context) {
        super(context);
        models=GarrisonModels.load(context);
    }

    @Override public ResourceLocation getTextureLocation(GarrisonMob m) {
        return GarrisonModels.ATLAS;
    }

    @Override public void render(GarrisonMob m,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light) {
        if(m.suspended()) return;
        shadowRadius=m.getBbWidth()*.52f;
        if(!m.isInvisible()) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(-yaw));
            float k=1/16f;
            if(m.deathTime>0) {
                float fall=Mth.clamp((m.deathTime+partial)/16,0,1);
                pose.translate(0,m.getBbWidth()*.36*fall,0);
                pose.mulPose(Axis.ZP.rotationDegrees(86*fall*fall));
                k*=1-.64f*fall*fall*fall;
            }
            pose.scale(k,k,k);
            var out=buffers.getBuffer(RenderType.entityCutout(getTextureLocation(m)));
            new GarrisonModelPose(models.new Frame(m,pose,out,light),m,yaw,partial).draw();
            pose.popPose();
            if(m.deathTime==0) GarrisonFx.render(m,partial,pose,buffers);
        }
        super.render(m,yaw,partial,pose,buffers,light);
    }
}
