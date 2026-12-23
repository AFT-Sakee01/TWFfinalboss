package dev.twf.finalboss.boss;

import com.mojang.logging.LogUtils;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.bus.api.SubscribeEvent;

/** Opt-in renderer fixtures. Uses the temporary smoke world's idle deck and the
 * normal client FX decoder. Does not give loot, move players or edit blocks. */
public final class CastleArtCheck {
    private enum Shot {
        BELL("castle-hollow-bell.png",new Vec3(2.8,1.5,7.1),3.05,42,15),
        MOULDS("castle-six-moulds.png",new Vec3(.65,6.4,8.6),.48,40,14),
        MIRROR("castle-mirror-armour.png",new Vec3(.92,1.33,3.8),1.14,39,13),
        RECALL("castle-recall.png",new Vec3(1,6,19),4.35,53,5),
        CLAPPER("castle-clapper.png",new Vec3(.65,1.2,1.7),.45,34,14);
        final String file;
        final Vec3 eye;
        final double height,fov;
        final int frame;
        Shot(String file,Vec3 eye,double height,double fov,int frame) {
            this.file=file; this.eye=eye; this.height=height; this.fov=fov; this.frame=frame;
        }
    }
    private static final int CYAN=0x61dfff, GOLD=0xffbf4b;
    private final Method position,rotation;
    private Consumer<Fx.Frame> receiver;
    private Vec3 base;
    private Shot shot;
    private Sigil mirror;
    private int age,index;
    private boolean snapped, reset, hidden, ended;

    CastleArtCheck() {
        try {
            position=Camera.class.getDeclaredMethod("setPosition",Vec3.class);
            rotation=Camera.class.getDeclaredMethod("setRotation",float.class,float.class);
            position.setAccessible(true);
            rotation.setAccessible(true);
        } catch(ReflectiveOperationException ex) { throw new IllegalStateException(ex); }
    }
    boolean done() { return ended; }
    private void close(Minecraft mc) {
        if(mirror!=null && mc.level.getEntity(mirror.getId())==mirror)
            mc.level.removeEntity(mirror.getId(),Entity.RemovalReason.DISCARDED);
        mirror=null;
        Fx.receive=receiver;
        CastleArt.clear();
        mc.options.hideGui=hidden;
        NeoForge.EVENT_BUS.unregister(this);
        ended=true;
        LogUtils.getLogger().info("Castle art check passed, {} renderer fixtures on the temporary roof",index);
    }

