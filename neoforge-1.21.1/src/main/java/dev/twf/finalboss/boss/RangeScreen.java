package dev.twf.finalboss.boss;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

import static dev.twf.finalboss.boss.RangeClient.*;

/** Clickable drill book. No client-side switch can override the host or the cast. */
final class RangeScreen extends Screen {
    private static final int W=392,H=271;
    private static final int TABS=61, DETAIL=196, ACTION=239;
    // Keep the five phases together while retaining the original drill categories.
    private static final List<Integer> TAB_ORDER=List.of(0,1,2,6,7,3,4,5);
    private static final Item[][] ICONS={
        {Items.TRIDENT,Items.BELL,Items.GOLDEN_SWORD,Items.IRON_HORSE_ARMOR,Items.SHIELD,Items.ENDER_EYE,Items.IRON_SWORD},
        {Items.SPECTRAL_ARROW,Items.BELL,Items.END_ROD,Items.RED_BANNER,Items.CLOCK,Items.LEAD,Items.ECHO_SHARD,Items.GOAT_HORN},
        {Items.DIAMOND_HORSE_ARMOR,Items.LIGHTNING_ROD,Items.CLOCK,Items.NETHER_STAR,Items.WRITABLE_BOOK,Items.COMPASS,Items.ROSE_BUSH,Items.RECOVERY_COMPASS},
        {Items.DIAMOND_SWORD,Items.CROSSBOW,Items.PRISMARINE_CRYSTALS,Items.FIRE_CHARGE,Items.NETHER_STAR,Items.FIREWORK_STAR},
        {Items.TURTLE_SCUTE,Items.ENDER_EYE,Items.GOLDEN_AXE,Items.BLAZE_POWDER,Items.IRON_HELMET,Items.GHAST_TEAR,Items.BLUE_ICE,Items.SNOWBALL},
        {Items.TRIPWIRE_HOOK,Items.SHIELD,Items.LEAD,Items.RED_BANNER,Items.CLOCK,Items.END_CRYSTAL},
        {Items.ELYTRA,Items.FIREWORK_ROCKET,Items.FEATHER,Items.ENDER_EYE,Items.TRIDENT,Items.LIGHTNING_ROD,Items.END_ROD,Items.GLOWSTONE,Items.DIAMOND_SWORD},
        {Items.GOLDEN_HORSE_ARMOR,Items.DRAGON_BREATH,Items.CLOCK,Items.ENDER_PEARL,Items.SPECTRAL_ARROW,
                Items.LIGHTNING_ROD,Items.CRYING_OBSIDIAN,Items.NETHER_STAR,Items.FIREWORK_STAR,Items.END_CRYSTAL,Items.NETHERITE_SWORD}
    };
    private final List<Hit> buttons=new ArrayList<>();
    private record Hit(int x,int y,int w,int h,Runnable action) {
        boolean contains(double mx,double my) { return mx>=x && my>=y && mx<x+w && my<y+h; }
    }
    private int page,index;
    private float scale,left,top;
    private double mx,my;

