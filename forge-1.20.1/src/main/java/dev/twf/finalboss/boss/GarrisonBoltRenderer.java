package dev.twf.finalboss.boss;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

final class GarrisonBoltRenderer extends EntityRenderer<GarrisonBolt> {
    GarrisonBoltRenderer(EntityRendererProvider.Context context){super(context);}
    @Override public ResourceLocation getTextureLocation(GarrisonBolt e){return RemixMaterial.BOLT.texture;}
    @Override public void render(GarrisonBolt e,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
        var m=RemixMaterial.BOLT.mesh(pose,buffers,RenderType.debugQuads());
        Vec3 d=e.getDeltaMovement().normalize(),side=d.cross(new Vec3(0,1,0)).normalize(),up=d.cross(side);
        int color=e.tint();
        m.beam(d.scale(-1.05),Vec3.ZERO,.065,color&0x69ffffff);
        m.beam(d.scale(-.57),d.scale(.08),.048,0xfffdf3ff);
        for(int i=0;i<4;i++){
            double a=(e.tickCount+partial)*.32+i*Math.PI/2;
            var tip=side.scale(Math.sin(a)*.16).add(up.scale(Math.cos(a)*.16)).subtract(d.scale(.22));
            m.beam(d.scale(.09),tip,.027,color);
            m.beam(tip,d.scale(-.52),.022,color);
        }
    }
}
