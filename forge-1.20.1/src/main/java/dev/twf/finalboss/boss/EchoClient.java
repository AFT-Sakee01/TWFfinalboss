package dev.twf.finalboss.boss;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Heads-up projection remains legible underground, even with particles turned off. */
@Mod.EventBusSubscriber(modid="twffinalboss",value=Dist.CLIENT)
public final class EchoClient {
    private static EchoNetwork.Frame state;
    static boolean active() { return state!=null && state.tick()>=0; }
    static EchoNetwork.Frame storm() {
        return active() && state.front()!=null && KnightVisuals.FOREST.get() ? state : null;
    }
    static float clock(float partial) {
        var level=Minecraft.getInstance().level;
        if(level==null || !active()) return 0;
        // Do not begin wave two with wave one's muzzle while a packet is in transit.
        int end=state.tick()<120?120:EchoPattern.END;
        float delta=Math.max(0,level.getGameTime()-received+partial);
        if (state.tick()<70 && state.front()!=null) {
            // Intro packets carry the boss's visual frame, not the flight time of a trophy.
            // Reconstruct the interval between successive syncs for a continuous storm.
            boolean finale=state.front().finalPhase();
            int base=0;
            while (EchoCast.frame(base+1,finale)<=state.tick()) base++;
            int tick=base+Mth.floor(delta);
            float frame=Mth.lerp(delta-Mth.floor(delta),EchoCast.frame(tick,finale),EchoCast.frame(tick+1,finale));
            return Math.min(end-.001f,frame);
        }
        return Math.min(end-.001f,state.tick()+delta);
    }
    private static ItemStack crest = ItemStack.EMPTY;
    private static long received;
    private static boolean pressed;
    private static float x, y, size;
    private static Vec3 origin;

    @Mod.EventBusSubscriber(modid="twffinalboss",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        @SubscribeEvent
        public static void bind(FMLClientSetupEvent e) {
            e.enqueueWork(() -> EchoNetwork.receive = EchoClient::receive);
        }
    }

    private static void receive(EchoNetwork.Frame frame) {
        var mc = Minecraft.getInstance();
        if (mc.level==null || mc.player==null) { state=null; return; }
        if (frame.tick()==-1) {
            // A realm cast can withdraw its mark just after the local rehearsal has started.
            if (state!=null && state.practice()==frame.practice()) state=null;
            return;
        }
        if (state==null || state.pattern()!=frame.pattern()) {
            var item = ForgeRegistries.ITEMS.getValue(ResourceLocation.fromNamespaceAndPath("twilightforest",frame.pattern().trophy));
            crest = item==null ? ItemStack.EMPTY : new ItemStack(item);
        }
        if(frame.front()==null && frame.tick()>0 && active() && frame.practice()==state.practice() && frame.pattern()==state.pattern()
                && state.tick()<=frame.tick() && state.front()!=null)
            frame=new EchoNetwork.Frame(frame.pattern(),frame.tick(),frame.rift(),frame.safety(),state.front(),frame.practice());
        received = mc.level.getGameTime();
        state = frame;
        origin = mc.player.position();
    }

    // A restrained colour shift reaches covered paths and caves without shortening sight range.
    @SubscribeEvent
    public static void fog(net.minecraftforge.client.event.ViewportEvent.ComputeFogColor e) {
        var cast=storm();
        if(cast==null || e.getCamera().getFluidInCamera()!=net.minecraft.world.level.material.FogType.NONE) return;
        int rgb=cast.front().tint(cast.pattern());
        float t=clock((float)e.getPartialTick());
        float strength=.13f*Mth.clamp(Math.min(t,EchoPattern.END-t)/14f,0f,1f);
        strength*=1+.46f*Mth.clamp(1-Math.min(Math.abs(100-t),Math.abs(160-t))/15,0,1);
        e.setRed(Mth.lerp(strength,e.getRed(),(rgb>>16&255)/255f));
        e.setGreen(Mth.lerp(strength,e.getGreen(),(rgb>>8&255)/255f));
        e.setBlue(Mth.lerp(strength,e.getBlue(),(rgb&255)/255f));
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { state=null; pressed=false; }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload e) {
        if (e.getLevel().isClientSide()) { state=null; pressed=false; }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase!=TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (!mc.options.keyUse.isDown()) pressed=false;
        if (state==null) return;
        if (mc.level==null || mc.player==null || !mc.player.isAlive()) { state=null; return; }
        long dt=mc.level.getGameTime()-received;
        if (dt<0 || dt> (state.tick()==-2?32:15)) { state=null; return; }
        if (state.tick()==-2 && dt<=12) {
            Fx.receive.accept(new Fx.Frame(List.of(new Fx.Shape(Fx.Kind.RING,origin,null,0x51FFB0,.39*dt))));
            var dust = new DustParticleOptions(new Vector3f(.22f,1,.62f),1.35f);
            for (int j=0;j<24;j++) {
                double a=j*Math.PI/12;
                mc.level.addParticle(dust,origin.x+.39*dt*Math.cos(a),origin.y+.2,origin.z+.39*dt*Math.sin(a),0,.04,0);
            }
        }
    }