    void tick(Minecraft mc,ApocalypseKnight knight,Vec3 center) {
        if(!KnightBattleSmoke.ownWorld(mc.getSingleplayerServer()) || !mc.player.isCreative()
                || RangeClient.stats.state()!=RangeStats.IDLE) throw new IllegalStateException("Unexpected art fixture world");
        if(shot==null) {
            base=center.add(8,0,5);
            hidden=mc.options.hideGui;
            mc.options.hideGui=true;
            mc.gui.getChat().clearMessages(false);
            mc.getToasts().clear();
            receiver=Fx.receive;
            // A real scene heartbeat clears victory art. Restart only the local
            // clapper fixture on the next client tick, without dropping that packet.
            Fx.receive=frame->{ receiver.accept(frame); if(frame.scene()!=null) reset=true; };
            NeoForge.EVENT_BUS.register(this);
            shot=Shot.BELL;
        }
        if(snapped) {
            if(mirror!=null) {
                if(mc.level.getEntity(mirror.getId())!=mirror) throw new IllegalStateException("Lost mirror fixture");
                mc.level.removeEntity(mirror.getId(),Entity.RemovalReason.DISCARDED);
                mirror=null;
            }
            if(++index==Shot.values().length) { close(mc); return; }
            shot=Shot.values()[index];
            age=0;
            snapped=false;
        }
        if(reset && ending()) age=0;
        reset=false;
        var shapes=new ArrayList<Fx.Shape>();
        if(shot==Shot.BELL) {
            Vec3 grip=base.add(0,1.02,0);
            shapes.add(new Fx.Shape(Fx.Kind.HOLLOW_BELL,base.add(0,4.1,0),null,0,CastleVisit.swing(age/3)));
            shapes.add(new Fx.Shape(Fx.Kind.LINE,grip,base.add(0,5.5,0),CYAN,.12));
            shapes.add(new Fx.Shape(Fx.Kind.DOT,grip,null,CYAN,.19));
            shapes.add(new Fx.Shape(Fx.Kind.RING,grip,null,CYAN,.24));
            shapes.add(new Fx.Shape(Fx.Kind.RING,base,null,CYAN,1+age*.11));
        } else if(shot==Shot.MOULDS) {
            for(int i=0;i<6;i++) {
                Vec3 mark=CastleVisit.mould(base,i);
                shapes.add(new Fx.Shape(Fx.Kind.RELIC_MOULD,mark,null,i,i==1?1.18:1));
                shapes.add(new Fx.Shape(Fx.Kind.RING,mark.add(0,-1.25,0),null,i==1?CYAN:GOLD,.69));
            }
        } else if(shot==Shot.MIRROR && mirror==null) {
            // Real entity renderer, client-side only. Never replace a tracked server entity.
            mirror=KnightRegistry.SIGIL.get().create(mc.level);
            int id=-42788;
            while(mc.level.getEntity(id)!=null) id--;
            mirror.setId(id);
            mirror.reflect(knight,base,Direction.SOUTH.get2DDataValue());
            mirror.setOldPosAndRot();
            mc.level.addEntity(mirror);
        } else if(ending() && age==0) {
            shapes.add(new Fx.Shape(Fx.Kind.CLAPPER,base,base,GOLD,1));
        }
        if(!shapes.isEmpty()) dispatch(shapes);
        age++;
    }
    private boolean ending() { return shot==Shot.RECALL || shot==Shot.CLAPPER; }

    private void dispatch(List<Fx.Shape> shapes) {
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            new Fx.Frame(shapes).write(buf);
            Fx.Frame frame=Fx.Frame.read(buf);
            if(buf.isReadable() || frame.shapes().size()!=shapes.size()) throw new IllegalStateException("Bad castle FX packet");
            receiver.accept(frame);
        } finally { buf.release(); }
    }
    @SubscribeEvent public void angles(ViewportEvent.ComputeCameraAngles e) { viewport(e); }
    @SubscribeEvent public void fov(ViewportEvent.ComputeFov e) { viewport(e); }
    private void viewport(ViewportEvent event) {
        if(ended || shot==null || !KnightBattleSmoke.ownWorld(Minecraft.getInstance().getSingleplayerServer())) return;
        if(event instanceof ViewportEvent.ComputeFov fov && fov.usedConfiguredFov()) fov.setFOV(shot.fov);
        if(!(event instanceof ViewportEvent.ComputeCameraAngles angles)) return;
        Vec3 eye=base.add(shot.eye), delta=base.add(0,shot.height,0).subtract(eye);
        angles.setYaw((float)Math.toDegrees(Math.atan2(-delta.x,delta.z)));
        angles.setPitch((float)-Math.toDegrees(Math.atan2(delta.y,delta.horizontalDistance())));
        try {
            position.invoke(angles.getCamera(),eye);
            rotation.invoke(angles.getCamera(),angles.getYaw(),angles.getPitch());
        } catch(ReflectiveOperationException ex) { throw new IllegalStateException(ex); }
    }
    void frame(Minecraft mc) throws IOException {
        if(ended || snapped || shot==null || age<shot.frame || mc.screen!=null || ending() && reset) return;
        Vec3 eye=mc.gameRenderer.getMainCamera().getPosition();
        if(eye.distanceToSqr(base.add(shot.eye))>.01) return;
        KnightRangeDemo.save(mc,shot.file);
        LogUtils.getLogger().info("Castle art fixture {} at {} camera {} frame {}",shot,base,eye,age);
        snapped=true;
    }
}
