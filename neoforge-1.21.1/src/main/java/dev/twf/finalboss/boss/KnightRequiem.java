package dev.twf.finalboss.boss;

import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** A winner sees the last pose break apart even after tracking/flight ends.
 * This is a visual continuation of the model and owns no gameplay state. */
final class KnightRequiem {
    private static KnightRequiem current;
    private final Vec3[] leading=new Vec3[DyingStar.LEADING];
    private final Vec3 feet;
    private final float yaw;
    private final int result;
    private final long start;
    private KnightRequiem(Fx.Shape cue,long tick) {
        feet=cue.a();
        yaw=(float)cue.width();
        result=cue.color()>>3;
        start=tick;
        for(int i=0;i<leading.length;i++) leading[i]=DyingStar.velocity(i);
    }
    static void clear() { current=null; }
    static Vec3 roof() { return current==null?null:current.feet; }
    static boolean sky(long now) { return current!=null && now-current.start<53; }
    static boolean active() { return current!=null; }

    static void receive(Fx.Frame frame,long tick) {
        if(frame.scene()!=null && frame.scene().radius()>0) clear();
        for(var cue:frame.shapes()) if(cue.kind()==Fx.Kind.NOVA) {
            int index=cue.color()&7;
            if(index==0) current=new KnightRequiem(cue,tick);
            if(current!=null && index<DyingStar.LEADING)
                current.leading[index]=cue.b().subtract(cue.a());
        }
    }
    private void sound(SoundEvent sound,float pitch,float volume) {
        var mc=Minecraft.getInstance();
        Vec3 camera=mc.gameRenderer.getMainCamera().getPosition();
        Vec3 at=camera.add(feet.add(0,1.6,0).subtract(camera).normalize().scale(3));
        mc.level.playLocalSound(at.x,at.y,at.z,sound,SoundSource.HOSTILE,volume,pitch,false);
    }
    static void tick(long now) {
        var mc=Minecraft.getInstance();
        if(current==null) return;
        int age=(int)(now-current.start);
        if(mc.level==null || age>=DyingStar.END) { clear(); return; }
        switch(age) {
            case 2 -> current.sound(SoundEvents.RESPAWN_ANCHOR_CHARGE,.55f,.74f);
            case 13 -> current.sound(SoundEvents.GLASS_BREAK,.65f,.78f);
            case DyingStar.BURST -> {
                current.sound(SoundEvents.GENERIC_EXPLODE.value(),.55f,1.15f);
                current.sound(SoundEvents.TRIDENT_THUNDER.value(),1.18f,.62f);
            }
            case DyingStar.BURST+5 -> current.sound(SoundEvents.ENDER_DRAGON_FLAP,.63f,.75f);
            case DyingStar.BURST+21 -> {
                current.sound(SoundEvents.BELL_BLOCK,.83f,1.1f);
                int result=current.result;
                String text=result<0?"§b30 秒生存演示完成":result==0?"§b30 秒生存训练完成":
                        "§f存活 "+result+" 人  ·  最终高塔已攻克";
                mc.gui.setSubtitle(Component.literal(text));
                mc.gui.setTitle(Component.literal("§6终钟已息"));
            }
            case 57 -> current.sound(SoundEvents.AMETHYST_BLOCK_CHIME,1.25f,.8f);
        }
    }
    static void draw(KnightClient.Mesh m,Radiance g,Vec3 eye,long tick,float partial) {
        var q=current;
        if(q==null) return;
        float age=tick-q.start+partial;
        Vec3 position=q.feet.subtract(eye);
        if(age<DyingStar.BURST) {
            m.p.pushPose();
            m.p.translate(position.x,position.y,position.z);
            m.p.mulPose(Axis.YP.rotationDegrees(-q.yaw-90));
            KnightModel.fallen(m,KnightRite.COLLAPSE+age);
            m.p.popPose();
        }
        DyingStarArt.draw(m,g,position,age,q.leading);
    }
}
