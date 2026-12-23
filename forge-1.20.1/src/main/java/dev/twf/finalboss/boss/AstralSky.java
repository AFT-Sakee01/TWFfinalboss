package dev.twf.finalboss.boss;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.client.RenderCompat;
import java.io.IOException;
import java.util.Arrays;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;

/** Local-only, world-anchored sky. The vanilla projection, pose and fog are read-only. */
@Mod.EventBusSubscriber(modid=TwfFinalBoss.ID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class AstralSky {
    private static final BufferBuilder SKY = new BufferBuilder(256);
    private static final float[] weights = new float[4];
    private static ShaderInstance shader;
    private static float last = Float.NaN;

    private AstralSky() {}

    @SubscribeEvent
    public static void shaders(RegisterShadersEvent event) {
        // A reload retires the previous program even if the replacement fails.
        shader=null;
        if (RenderCompat.portable()) return;
        try {
            var program=new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(TwfFinalBoss.ID,"astral_sky"),
                    DefaultVertexFormat.POSITION);
            if (GL20.glGetProgrami(program.getId(),GL20.GL_LINK_STATUS)==GL11.GL_FALSE) {
                String message=GL20.glGetProgramInfoLog(program.getId());
                program.close();
                throw new IOException(message);
            }
            event.registerShader(program,registered -> shader=registered);
        } catch (IOException | RuntimeException ex) {
            LogUtils.getLogger().warn("Using the mesh sky after astral_sky failed to load",ex);
        }
    }

    static void clear() {
        Arrays.fill(weights,0);
        last=Float.NaN;
    }

    static void draw(RenderLevelStageEvent event,float time,int aspect,float fade) {
        if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_SKY || fade<=0) return;
        // A continuous bank of weights tolerates interrupted transitions and variable frame rates.
        float step=Float.isNaN(last) || time<last ? 1f : 1f-(float)Math.exp((last-time)*.355);
        last=time;
        for (int i=0;i<weights.length;i++) weights[i]+=((aspect==i+1?1f:0f)-weights[i])*step;
        Matrix4f view=new Matrix4f(event.getPoseStack().last().pose()).setTranslation(0,0,0);
        var storm=EchoClient.storm();
        float tick=storm==null?0:EchoClient.clock(event.getPartialTick());
        float strength=Mth.clamp(Math.min(tick,EchoPattern.END-tick)/12f,0,1);
        fade=Mth.clamp(fade,0f,1f);
        if (shader==null || RenderCompat.portable()) {
            MeshSky.draw(view,time*.05f,fade,weights,storm,tick,strength);
            return;
        }
        Matrix4f inverse=new Matrix4f(event.getProjectionMatrix()).mul(view).invert();
        shader.safeGetUniform("RayMatrix").set(inverse);
        shader.safeGetUniform("Aspect").set(weights[0],weights[1],weights[2],weights[3]);
        shader.safeGetUniform("ClockFade").set(time*.05f,fade);

        if(storm!=null) {
            var shared=storm.front();
            int hue=shared.tint(storm.pattern());
            shader.safeGetUniform("StormTint").set((hue>>16&255)/255f,(hue>>8&255)/255f,(hue&255)/255f,strength);
            shader.safeGetUniform("StormClock").set(tick,shared.finalPhase()?1f:0f,(float)storm.pattern().ordinal(),
                    (float)Math.toRadians(shared.yaw()));
        } else {
            shader.safeGetUniform("StormTint").set(0f,0f,0f,0f);
            shader.safeGetUniform("StormClock").set(0f,0f,0f,0f);
        }

        // Only one back-facing sky layer. Leave existing depth testing intact and never write Z.
        ShaderInstance old=RenderSystem.getShader();
        boolean blend=GL11.glIsEnabled(GL11.GL_BLEND);
        boolean write=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int src=GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dst=GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int srcA=GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), dstA=GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        int eq=GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB), eqA=GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
        try {
            RenderSystem.depthMask(false);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(() -> shader);
            SKY.begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION);
            SKY.vertex(-1,-1,0).endVertex();
            SKY.vertex(3,-1,0).endVertex();
            SKY.vertex(-1,3,0).endVertex();
            BufferUploader.drawWithShader(SKY.end());
        } finally {
            RenderSystem.setShader(() -> old);
            RenderSystem.depthMask(write);
            RenderSystem.blendFuncSeparate(src,dst,srcA,dstA);
            if (eq!=GL14.GL_FUNC_ADD || eqA!=GL14.GL_FUNC_ADD) GL20.glBlendEquationSeparate(eq,eqA);
            if (!blend) RenderSystem.disableBlend();
        }
    }
}