    RangeScreen(RangeStats session) {
        super(Component.literal("天启骑士 · 试炼靶场"));
        var drill=RangeBook.get(session.drill());
        if(drill!=null && drill.page()>=0) {
            page=drill.page();
            index=RangeBook.page(page).indexOf(drill);
        }
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override protected void init() {
        scale=Math.min(1f,Math.min((width-8f)/W,(height-8f)/H));
        left=Math.round((width-W*scale)/2);
        top=Math.round((height-H*scale)/2);
    }
    private void select(int p) { page=Math.floorMod(p,RangeBook.PAGES.length); index=0; }
    private void act(String command) {
        onClose();
        RangeClient.send(command);
    }
    private boolean allowed() { return stats!=null && stats.control() && (page!=5 || stats.players()>=2); }
    private void start(boolean loop) {
        if(allowed()) act((loop?"loop ":"once ")+RangeBook.page(page).get(index).id());
    }
    private void targets() {
        if(stats==null || !stats.control()) return;
        int id=RangeBook.page(page).get(index).id();
        onClose();
        var player=net.minecraft.client.Minecraft.getInstance().player;
        if(player!=null) player.connection.sendCommand("twfboss targets "+id);
    }
    private void play(int phase) {
        if(stats==null || !stats.control()) return;
        onClose();
        RangeClient.show(phase);
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers) {
        if(OPEN.matches(key,scan)) { onClose(); return true; }
        if(key>=GLFW.GLFW_KEY_1 && key<=GLFW.GLFW_KEY_6) {
            play(key-GLFW.GLFW_KEY_1+1);
            return true;
        }
        if(key>=GLFW.GLFW_KEY_KP_1 && key<=GLFW.GLFW_KEY_KP_6) {
            play(key-GLFW.GLFW_KEY_KP_1+1);
            return true;
        }
        int n=RangeBook.page(page).size();
        switch(key) {
            case GLFW.GLFW_KEY_T -> targets();
            case GLFW.GLFW_KEY_TAB -> select(TAB_ORDER.get(Math.floorMod(
                    TAB_ORDER.indexOf(page)+(hasShiftDown()?-1:1),TAB_ORDER.size())));
            case GLFW.GLFW_KEY_UP,GLFW.GLFW_KEY_DOWN -> {
                // A final unpaired drill belongs only to the left column.
                int column=index%2, rows=(n+1-column)/2;
                int direction=key==GLFW.GLFW_KEY_UP?-1:1;
                index=Math.floorMod(index/2+direction,rows)*2+column;
            }
            case GLFW.GLFW_KEY_LEFT,GLFW.GLFW_KEY_RIGHT -> {
                if((index^1)<n) index^=1;
            }
            case GLFW.GLFW_KEY_ENTER,GLFW.GLFW_KEY_KP_ENTER -> start(hasShiftDown());
            default -> { return super.keyPressed(key,scan,modifiers); }
        }
        return true;
    }
    @Override public boolean mouseClicked(double x,double y,int button) {
        if(button!=0) return false;
        for(Hit hit:buttons) if(hit.contains((x-left)/scale,(y-top)/scale)) {
            hit.action.run();
            return true;
        }
        return true;
    }
    private boolean zone(int x,int y,int w,int h,Runnable action) {
        Hit hit=new Hit(x,y,w,h,action);
        buttons.add(hit);
        return hit.contains(mx,my);
    }
    private void label(GuiGraphics g,String text,int x,int y,int color) {
        g.drawString(font,text,x,y,color,false);
    }
    private void centered(GuiGraphics g,String text,int x,int y,int color) {
        label(g,text,x-font.width(text)/2,y,color);
    }
    private void action(GuiGraphics g,int x,int w,String text,int tint,boolean primary,boolean enabled,Runnable action) {
        boolean hot=enabled && zone(x,ACTION,w,21,action);
        int color=enabled?tint:0xFF59647C;
        g.fill(x,ACTION,x+w,ACTION+21,enabled && (hot || primary)?color:0xFF19253B);
        g.fill(x,ACTION+20,x+w,ACTION+21,hot?TEXT:color);
        centered(g,text,x+w/2,ACTION+6,enabled && (hot || primary)?0xFF071323:color);
    }
    private int phases(GuiGraphics g,RangeStats s) {
        int hover=0;
        for(int i=0;i<BARRAGE_KEY;i++) {
            int phase=i+1, x=12+62*i;
            boolean active=phase==BARRAGE_KEY?s.barrage():s.state()==RangeStats.SHOW && s.timer()==phase;
            boolean hot=zone(x,30,58,23,()->play(phase));
            if(hot) hover=phase;
            int tint=active?GOLD:s.control()?ICE:DIM;
            g.fill(x,30,x+58,53,active?0xFF493B2F:hot && s.control()?0xFF284963:0xFF18334B);
            g.fill(x,52,x+58,53,active || hot && s.control()?tint:0xFF41617A);
            g.fill(x+5,35,x+18,48,s.control()?tint:0xFF33455A);
            centered(g,Integer.toString(phase),x+12,37,s.control()?0xFF0B1928:DIM);
            label(g,phase==BARRAGE_KEY?"弹幕":PHASE[i],x+22,37,active?GOLD:s.control()?TEXT:DIM);
        }
        return hover;
    }
    @Override public void render(GuiGraphics g,int x,int y,float partial) {
        var s=stats;
        if(s==null) return;
        mx=(x-left)/scale;
        my=(y-top)/scale;
        buttons.clear();
        g.fillGradient(0,0,width,height,0x67110F28,0x9D020819);
        var pose=g.pose();
        pose.pushPose();
        pose.translate(left,top,0);
        pose.scale(scale,scale,1);
        g.fill(-2,-2,W+2,H+2,0xA8030611);
        g.fillGradient(0,0,W,H,0xFC10203A,0xFB080F21);
        g.fill(0,0,W,1,0xFF568396);
        g.fill(0,0,48,1,ICE);
        g.fill(W-48,0,W,1,GOLD);
        mark(g,18,16,ICE);
        label(g,"天启骑士",30,12,TEXT);
        label(g,"/   试炼靶场",75,12,ICE);
        if(s.state()==RangeStats.SHOW) {
            var playing=RangeBook.get(s.drill());
            if(playing!=null && s.drill()!=0)
                centered(g,"正在演示  "+playing.name(),210,12,GOLD);
        } else centered(g,"稻草人顺播",210,12,DIM);
        String party=(s.control()?"房主":"队员")+"   "+s.players()+" / 6";
        label(g,party,349-font.width(party),12,DIM);
        boolean exit=zone(360,6,22,20,this::onClose);
        centered(g,"×",371,11,exit?GOLD:TEXT);

        int hoverPhase=phases(g,s);
        for(int i=0;i<TAB_ORDER.size();i++) {
            int tab=TAB_ORDER.get(i),tx=12+i*372/TAB_ORDER.size();
            boolean hot=zone(tx,TABS,43,20,()->select(tab));
            g.fill(tx,TABS,tx+43,TABS+20,tab==page?0xFF294361:hot?0xFF1E3553:0xFF142641);
            if(tab==page) g.fill(tx,TABS+19,tx+43,TABS+20,GOLD);
            centered(g,RangeBook.PAGES[tab],tx+21,TABS+6,tab==page?GOLD:hot?TEXT:DIM);
        }
        var list=RangeBook.page(page);
        // Six compact rows still leave room for a full 16-pixel item and the detail panel.
        int height=list.size()>10?17:list.size()>8?19:23, stride=list.size()>10?18:list.size()>8?21:26;
        for(int i=0;i<list.size();i++) {
            int row=i,bx=12+i%2*186,by=TABS+27+i/2*stride,cy=by+height/2;
            var d=list.get(i);
            boolean hot=zone(bx,by,182,height,()->index=row),chosen=index==i;
            boolean rare=d.id()==710 || d.id()==711;
            g.fill(bx,by,bx+182,by+height,chosen?0xFF1B485C:hot?0xFF263956:rare?0xFF30223E:0xFF15233A);
            g.fill(bx,by,bx+2,by+height,chosen?ICE:hot?GOLD:rare?HIT:0xFF304968);
            g.renderItem(new ItemStack(ICONS[page][i]),bx+7,cy-8);
            label(g,d.name(),bx+31,cy-4,chosen?ICE:TEXT);
            if(rare) label(g,"高难",bx+111,cy-4,HIT);
            if(KnightRush.skill(d.id())) label(g,"连招",bx+111,cy-4,GOLD);
            String code=d.id()<10?"0"+d.id():""+d.id();
            label(g,code,bx+171-font.width(code),cy-4,chosen?ICE:0xFF859DB8);
        }
        var drill=list.get(index);
        if(list.size()==6) {
            String note=page==5?(s.players()<2?"队友在附近输入 /twfboss range join 加入":"循环练习每轮轮换甲、乙两人的职责"):"方向键选择招式     Tab 换页     Enter 单次     Shift + Enter 循环";
            centered(g,note,W/2,TABS+112,DIM);
        }

        g.fill(12,DETAIL,380,DETAIL+1,0x694A6B92);
        label(g,drill.name(),14,DETAIL+7,GOLD);
        String status=!s.control()?"由房主切换招式":page==5 && s.players()<2?"真人协作需两人，可选四靶循环":
                AerialCast.isAir(drill.id())?"全城飞行  ·  跳跃上升  潜行下降  双击跳跃切换飞行":"练习受击不扣血";
        label(g,status,378-font.width(status),DETAIL+7,allowed()?DIM:GOLD);
        label(g,drill.tip(),14,DETAIL+22,TEXT);
        action(g,12,39,"定桩",ICE,false,s.control(),()->act("dummy"));
        action(g,55,39,"清零",DIM,false,true,()->act("reset"));
        action(g,98,39,s.control() && s.players()>1?"解散":"离场",HIT,false,true,()->act("leave"));
        action(g,141,63,s.state()==RangeStats.DEMO?"重播演示":"战斗演示",GOLD,false,s.control(),()->act("demo"));
        action(g,208,54,"单次练习",ICE,true,allowed(),()->start(false));
        action(g,266,54,"循环练习",GOLD,false,allowed(),()->start(true));
        action(g,324,56,"四靶循环",0xFFC7AEFF,false,s.control(),this::targets);
        if(hoverPhase!=0) {
            g.fill(12,DETAIL+1,380,ACTION-5,0xFF0B1327);
            boolean barrage=hoverPhase==BARRAGE_KEY;
            boolean active=barrage?s.barrage():s.state()==RangeStats.SHOW && s.timer()==hoverPhase;
            String action=!s.control()?"由房主切换阶段":active?"从头重播":"开始顺播";
            String title=barrage?"弹幕巡演    "+ShowProgram.barrageSize()+" 招循环":
                    PHASE[hoverPhase-1]+"    "+ShowProgram.size(hoverPhase)+" 招";
            label(g,"稻草人顺播  /  "+title,14,DETAIL+7,GOLD);
            label(g,action,378-font.width(action),DETAIL+7,ICE);
            label(g,barrage?"四个稻草人自由跑动。金色「锁」表示被瞄准，红色「中」表示命中。":
                    "四靶移动，金色锁定、红色受击。可自由观战。"+(s.control()?"按 1～5 选择阶段。":""),14,DETAIL+22,TEXT);
        } else if(mx>=324 && mx<380 && my>=ACTION && my<ACTION+21) {
            g.fill(12,DETAIL+1,380,ACTION-5,0xFF0B1327);
            label(g,"四靶循环   /   "+drill.name(),14,DETAIL+7,GOLD);
            label(g,"T",366,DETAIL+7,ICE);
            label(g,"只演示选中招式，四靶自由移动。金色为锁定，红色为受击。",14,DETAIL+22,TEXT);
        } else if(mx>=141 && mx<204 && my>=ACTION && my<ACTION+21) {
            g.fill(12,DETAIL+1,380,ACTION-5,0xFF0B1327);
            label(g,"战斗演示   /   五阶段",14,DETAIL+7,GOLD);
            label(g,"骑士自动掉血，触发两次回响，再升空决战。可自由走动和转动视角。",14,DETAIL+22,TEXT);
        }
        pose.popPose();
    }
}
