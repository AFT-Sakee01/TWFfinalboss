package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import java.util.Locale;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import static dev.twf.finalboss.boss.RangeStats.*;

@Mod.EventBusSubscriber(modid=TwfFinalBoss.ID,value=Dist.CLIENT)
public final class RangeClient {
    static final KeyMapping OPEN=new KeyMapping("天启靶场 · 招式面板",GLFW.GLFW_KEY_R,"key.categories.misc");
    static final int ICE=0xFF84F1F9, GOLD=0xFFFFD994, TEXT=0xFFEDF5FF, DIM=0xFFADBDD8, HIT=0xFFFF958D;
    static final String[] PHASE={"一阶段","二阶段","三阶段","四阶段","五阶段"};
    static final int BARRAGE_KEY=PHASE.length+1;
    static RangeStats stats;
    static boolean demo() { return stats!=null && (stats.state()==DEMO || stats.state()==SHOW); }
    private static int dealt, struck;
    private static float incoming;

    static void clear() {
        DemoPilot.stop();
        stats=null;
        struck=dealt=0;
        var mc=Minecraft.getInstance();
        if(mc.screen instanceof RangeScreen) mc.setScreen(null);
    }
    static void receive(RangeStats s) {
        if(s.entity()<0) {
            if(stats!=null) KnightClient.resetTrails();
            clear();
            return;
        }
        var old=stats;
        if(old!=null && (s.generation()!=old.generation() || s.entity()!=old.entity())) {
            KnightClient.resetTrails();
            dealt=struck=0;
        } else if(old!=null) {
            if(s.hits()>old.hits()) dealt=17;
            if(s.taken()>old.taken()) { incoming=s.loss()-old.loss(); struck=21; }
            if(s.hits()==0) dealt=0;
            if(s.taken()==0) struck=0;
        }
        stats=s;
        DemoPilot.session(s);
        if(s.menu()) open();
    }
    static void open() {
        var mc=Minecraft.getInstance();
        if(stats!=null && mc.player!=null && mc.screen==null) mc.setScreen(new RangeScreen(stats));
    }
    static void send(String command) {
        var player=Minecraft.getInstance().player;
        if(stats!=null && player!=null) player.connection.sendCommand("twfboss range "+command);
    }
    static void show(int phase) {
        var player=Minecraft.getInstance().player;
        if(player==null || stats==null || !stats.control()) return;
        if(phase==BARRAGE_KEY) player.connection.sendCommand("twfboss barrage");
        else if(phase>=1 && phase<=PHASE.length) player.connection.sendCommand("twfboss show "+phase);
    }
    @SubscribeEvent public static void changePhase(InputEvent.Key e) {
        if(e.getAction()!=GLFW.GLFW_PRESS || Minecraft.getInstance().screen!=null
                || stats==null || stats.state()!=SHOW || !stats.control()) return;
        int step=switch(e.getKey()) {
            case GLFW.GLFW_KEY_PAGE_UP -> -1;
            case GLFW.GLFW_KEY_PAGE_DOWN -> 1;
            default -> 0;
        };
        if(step==0) return;
        if(stats.barrage() || stats.single()) show(step>0?1:PHASE.length);
        else show(1+Math.floorMod(stats.timer()-1+step,PHASE.length));
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if(e.phase!=TickEvent.Phase.END) return;
        while(OPEN.consumeClick()) open();
        if(dealt>0) dealt--;
        if(struck>0) struck--;
    }
    static String number(float value) {
        if(value>=100000) return Math.round(value/1000)+"k";
        return value==Math.round(value)?Integer.toString(Math.round(value)):String.format(Locale.ROOT,"%.1f",value);
    }
    static void mark(GuiGraphics g,int x,int y,int color) {
        for(int i=-5;i<=5;i++) {
            int j=5-Math.abs(i);
            g.fill(x+i,y-j,x+i+1,y-j+1,color);
            g.fill(x+i,y+j,x+i+1,y+j+1,color);
        }
        g.fill(x-1,y-1,x+2,y+2,GOLD);
    }
    private static void metric(GuiGraphics g,Font f,int x,int y,String label,String value,int color) {
        g.drawString(f,label,x,y,DIM,false);
        g.drawString(f,value,x+49-f.width(value),y,color,false);
    }
    private static void showHud(GuiGraphics g,Font f,RangeStats s,int width) {
        int phase=Math.max(1,Math.min(PHASE.length,s.timer()));
        int total=s.single()?1:s.barrage()?ShowProgram.barrageSize():ShowProgram.size(phase);
        String title=s.single()?"四靶循环":s.barrage()?"弹幕巡演":PHASE[phase-1];
        var drill=RangeBook.get(s.drill());
        String name=drill==null || s.drill()==0?"准备中":drill.name();
        String count=s.single()?"第 "+s.round()+" 轮":s.round()+" / "+total;
        String panel=OPEN.getTranslatedKeyMessage().getString()+"  面板";
        String keys=s.control()?"PgUp / PgDn  换阶段":"房主切换阶段";
        int info=Math.max(97,Math.max(f.width(name)+17,f.width(count)+f.width(title)+39));
        int help=Math.max(f.width(panel),f.width(keys))+13;
        // Leave the vanilla boss bar clear at small GUI widths.
        int top=width<2*Math.max(help,info)+206?39:6;
        g.fillGradient(6,top,6+info,top+33,0xEA091225,0xBB0C0E21);
        mark(g,15,top+9,GOLD);
        g.drawString(f,title,24,top+5,GOLD,false);
        g.drawString(f,count,info-f.width(count),top+5,DIM,false);
        g.drawString(f,name,13,top+18,TEXT,false);
        for(int i=0;i<total;i++) {
            int x0=6+i*info/total, x1=6+(i+1)*info/total;
            g.fill(x0,top+31,x1-1,top+33,s.single() || i+1==s.round()?GOLD:i<s.round()?ICE:0xFF33425C);
        }
        for(int i=0;i<4;i++) {
            boolean locked=(s.targets() & (1<<i))!=0, hit=(s.targets() & (16<<i))!=0;
            int left=6+i*info/4, right=5+(i+1)*info/4, y=top+35;
            int color=StrawManModel.trim(i);
            g.fill(left,y,right,y+15,hit?0xFA9C2E25:locked?0xFA614219:0xDC091225);
            g.fill(left,y,right,y+2,color);
            String label=(i+1)+(hit?" 中":locked?" 锁":"");
            g.drawString(f,label,(left+right-f.width(label))/2,y+4,hit?TEXT:locked?GOLD:color,false);
        }
        g.fill(width-6-help,top,width-6,top+30,0xB6091225);
        g.drawString(f,panel,width-12-f.width(panel),top+5,ICE,false);
        g.drawString(f,keys,width-12-f.width(keys),top+17,DIM,false);
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Post e) {
        var mc=Minecraft.getInstance();
        var s=stats;
        if(s==null || mc.player==null || mc.options.hideGui || mc.screen!=null) return;
        var g=e.getGuiGraphics();
        Font f=mc.font;
        int w=g.guiWidth(),h=g.guiHeight();
        if(s.state()==SHOW) {
            showHud(g,f,s,w);
            return;
        }
        if(s.state()==DEMO) {
            if(DemoPilot.active()) {
                DemoPilot.hud(g,f,w,s,struck);
                return;
            }
            String key=OPEN.getTranslatedKeyMessage().getString();
            String label="战斗演示",menu=key+"  面板";
            g.fill(6,6,28+f.width(label),22,0xDA091225);
            mark(g,15,14,ICE);
            g.drawString(f,label,24,10,GOLD,false);
            g.fill(w-f.width(menu)-16,6,w-6,22,0xDA091225);
            g.drawString(f,menu,w-f.width(menu)-11,10,ICE,false);
            return;
        }
        var d=RangeBook.get(s.drill());
        if(d==null) return;
        g.fillGradient(7,7,124,65,0xEA091225,0xBE0C0E21);
        g.fill(7,7,124,8,ICE);
        mark(g,18,17,ICE);
        g.drawString(f,"天启靶场",29,13,TEXT,false);
        String mode=s.drill()==0?"定桩":s.loop()?"循环":"单次";
        g.drawString(f,mode,117-f.width(mode),13,GOLD,false);
        g.fill(14,25,117,26,0x655A87A4);
        metric(g,f,13,29,"命中",""+s.hits(),TEXT);
        metric(g,f,69,29,"总伤",number(s.damage()),ICE);
        metric(g,f,13,41,"单击",number(s.last()),TEXT);
        metric(g,f,69,41,"秒伤",number(s.dps()),ICE);
        metric(g,f,13,53,"中招",""+s.taken(),s.taken()==0?TEXT:HIT);
        metric(g,f,69,53,"承伤",number(s.loss()),s.taken()==0?TEXT:HIT);
        String key=OPEN.getTranslatedKeyMessage().getString();
        String right="招式面板   /   "+s.players()+" 人";
        int x=w-27-f.width(key)-f.width(right);
        g.fill(x-5,7,w-7,25,0xDF091225);
        g.fill(x-1,10,x+f.width(key)+5,22,ICE);
        g.drawString(f,key,x+2,12,0xFF081C35,false);
        g.drawString(f,right,x+f.width(key)+10,12,TEXT,false);
        if(s.drill()==0 || s.state()==DONE) {
            var target=mc.level.getEntity(s.entity());
            if(target!=null) {
                String distance="靶距  "+String.format(Locale.ROOT,"%.1f",mc.player.distanceTo(target))+" 格";
                int edge=w-12;
                int y=s.state()==DONE && w<460?65:30;
                g.drawString(f,distance,edge-f.width(distance),y,ICE);
            }
        }
        if(s.drill()!=0) {
            String time=number((float)Math.ceil(s.timer()/2.)/10)+"s";
            String main=switch(s.state()) {
                case READY -> "准备 "+time;
                case RECOVER -> "收招 "+time;
                case DONE -> "已完成";
                default -> "第 "+s.round()+" 轮";
            };
            int mid=w>=460?w/2:w-12-f.width(main)/2, top=w>=460?8:29;
            g.fill(mid-f.width(main)/2-5,top,mid+f.width(main)/2+5,top+15,0xCD090F21);
            g.drawCenteredString(f,main,mid,top+3,GOLD);
            if(s.state()==DONE) {
                String sub="无伤 "+s.perfect()+" / "+s.round()+"    已回到定桩";
                int ty=w>=460?27:48;
                g.drawCenteredString(f,sub,w>=460?mid:w-12-f.width(sub)/2,ty,ICE);
            } else if(s.loop()) {
                String sub="无伤 "+s.perfect()+"  /  "+s.round()+" 轮";
                g.drawString(f,sub,w-11-f.width(sub),w>=460?30:48,ICE);
            }
        }
        if(dealt>0) g.drawString(f,"+"+number(s.last()),w/2+11,h/2-26+dealt,ICE);
        if(struck>0) g.drawCenteredString(f,"模拟受击  -"+number(incoming),w/2,h/2+13,HIT);
    }
}
