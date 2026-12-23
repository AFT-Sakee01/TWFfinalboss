package dev.twf.finalboss.boss;

import com.mojang.logging.LogUtils;
import com.mojang.math.Axis;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.world.phys.Vec3;
import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.client.RenderCompat;
import dev.twf.finalboss.client.RenderCompatCheck;
import java.io.File;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.RenderType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=TwfFinalBoss.ID,value=Dist.CLIENT)
public final class KnightClientSmoke {
    private static int renders;
    private static final boolean MOVIE=Boolean.getBoolean("twffinalboss.knightTurntable");
    private static final int FRAMES=360;
    @SubscribeEvent public static void check(ScreenEvent.Render.Post event) throws IOException {
        if (!Boolean.getBoolean("twffinalboss.knightSmoke")) return;
        var client=Minecraft.getInstance();
        int end=MOVIE?FRAMES+4:9;
        if (client.getOverlay()!=null || ++renders<5 || renders>end) return;
        int frame=renders-5;
        if(frame==0) {
            RenderCompatCheck.run();
            if(RenderCompat.portable()) {
                if(GpuEffects.ready() || GpuEffects.begin()!=null || !RenderCompat.useParticlePass())
                    throw new AssertionError("Portable client attempted a GL pass");
                for(String shader:new String[]{"astral_sky","knight_light","knight_crystal"})
                    if(client.gameRenderer.getShader("twffinalboss:"+shader)!=null)
                        throw new AssertionError("Unexpected custom shader "+shader);
                if(RenderCompat.mode()==RenderCompat.Mode.RTX_REMIX) RemixMeshCheck.run(client);
                LogUtils.getLogger().info("Knight portable rendering verified for {}",RenderCompat.mode());
            }
            if(Boolean.getBoolean("twffinalboss.knightGpuCheck")) {
                event.getGuiGraphics().flush();
                GpuEffectsCheck.run(client);
            }
            for(var state:KnightRegistry.YELLOW_FIELD.get().getStateDefinition().getPossibleStates()) {
                var model=client.getBlockRenderer().getBlockModel(state);
                if(model==client.getModelManager().getMissingModel() ||
                        !model.getParticleIcon().contents().name().getPath().equals("block/yellow_stained_glass"))
                    throw new AssertionError("Missing yellow checkpoint model for "+state);
            }
            LogUtils.getLogger().info("Yellow checkpoint field models loaded");
        }
        boolean solo=MOVIE || renders>=6;
        int power=MOVIE?frame/90:Math.max(0,renders-6);
        var gui=event.getGuiGraphics();
        int w=gui.guiWidth(),h=gui.guiHeight();
        gui.flush();
        RenderSystem.clearColor(.059f,.049f,.12f,1);
        RenderSystem.clear(16640,Minecraft.ON_OSX);
        gui.fillGradient(0,0,w,h,0xff090917,0xff272249);
        gui.flush();
        RenderSystem.clear(256,Minecraft.ON_OSX);
        var poses=gui.pose();
        var type=RenderCompat.mode()==RenderCompat.Mode.RTX_REMIX?RemixMaterial.KNIGHT.layer():RenderType.debugQuads();
        var buffers=client.renderBuffers().bufferSource();
        var m=RemixMaterial.KNIGHT.mesh(poses,buffers,RenderType.debugQuads());
        for (int i=0;i<(solo?1:2);i++) {
            poses.pushPose();
            float angle=MOVIE?-50-frame:solo?-26:i==0?-50:-137;
            double anchor=MOVIE?.5-.047*Math.cos(Math.toRadians(angle)):solo?.447:i==0?.238:.766;
            poses.translate(w*anchor,h*(solo?.858:.776),60);
            float unit=h*(solo?.145f:.113f);
            poses.scale(unit,-unit,unit);
            float t=MOVIE?13+frame*(20f/30):i==0?13:11;
            int state=solo?power:i==0?1:2;
            boolean airborne=MOVIE?power>0:i==0;
            Firmament.draw(m,t,state,airborne,false);
            poses.mulPose(Axis.XP.rotationDegrees(solo?6:10));
            poses.mulPose(Axis.YP.rotationDegrees(angle));
            m.ring(new Vec3(0,-.19,0),2.44,.04,0xffaf83eb);
            m.ring(new Vec3(0,-.19,0),2.27,.027,0xff9774c9);
            for(int j=0;j<32;j++) {
                double a=j*Math.PI/16;
                m.box(Math.cos(a)*2.35,-.19,Math.sin(a)*2.35,.09,j%4==0?.25:.07,.09,0xff74d8fe);
            }
            KnightModel.draw(m,t,airborne,false,state);
            poses.popPose();
        }
        buffers.endBatch(type);
        try (var pic=Screenshot.takeScreenshot(client.getMainRenderTarget())) {
            String path=MOVIE?String.format(java.util.Locale.ROOT,"turntable/pose-%03d.png",frame):
                new String[]{"knight.png","charge.png","sun.png","moon.png","stars.png"}[frame];
            if (MOVIE && frame==0) java.nio.file.Files.createDirectories(client.gameDirectory.toPath().resolve("turntable"));
            pic.writeToFile(new File(client.gameDirectory,path));
        }
        if (renders<end) return;
        LogUtils.getLogger().info("Knight client render completed");
        client.stop();
    }
}
