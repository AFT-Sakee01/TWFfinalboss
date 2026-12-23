package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import java.lang.reflect.Method;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import org.lwjgl.glfw.GLFW;

import static java.lang.Math.*;

/** Opt-in only. The pilot uses normal local-player movement and the same
 * incoming damage scoreboard as free demo. Neither driver can change a hit. */
@Mod.EventBusSubscriber(modid=TwfFinalBoss.ID,value=Dist.CLIENT)
public final class DemoPilot {
    static final KeyMapping CONTROL=new KeyMapping("天启演示 · 接管或自动躲避",GLFW.GLFW_KEY_V,"key.categories.misc");
    static final KeyMapping CAMERA=new KeyMapping("天启演示 · 第一人称或跟拍",GLFW.GLFW_KEY_C,"key.categories.misc");
    static final KeyMapping TOGGLE=new KeyMapping("天启演示 · 稻草人或自由观察",GLFW.GLFW_KEY_P,"key.categories.misc");
    private static CameraType original;
    private static DemoDodge dodge=new DemoDodge();
    private static boolean auto,flightBefore;
    private static int entity=-1,generation,hit,taken;
    private static Vec3 eye,oldEye,focus,oldFocus;
    private static Method position,rotation;
    private static boolean noCamera;
    static boolean active() { return original!=null; }
    static boolean automatic() { return active() && auto; }
    static void receive(Fx.Frame frame) {
        if(RangeClient.stats!=null && RangeClient.stats.state()==RangeStats.DEMO) dodge.receive(frame);
    }
    private static boolean allowed(RangeStats s) {
        var mc=Minecraft.getInstance();
        return s!=null && s.state()==RangeStats.DEMO && s.control() && s.timer()>0
                && mc.player!=null && mc.player.isCreative() && mc.hasSingleplayerServer();
    }
    static void session(RangeStats s) {
        if(active() && (!allowed(s) || entity!=s.entity() || generation!=s.generation())) stop();
        if(active() && s.taken()>taken) hit=10;
        taken=s.taken();
    }
    static void start() {
        var mc=Minecraft.getInstance();
        var s=RangeClient.stats;
        if(active() || !allowed(s)) return;
        entity=s.entity(); generation=s.generation();
        original=mc.options.getCameraType();
        flightBefore=mc.player.getAbilities().flying;
        auto=true;
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        com.mojang.logging.LogUtils.getLogger().info("Knight pilot following {}",entity);
    }
    static void stop() {
        var mc=Minecraft.getInstance();
        if(active()) {
            mc.options.setCameraType(original);
            if(mc.player!=null && mc.player.isCreative() && mc.player.onGround()) flight(mc.player,flightBefore);
        }
        entity=-1;
        original=null;
        auto=false;
        eye=oldEye=focus=oldFocus=null;
        hit=0;
        dodge=new DemoDodge();
    }
    private static void flight(LocalPlayer p,boolean enabled) {
        var a=p.getAbilities();
        if(a.mayfly && a.flying!=enabled) {
            a.flying=enabled;
            p.onUpdateAbilities();
        }
    }
    static void control() {
        if(!active()) return;
        auto=!auto;
        eye=null;
        com.mojang.logging.LogUtils.getLogger().info("Knight pilot control {}",auto?"auto":"manual");
    }
    static void camera() {
        if(!active()) return;
        var opt=Minecraft.getInstance().options;
        opt.setCameraType(opt.getCameraType().isFirstPerson()?CameraType.THIRD_PERSON_BACK:CameraType.FIRST_PERSON);
        eye=null;
    }
    private static ApocalypseKnight rider(Minecraft mc) {
        return mc.level!=null && mc.level.getEntity(entity) instanceof ApocalypseKnight k?k:null;
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if(e.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        if(active() && !allowed(RangeClient.stats)) stop();
        while(TOGGLE.consumeClick()) if(mc.screen==null) { if(active()) stop(); else start(); }
        while(CONTROL.consumeClick()) if(mc.screen==null) control();
        while(CAMERA.consumeClick()) if(mc.screen==null) camera();
        if(!active() || mc.isPaused()) return;
        if(hit>0) hit--;
        if(!auto) return;
        var k=rider(mc);
        if(k==null) return;
        var p=mc.player;
        Vec3 subject=p.position().add(0,1.2,0), target=k.position().add(0,1.65,0);
        Vec3 aim=target.subtract(p.getEyePosition());
        float yaw=(float)toDegrees(atan2(-aim.x,aim.z));
        float pitch=(float)-toDegrees(atan2(aim.y,aim.horizontalDistance()));
        if(aim.horizontalDistance()>.75) p.setYRot(Mth.approachDegrees(p.getYRot(),yaw,13));
        p.setXRot(Mth.approachDegrees(p.getXRot(),Mth.clamp(pitch,-69,69),9));
        Vec3 front=Vec3.directionFromRotation(0,p.getYRot());
        double span=subject.distanceTo(target), t=p.tickCount*.026;
        double pull=Mth.clamp((span-4)/28.,0,1);
        Vec3 cam=subject.subtract(front.scale(5.7+6*pull)).add(front.cross(new Vec3(0,1,0))
                .scale(2.3+1.55*sin(t))).add(0,2.55+3.3*pull+.46*cos(t*.76),0);
        Vec3 look=subject.lerp(target,min(.40,6/max(1,span))).add(0,.35,0);
        boolean cut=eye==null || eye.distanceToSqr(cam)>27*27;
        oldEye=cut?cam:eye;
        oldFocus=cut?look:focus;
        eye=oldEye.lerp(cam,.23);
        focus=oldFocus.lerp(look,.32);
    }
    @SubscribeEvent public static void steer(MovementInputUpdateEvent e) {
        var mc=Minecraft.getInstance();
        if(!automatic() || !allowed(RangeClient.stats) || mc.player!=e.getEntity() || mc.isPaused()) return;
        var k=rider(mc);
        if(k==null) return;
        var p=mc.player;
        int phase=RangeClient.stats.timer();
        Vec3 v=dodge.step(p,k,phase);
        var input=e.getInput();
        input.leftImpulse=input.forwardImpulse=0;
        input.up=input.down=input.left=input.right=input.jumping=input.shiftKeyDown=false;
        boolean air=phase>=4 || dodge.needsLift(p);
        flight(p,air);
        p.setDeltaMovement(v.x,air?v.y:p.getDeltaMovement().y,v.z);
    }
    @SubscribeEvent public static void body(RenderPlayerEvent.Pre e) {
        var mc=Minecraft.getInstance();
        if(!active() || e.getEntity()!=mc.player || mc.options.getCameraType().isFirstPerson()) return;
        e.setCanceled(true);
        StrawManModel.pilot(e,Mth.clamp((hit-e.getPartialTick())*.1f,0,1));
    }
    @SubscribeEvent public static void view(ViewportEvent.ComputeCameraAngles e) {
        var mc=Minecraft.getInstance();
        if(!automatic() || noCamera || eye==null || mc.level==null || mc.player==null
                || mc.options.getCameraType()!=CameraType.THIRD_PERSON_BACK) return;
        float t=(float)e.getPartialTick();
        Vec3 anchor=mc.player.getPosition(t).add(0,1.36,0);
        Vec3 to=oldEye.lerp(eye,t);
        var ray=mc.level.clip(new ClipContext(anchor,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,mc.player));
        if(ray.getType()!=HitResult.Type.MISS)
            to=ray.getLocation().subtract(to.subtract(anchor).normalize().scale(.38));
        Vec3 d=oldFocus.lerp(focus,t).subtract(to);
        float yaw=(float)toDegrees(atan2(-d.x,d.z)), pitch=(float)-toDegrees(atan2(d.y,d.horizontalDistance()));
        try {
            if(position==null) {
                position=ObfuscationReflectionHelper.findMethod(Camera.class,"m_90581_",Vec3.class);
                rotation=ObfuscationReflectionHelper.findMethod(Camera.class,"m_90572_",float.class,float.class);
            }
            position.invoke(e.getCamera(),to);
            rotation.invoke(e.getCamera(),yaw,pitch);
            e.setYaw(yaw);
            e.setPitch(pitch);
        } catch(ReflectiveOperationException | RuntimeException ex) {
            noCamera=true;
            com.mojang.logging.LogUtils.getLogger().warn("Using vanilla third person in the pilot demo",ex);
        }
    }
    private static String key(KeyMapping k) { return k.getTranslatedKeyMessage().getString(); }
    static void hud(GuiGraphics g,Font f,int width,RangeStats s,int hitTime) {
        String mode=auto?"自动躲避":"手动控制";
        String lens=Minecraft.getInstance().options.getCameraType().isFirstPerson()?"第一人称":auto?"自动跟拍":"第三人称";
        String header=mode+"  ·  "+lens;
        String count=(s.timer()==6?"终局":RangeClient.PHASE[s.timer()-1])+"   受击 "+s.taken()+" 次";
        String a=key(CONTROL)+(auto?" 接管":" 自动")+"   "+key(CAMERA)+" 视角";
        String b=key(TOGGLE)+" 自由观察   "+key(RangeClient.OPEN)+" 面板";
        int top=width<474?42:7;
        int left=max(f.width(header),f.width(count))+18,right=max(f.width(a),f.width(b))+12;
        g.fill(6,top,6+left,top+32,0xd0081325);
        g.fill(6,top,8,top+32,auto?RangeClient.ICE:RangeClient.GOLD);
        g.drawString(f,header,14,top+5,auto?RangeClient.ICE:RangeClient.GOLD,false);
        g.drawString(f,count,14,top+18,hitTime>0?RangeClient.HIT:RangeClient.TEXT,false);
        g.fill(width-right-6,top,width-6,top+32,0xd0081325);
        g.drawString(f,a,width-right,top+5,RangeClient.GOLD,false);
        g.drawString(f,b,width-right,top+18,RangeClient.TEXT,false);
    }
}