    @SubscribeEvent
    public static void click(InputEvent.InteractionKeyMappingTriggered event) {
        if(RangeClient.stats!=null && RangeClient.stats.state()==RangeStats.SHOW) return;
        var mc=Minecraft.getInstance();
        if (state==null || state.tick()<0 || !event.isUseItem() || mc.gameMode==null || mc.player==null
                || mc.player.isSpectator()) return;
        boolean emptyPractice=state.practice() && mc.player.getMainHandItem().isEmpty();
        if (!emptyPractice && !EchoThrows.trophy(mc.player.getItemInHand(event.getHand()))) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        if (pressed) return;
        pressed=true;
        var p=mc.player;
        p.connection.send(new ServerboundMovePlayerPacket.Rot(p.getYRot(),p.getXRot(),p.onGround()));
        if (emptyPractice) {
            EchoNetwork.practiceThrow();
            return;
        }
        // Vanilla use sends the selected hand, without letting a container or a block consume this click.
        mc.gameMode.useItem(p,event.getHand());
    }

    @SubscribeEvent
    public static void project(RenderLevelStageEvent e) {
        if (e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES || state==null || state.rift()==null) return;
        var mc=Minecraft.getInstance();
        if (mc.player==null) return;
        var camera=e.getCamera();
        Vec3 delta=mc.player.getEyePosition(e.getPartialTick()).add(state.rift().scale(EchoThrows.DEPTH)).subtract(camera.getPosition());
        Vector3f view=delta.toVector3f().rotate(new Quaternionf(camera.rotation()).conjugate());
        var projection=e.getProjectionMatrix();
        Vector4f clip=projection.transform(new Vector4f(view,1));
        size=0;
        if (clip.w<=.1) return;
        x=clip.x/clip.w;
        y=clip.y/clip.w;
        if (Math.abs(x)<.94 && Math.abs(y)<.9) size=projection.m11()/clip.w;
    }

    // The portal shows the mounted knight's crest at the projected centre of the real hitbox.
    private static final String[] CREST={
        "      YY     Y ", "     GGGG    Y ", "     VYYV    G ", "     GGGG    G ",
        "  VVVVGGVV   G ", " VVVGYGGGYG  G ", "VVV GYGGGYGGGG ", " V  GGGGGG   G ",
        "   GGGGGGG VGG ", "  VGGGGGGGGGYGG", " VGYYYGGGGGGGGG", "V YGGGGGGGGG  G",
        "  GGG    GGG   ", "  GV      GG   ", "  Y       YG   "};

    private static void portal(GuiGraphics gui) {
        int w=gui.guiWidth(), h=gui.guiHeight();
        var mc=Minecraft.getInstance();
        if (size<=0) {
            if(!RangeClient.demo()) return;
            Vec3 d=state.rift();
            double yaw=Mth.wrapDegrees(Math.toDegrees(Math.atan2(-d.x,d.z))-mc.player.getYRot());
            String guide=Math.abs(yaw)>15 ? yaw<0?"← 裂隙在左":"裂隙在右 →" :
                    mc.player.getXRot()>-11?"↑ 抬头找裂隙":"↓ 低头找裂隙";
            gui.drawCenteredString(mc.font,guide,w/2,h/2+24,0xFFE2B7FF);
            return;
        }
        var pose=gui.pose();
        pose.pushPose();
        pose.translate((1+x)*w/2,(1-y)*h/2,0);
        float scale=Math.max(.83f,size*h/12);
        pose.scale(scale,scale,1);
        for (int j=-12;j<=12;j++) {
            int width=(int)Math.round(9*Math.sqrt(1-j*j/150.0));
            gui.fill(-width,j,width+1,j+1,0xF4BE74FF);
            if (Math.abs(j)<12) gui.fill(1-width,j,width,j+1,0xD31E1130);
        }
        for (int j=0;j<CREST.length;j++) for (int i=0;i<CREST[j].length();i++) {
            char code=CREST[j].charAt(i);
            if (code!=' ') gui.fill(i-7,j-7,i-6,j-6,code=='Y'?0xFFFFF3AC:code=='G'?0xFFFFAD3B:0xFFB275FF);
        }
        pose.popPose();
    }

    @SubscribeEvent
    public static void hud(RenderGuiOverlayEvent.Post e) {
        if(RangeClient.stats!=null && RangeClient.stats.state()==RangeStats.SHOW) return;
        var mc=Minecraft.getInstance();
        if (state==null || e.getOverlay()!=VanillaGuiOverlay.CROSSHAIR.type() || mc.player==null
                || mc.level==null || mc.options.hideGui) return;
        GuiGraphics gui=e.getGuiGraphics();
        if (state.tick()==-2) {
            if(RangeClient.demo()) gui.drawCenteredString(mc.font,"旧王的回响消散了",gui.guiWidth()/2,38,0xFF62FFAF);
            return;
        }
        if (state.rift()!=null) portal(gui);
        if(!RangeClient.demo()) return;
        String header=state.pattern().king+"的残影映在裂隙中";
        int w=mc.font.width(header)+32;
        int left=(gui.guiWidth()-w)/2,top=gui.guiHeight()-65;
        gui.fill(left,top,left+w,top+19,0x93160E2C);
        gui.renderItem(crest,left+3,top+1);
        gui.drawString(mc.font,header,left+23,top+6,state.safety()?0xFF98FFCF:0xFFFFD684);
    }
}
