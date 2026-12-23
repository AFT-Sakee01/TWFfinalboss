package dev.twf.finalboss.boss;

import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/** Only the threatened pilot receives this cue. No state survives the incoming frame. */
final class HunterHud {
    private HunterHud() {}

    static void draw(Minecraft mc,GuiGraphics g,Fx.Shape s) {
        if(mc.player==null || s.width()==0) return;
        var d=s.a().subtract(mc.player.getBoundingBox().getCenter());
        // Use yaw alone for the compass. Looking straight up must not swap left and right.
        double turn=Mth.wrapDegrees(Math.toDegrees(Math.atan2(-d.x,d.z))
                -mc.gameRenderer.getMainCamera().getYRot());
        double horizontal=d.horizontalDistance();
        boolean vertical=horizontal<.5 || Math.abs(d.y)>horizontal*4;
        int count=(int)Math.round(Math.abs(s.width()));
        boolean rush=s.width()<0;
        int accent=rush?0xffff6258:0xff000000|(s.color()&0xffffff);
        String state=(rush?"急转":"追踪")+" ×"+count;
        String bearing;
        if(vertical) bearing=Math.abs(d.y)<.5?"近身":d.y>0?"正上方":"正下方";
        else {
            String side=turn<0?"左":"右";
            double angle=Math.abs(turn);
            bearing=angle<22.5?"前方":angle<67.5?side+"前":angle<112.5?"正"+side:angle<157.5?side+"后":"身后";
            if(Math.abs(d.y)>=1) bearing+=(d.y>0?" ↑":" ↓")+Math.round(Math.abs(d.y));
        }
        String distance=Math.round(d.length())+" 格";
        var font=mc.font;
        int width=34+font.width(state)+font.width(bearing)+font.width(distance);
        int x=(g.guiWidth()-width)/2;
        // Below the beacon and gate, above the crosshair and hit feedback.
        int mid=g.guiHeight()/2;
        int y=Math.max(Mth.clamp(mid-57,69,92)+19,mid-44);
        if(mid<130 && RangeClient.stats!=null) x=Math.max(3,g.guiWidth()/2+6-width);
        g.fill(x,y,x+width,y+16,rush?0xe62e0d19:0xd9091225);
        g.fill(x,y,x+2,y+16,accent);
        // The arrow points *towards* the incoming projectile. The altitude label is
        // independent of the horizontal compass, even when the missile is behind us.
        var pose=g.pose();
        pose.pushPose();
        pose.translate(x+11,y+8,0);
        pose.mulPose(Axis.ZP.rotationDegrees(vertical?(d.y<0?180f:0f):(float)turn));
        for(int i=0;i<5;i++) {
            g.fill(-i,-5+i,1-i,-3+i,accent);
            if(i!=0) g.fill(i,-5+i,i+1,-3+i,accent);
        }
        g.fill(0,-4,1,5,accent);
        pose.popPose();
        g.drawString(font,state,x+20,y+4,accent,false);
        g.drawString(font,bearing,x+25+font.width(state),y+4,0xfff1f6ff,false);
        g.drawString(font,distance,x+width-font.width(distance)-5,y+4,0xffffe6c4,false);
    }
}
