package dev.twf.finalboss.boss;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/** Opt-in real framebuffer comparison in the isolated knightSmoke client, before loading a world. */
final class GpuEffectsCheck {
    private static final Vec3 CROWN=new Vec3(0,-9,38);
    private static final Fx.Frame FRAME=new Fx.Frame(List.of(new Fx.Shape(Fx.Kind.LAST_FIELD,
            CROWN.add(-182,-112,-224),CROWN.add(271,98,194),0,0)));
    private static final int WARMUP=12, SAMPLES=41;

    static void run(Minecraft mc) throws IOException {
        if(!GpuEffects.ready()) throw new AssertionError("Both instanced programs must load for this check");
        var projection=new Matrix4f(RenderSystem.getProjectionMatrix());
        var sorting=RenderSystem.getVertexSorting();
        boolean initial=KnightVisuals.GPU.get();
        var modelView=RenderSystem.getModelViewStack();
        modelView.pushPose();
        try {
            modelView.setIdentity();
            RenderSystem.applyModelViewMatrix();
            var target=mc.getMainRenderTarget();
            RenderSystem.setProjectionMatrix(new Matrix4f().perspective(1.2f,(float)target.width/target.height,.05f,512),
                    VertexSorting.DISTANCE_TO_ORIGIN);
            for(boolean salvo:new boolean[]{false,true}) {
                try(var mesh=sample(mc,salvo,false); var instanced=sample(mc,salvo,true)) {
                    compare(mesh,instanced,salvo?"salvo":"light");
                }
            }
        } finally {
            KnightVisuals.GPU.set(initial);
            modelView.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection,sorting);
            GpuEffects.release();
        }
    }

    private static NativeImage sample(Minecraft mc,boolean salvo,boolean gpu) throws IOException {
        KnightVisuals.GPU.set(gpu);
        Camera camera=new Camera();
        var pose=new PoseStack();
        pose.last().pose().lookAt(0,0,0,0,0,1,0,1,0);
        var buffers=mc.renderBuffers().bufferSource();
        var type=RenderType.debugQuads();
        var submit=new long[SAMPLES];
        var complete=new long[SAMPLES];
        for(int i=-WARMUP;i<SAMPLES;i++) {
            RenderSystem.depthMask(true);
            RenderSystem.clearColor(0,0,0,1);
            RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT|GL11.GL_DEPTH_BUFFER_BIT,Minecraft.ON_OSX);
            GL11.glFinish();
            long start=System.nanoTime();
            var m=new KnightClient.Mesh(pose,buffers.getBuffer(type));
            var g=new Radiance(camera,pose);
            if((g.gpu!=null)!=gpu) throw new AssertionError("Wrong render path");
            if(salvo) LastSalvoArt.draw(m,g,CROWN,Vec3.ZERO,500.35+i,1,FRAME);
            else {
                for(int j=0;j<512;j++) {
                    var p=new Vec3(j%32-15.5,j/32-7.5,17);
                    g.star(p,.13,0x70cdff,.93);
                    g.beam(p,p.add(.41,.23,.15),.13,0xff934d,.9);
                }
                g.ring(new Vec3(0,-2,17),7,.23,0xee47ff,.74);
                g.ring(new Vec3(0,2,17),2,.19,0xee47ff,.74);
                g.pool(new Vec3(0,-2,17),4,0xffaa44,.78);
                for(int j=0;j<192;j++) {
                    var velocity=new Vec3(.7*Math.cos(j*2.4),.34*Math.sin(j*.4),.3*Math.sin(j*2.4));
                    SpiritTrail.ember(g,new Vec3(0,2,12),velocity,0xffcc22,1.4+j%9,12);
                }
            }
            buffers.endBatch(type);
            g.finish();
            long sent=System.nanoTime();
            GL11.glFinish();
            if(i>=0) {
                submit[i]=sent-start;
                complete[i]=System.nanoTime()-start;
            }
        }
        Arrays.sort(submit);
        Arrays.sort(complete);
        String name=(salvo?"salvo":"light")+(gpu?"-gpu":"-mesh");
        LogUtils.getLogger().info("Knight GPU check {} median submission {} us, including GPU wait {} us",
                name,submit[SAMPLES/2]/1000,complete[SAMPLES/2]/1000);
        if(GL11.glGetError()!=GL11.GL_NO_ERROR) throw new AssertionError("OpenGL error in "+name);
        var pic=Screenshot.takeScreenshot(mc.getMainRenderTarget());
        pic.writeToFile(mc.gameDirectory.toPath().resolve(name+".png").toFile());
        return pic;
    }

    private static void compare(NativeImage mesh,NativeImage gpu,String name) {
        long difference=0,signal=0;
        for(int y=0;y<mesh.getHeight();y++) for(int x=0;x<mesh.getWidth();x++) {
            int a=mesh.getPixelRGBA(x,y),b=gpu.getPixelRGBA(x,y);
            for(int ch=0;ch<24;ch+=8) {
                signal+=a>>ch&255;
                difference+=Math.abs((a>>ch&255)-(b>>ch&255));
            }
        }
        double error=difference/(double)signal;
        LogUtils.getLogger().info("Knight GPU check {} normalized RGB error {}",name,error);
        if(signal<100000 || error>.15) throw new AssertionError("Missing or displaced "+name+" effects");
    }
}
