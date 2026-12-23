package dev.twf.finalboss.boss;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.client.RenderCompat;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.joml.Vector3f;

/** No particles setting dependency. Coordinates are made camera-relative before conversion to float. */
@EventBusSubscriber(modid=TwfFinalBoss.ID,value=Dist.CLIENT)
public final class KnightClient {
    private record Trail(long at,Fx.Frame frame) {}
    private static final Deque<Trail> trails=new ArrayDeque<>();
    private static final QuadBatches FACETS=new QuadBatches(RenderType.debugQuads());
    private static long ticks;

    @EventBusSubscriber(modid=TwfFinalBoss.ID,value=Dist.CLIENT)
    public static final class Setup {
        @SubscribeEvent public static void keys(net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent e) {
            e.register(RangeClient.OPEN);
            e.register(DemoPilot.CONTROL);
            e.register(DemoPilot.CAMERA);
            e.register(DemoPilot.TOGGLE);
        }
        @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
            e.registerEntityRenderer(KnightRegistry.KNIGHT.get(),KnightRenderer::new);
            e.registerEntityRenderer(KnightRegistry.STRAW.get(),StrawManModel.Renderer::new);
            e.registerEntityRenderer(KnightRegistry.SIGIL.get(),SigilRenderer::new);
            for(var kind:GarrisonKind.values()) e.registerEntityRenderer(kind.type(),GarrisonRenderer::new);
            e.registerEntityRenderer(KnightRegistry.PIN.get(),net.minecraft.client.renderer.entity.NoopRenderer::new);
            e.registerEntityRenderer(KnightRegistry.BOLT.get(),GarrisonBoltRenderer::new);
            Fx.range=RangeClient::receive;
            Fx.outside=packet -> SpiritTrail.exterior(packet,ticks);
            Fx.receive=frame -> {
                DemoPilot.receive(frame);
                CastleArt.receive(frame,ticks);
                KnightRequiem.receive(frame,ticks);
                if(frame.scene()!=null && frame.scene().radius()==0) {
                    trails.clear();
                    MissileArt.clear(); LastPatrolArt.clear();
                }
                SpiritTrail.receive(frame,ticks);
                MissileArt.receive(frame,ticks);
                if (trails.size()>=12) trails.removeFirst();
                trails.addLast(new Trail(ticks,frame));
            };
        }
    }
    @SubscribeEvent public static void gazeboText(net.neoforged.neoforge.client.event.RenderLivingEvent.Pre<?,?> e) {
        if(e.getEntity() instanceof net.minecraft.world.entity.decoration.ArmorStand stand
                && SpiritTrail.gazeboLabel(stand)) e.setCanceled(true);
    }
    public static boolean gazeboText(net.minecraft.world.entity.Display.TextDisplay display) {
        return SpiritTrail.gazeboLabel(display);
    }
    static void resetTrails() { trails.clear(); SpiritTrail.clear(); MissileArt.clear(); LastPatrolArt.clear(); OutboundArt.clear(); }
    @SubscribeEvent public static void unload(LevelEvent.Unload e) {
        if (e.getLevel().isClientSide()) {
            resetTrails(); CastleArt.clear(); KnightRequiem.clear(); RangeClient.clear();
            GpuEffects.release();
        }
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (Minecraft.getInstance().isPaused()) return;
        ticks++;
        SpiritTrail.tick(ticks);
        KnightRequiem.tick(ticks);
        while (!trails.isEmpty() && ticks-trails.getFirst().at>7) trails.removeFirst();
    }
    @SubscribeEvent public static void draw(RenderLevelStageEvent e) {
        float partial=e.getPartialTick().getGameTimeDeltaPartialTick(false);
        float time=ticks+partial;
        if (e.getStage()==RenderLevelStageEvent.Stage.AFTER_SKY) { SpiritTrail.sky(e,time); return; }
        // On the main target clouds can otherwise overwrite the depth-tested, color-only wake.
        // Fabulous needs its particle framebuffer before the transparency composite.
        boolean particles=RenderCompat.useParticlePass();
        var pass=particles ? RenderLevelStageEvent.Stage.AFTER_PARTICLES : RenderLevelStageEvent.Stage.AFTER_WEATHER;
        if (e.getStage()!=pass || trails.isEmpty()&&!SpiritTrail.alive()&&!CastleArt.active(ticks)&&!KnightRequiem.active()) return;
        if(RenderCompat.deferWorldEffects(e,KnightClient::draw)) return;
        // LevelRenderer supplies the world view matrix for both 1.21.1 passes.
        PoseStack pose=particles ? e.getPoseStack() : new PoseStack();
        try {
            drawEffects(e,pose,time,partial);
        } finally {
            if (!particles) RenderSystem.depthMask(false); // World border follows weather with writes off.
        }
    }

    private static void drawEffects(RenderLevelStageEvent e,PoseStack pose,float time,float partial) {
        var buffers=Minecraft.getInstance().renderBuffers().bufferSource();
        var type=RenderType.debugQuads();
        boolean portable=RenderCompat.portable();
        Mesh m=portable?new Mesh(pose,FACETS):new Mesh(pose,buffers.getBuffer(type));
        Radiance glow=new Radiance(e.getCamera(),pose);
        Vec3 eye=glow.eye.add(0,-.079,0);
        if(CastleArt.active(ticks)) CastleArt.end(m,glow,eye,ticks,partial);
        KnightRequiem.draw(m,glow,eye,ticks,partial);
        SpiritTrail.draw(m,glow,ticks,partial);
        MissileArt.draw(m,glow,ticks,partial);
        if(!trails.isEmpty()) OutboundArt.draw(m,glow,trails.getLast().frame,eye,partial);
        // Keep the most recent geometry for each moving pattern. Never overdraw multiple snapshots of a bullet.
        // Several packets can be drained during a single client tick after a render stall.
        Trail[] latest=new Trail[Fx.Kind.values().length];
        for(var tr:trails) {
            for(var s:tr.frame.shapes()) latest[s.kind().ordinal()]=tr;
            for(var p:tr.frame.paths()) {
                // A launch consumes its rack, a hard landing consumes the descending corona.
                if(p.kind()==Fx.Cue.VOLLEY) latest[Fx.Kind.SPEARS.ordinal()]=null;
                if(p.kind()==Fx.Cue.CRASH && p.duration()>=26) latest[Fx.Kind.DIVE.ordinal()]=null;
            }
        }
        for (Trail trail:trails) {
            int age=(int)(ticks-trail.at);
            for (var s:trail.frame.shapes()) {
                if (s.kind()!=Fx.Kind.BURST && trail!=latest[s.kind().ordinal()]) continue;
                // The final damage frame has already resolved. Leave the body
                // visible as the projectile canopy contracts, then show relics.
                if(KnightRequiem.active() && trail.frame.scene()!=null && trail.frame.scene().radius()==0) continue;
                if(KnightRequiem.sky(ticks) && (s.kind()==Fx.Kind.RELIC_MOULD || s.kind()==Fx.Kind.RING)) continue;
                // Hold continuous projections through a short packet gap. Single strikes still expire quickly.
                boolean steady=switch(s.kind()) {
                    case CASTLE_TOLL, HOLLOW_BELL, RELIC_MOULD -> true;
                    case SHADE, ECHO, CLOCK, WIND, DIVE, THORNS, RUNNER, FLAG, SPIRAL, FAN, SPEARS -> true;
                    case LAST_STAND, LAST_THREAD, LAST_DART, LAST_RIDE, RIFT_WALL, SKY_SHELL, SKY_BELT, SKY_WEAVE, COMET, SKY_BLADE, SKY_PATH, SKY_SPHERE ->
                            trail==trails.getLast();
                    default -> false;
                };
                if (!steady && age>3) continue;
                double opacity=steady ? Math.min(1,(8-age)/3.) : age<2?1:age==2?.63:.24;
                Vec3 a=s.a().subtract(eye), b=s.b()==null?null:s.b().subtract(eye);
                int rgb=s.color()&0xffffff, color=rgb|((int)(opacity*219)<<24);
                double w=s.width();
                switch(s.kind()) {
                    case OATH -> OathArt.draw(m,glow,a,b,rgb,w+partial,opacity);
                    case HOLLOW_BELL -> CastleArt.bell(m,a,w);
                    case RELIC_MOULD -> CastleArt.mould(m,glow,a,rgb,w,time);
                    case CASTLE_TOLL -> CastleArt.cord(glow,a,b,rgb,w+age+partial,opacity);
                    case RITE -> {
                        if(!KnightRequiem.active()) KnightRiteArt.draw(m,glow,eye,s,partial,opacity);
                    }
                    case NOVA, CLAPPER -> {} // One event survives the final scene reset.
                    case OUTBOUND, LAST_FIELD, PATROL_SEEKER, PATROL_BLUE -> {} // All active formations use the same castle bounds.
                    case RIFT_WALL -> RiftWallArt.draw(m,glow,s,a,b,time,opacity);
                    case LAST_STAND -> {
                        LastSanctumArt.draw(m,glow,s.a(),eye,w+partial,opacity);
                        double t=w-1+partial;
                        if(w>=0) {
                            AstraStars.draw(glow,t,opacity,e.getProjectionMatrix());
                            LastLoomArt.draw(m,glow,s.a(),eye,t,opacity);
                            LastSalvoArt.draw(m,glow,s.a(),eye,t,opacity,trail.frame);
                            LastPatrolArt.draw(m,glow,s.a(),eye,t,opacity,trail.frame);
                        }
                        LastSkyArt.draw(m,glow,s.a(),eye,w-1+partial,opacity,trail.frame);
                    }
                    case LAST_DART -> LastPursuit.visit(a,b,rgb,(int)w,(start,end,tint)->{
                        Vec3 head=start.lerp(end,partial);
                        LastSalvoArt.dart(m,glow,head.add(start.subtract(end).scale(1.8)),head,tint,opacity);
                    });
                    case LAST_RIDE -> LastRideArt.draw(m,glow,a,b,rgb,w-1+partial,opacity);
                    case LAST_THREAD -> {
                        double t=Math.max(0,w-1+partial);
                        LastThreadArt.draw(m,glow,a,b,rgb,t,opacity*LastThread.intensity(rgb,t));
                    }
                    case SKY_BEACON, SKY_GATE -> {} // Consumed by the direction indicator.
                    case HUNTER, HUNTER_MARK, HUNTER_HIT, HUNTER_ALERT -> {} // Curved trails and HUD are handled separately.
                    case SKY_SHELL, SKY_WEAVE, SKY_BELT -> StarfallArt.draw(m,glow,s,a,b,time,opacity);
                    case COMET -> CometArt.draw(m,glow,s,a,b,time,opacity);
                    case AIRSPACE, SKY_PATH, SKY_BLADE, SKY_LANCE, SKY_SPHERE ->
                            AerialArt.draw(m,glow,s,a,b,time,opacity);
                    case AFTERSHOCK -> AftershockArt.draw(m,glow,s,a,b,time,opacity);
                    case ECHO -> EchoVisions.draw(m,glow,s.color(),(int)w,a,time,opacity);
                    case CLOCK -> {
                        Conjuration.draw(m,glow,s,a,b,time,opacity);
                        double attack=(s.color()>>>24)+Math.min(age+partial,2);
                        ClockBlade.draw(m,glow,a,(int)w,attack,opacity);
                    }
                    case LINE -> {
                        m.beam(a,b,w*.73,color);
                        glow.beam(a,b,w*1.73,rgb,.60*opacity);
                    }
                    case STRIP -> {
                        Vec3 normal=b.subtract(a).cross(new Vec3(0,1,0)).normalize();
                        for(int sign:new int[]{-1,1}) {
                            Vec3 side=normal.scale(w*.5*sign);
                            glow.beam(a.add(side),b.add(side),.21,rgb,opacity*.73);
                            double u=time*.055%1;
                            glow.disc(a.lerp(b,u).add(side),.48,rgb,.7*opacity);
                        }
                        glow.beam(a,b,w*.66,rgb,.15*opacity);
                    }
                    case RUNNER -> {
                        double dist=a.distanceTo(b);
                        int count=Math.max(1,(int)(dist*.76));
                        Vec3 across=b.subtract(a).cross(new Vec3(0,1,0)).normalize();
                        for (int j=0;j<count && j<=count*w;j++) {
                            Vec3 mid=a.lerp(b,j/(double)count);
                            double hot=.68+.3*Math.cos(j*.8-time*.34);
                            for (int i:new int[]{1,-1}) {
                                Vec3 foot=mid.add(across.scale((j%2==0?.45:.72)*i));
                                glow.pool(foot,.54,rgb,opacity*hot);
                                glow.beam(foot,foot.add(0,.21*hot,0),.104,0xaffdff,.82*opacity);
                            }
                        }
                    }
                    case DOT -> {
                        m.box(a.x,a.y,a.z,w*.78,w*.78,w*.78,color);
                        glow.star(a,Math.max(.063,w*1.24),rgb,opacity);
                    }
                    case RING -> {
                        m.ring(a,w,.039,color);
                        glow.ring(a,w,.186,rgb,.8*opacity);
                        for(int j=0;j<3;j++) {
                            double rot=j*Math.PI*2/3+time*.18;
                            glow.star(a.add(w*Math.cos(rot),.04,w*Math.sin(rot)),.14,rgb,.81*opacity);
                        }
                    }
                    case BURST -> {
                        glow.star(a,.92+age*.29,rgb,opacity);
                        glow.pool(a,1+age*.34,rgb,.57*opacity);
                    }
                    default -> Conjuration.draw(m,glow,s,a,b,time,opacity);
                }
            }
        }
        if(portable) FACETS.finish();
        else buffers.endBatch(type);
        glow.finish();
    }
    @SubscribeEvent public static void direction(net.neoforged.neoforge.client.event.RenderGuiEvent.Post event) {
        var mc=Minecraft.getInstance();
        if(!RangeClient.demo() || mc.player==null || mc.options.hideGui || mc.screen!=null || trails.isEmpty()) return;
        var latest=trails.getLast();
        // Advancing to a frame without a gate clears the cue immediately after crossing.
        if(ticks-latest.at<=2 && mc.player.isAlive()) {
            for(var s:latest.frame.shapes()) {
                if(s.kind()==Fx.Kind.LAST_STAND) break;
                if(s.kind()==Fx.Kind.HUNTER_ALERT) {
                    HunterHud.draw(mc,event.getGuiGraphics(),s);
                    break;
                }
                if(s.kind()==Fx.Kind.SKY_GATE) {
                    gateDirection(mc,event.getGuiGraphics(),s,ticks-latest.at);
                    break;
                }
            }
        }
        for(var s:latest.frame.shapes()) if(s.kind()==Fx.Kind.SKY_BEACON) {
            Vec3 d=s.a().subtract(mc.player.getEyePosition());
            if(d.lengthSqr()<32*32) return;
            double turn=Mth.wrapDegrees(Math.toDegrees(Math.atan2(-d.x,d.z))-mc.player.getYRot());
            String bearing=Math.abs(turn)>145?"后方":turn< -20?"左转":turn>20?"右转":"前方";
            String height=Math.abs(d.y)<4?"":(d.y>0?"   ↑ ":"   ↓ ")+Math.round(Math.abs(d.y));
            String label="✦  "+bearing+"   "+Math.round(d.length())+" 格"+height;
            var g=event.getGuiGraphics();
            int x=(g.guiWidth()-mc.font.width(label))/2;
            g.fill(x-5,33,x+mc.font.width(label)+5,47,0xAA0B1024);
            g.drawString(mc.font,label,x,36,0xff000000|s.color(),true);
        }
    }

    private static void gateDirection(Minecraft mc,net.minecraft.client.gui.GuiGraphics g,Fx.Shape gate,long age) {
        Vec3 axis=gate.b().subtract(gate.a()).normalize();
        Vec3 offset=gate.b().subtract(mc.player.getBoundingBox().getCenter());
        // Aim along the exit ray after passing the gate. Never turn the pilot back into the shell.
        double along=offset.dot(axis);
        Vec3 d=offset.subtract(axis.scale(Math.min(0,along)));
        double turn=Mth.wrapDegrees(Math.toDegrees(Math.atan2(-d.x,d.z))-mc.gameRenderer.getMainCamera().getYRot());
        int color=0xff000000|gate.color();
        long distance=Math.round(d.horizontalDistance()), height=Math.round(Math.abs(d.y));
        boolean aligned=along<=0 && d.lengthSqr()<=4 || distance==0 && height==0;
        String side=turn<0?"左":"右";
        double angle=Math.abs(turn);
        String bearing=angle<20?"前方":angle<68?side+"前":angle<112?"正"+side:angle<160?side+"后":"身后";
        String level=height==0?"平飞":(d.y>0?"↑ 升 ":"↓ 降 ")+height;
        String label="青门  "+(aligned?"已对准":(distance==0?"":bearing+" "+distance+"   ")+level);
        int tenths=(int)Math.ceil(Math.max(0,gate.width()-age)/2);
        String timer=tenths/10+"."+tenths%10+"s";
        var f=mc.font;
        int width=26+f.width(label)+f.width(timer)+9;
        int x=(g.guiWidth()-width)/2,y=Mth.clamp(g.guiHeight()/2-57,69,92);
        g.fill(x,y,x+width,y+17,0xd5091225);
        g.fill(x,y,x+2,y+17,color);
        if(!aligned && distance>0) {
            var pose=g.pose();
            pose.pushPose();
            pose.translate(x+11,y+8,0);
            pose.mulPose(Axis.ZP.rotationDegrees((float)turn));
            for(int i=0;i<4;i++) g.fill(-i,i-5,i+1,i-4,color);
            g.fill(-1,-1,2,5,color);
            pose.popPose();
        } else g.drawCenteredString(f,aligned?"✓":d.y>0?"↑":"↓",x+11,y+4,color);
        g.drawString(f,label,x+20,y+4,color,false);
        g.drawString(f,timer,x+width-6-f.width(timer),y+4,tenths<=6?0xffffa15c:0xfff0f8ff,false);
    }

    private abstract static class Model<T extends Entity> extends EntityRenderer<T> {
        private final RemixMaterial material;
        Model(EntityRendererProvider.Context ctx,RemixMaterial material) { super(ctx); this.material=material; }
        @Override public ResourceLocation getTextureLocation(T entity) { return material.texture; }
        @Override public void render(T entity,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light) {
            pose.pushPose();
            draw(entity,entity.tickCount+partial,yaw,material.mesh(pose,buffers,RenderType.debugQuads()));
            pose.popPose();
            super.render(entity,yaw,partial,pose,buffers,light);
        }
        abstract void draw(T entity,float time,float yaw,Mesh m);
    }
    private static final class SigilRenderer extends Model<Sigil> {
        SigilRenderer(EntityRendererProvider.Context ctx) { super(ctx,RemixMaterial.SIGIL); }
        // Even with the crosshair on a lock, its instructions belong to the demo.
        @Override protected boolean shouldShowName(Sigil s) { return s.isCustomNameVisible(); }
        @Override void draw(Sigil s,float time,float yaw,Mesh m) {
            if(s.facing()>=0) { CastleArt.armour(m,time,s.facing()); return; }
            int color=0xff000000|s.color();
            m.box(0,.08,0,.59,.16,.59,0xff4a3157);
            m.box(0,.34,0,.13,.52,.13,0xffe9b857);
            m.ring(new Vec3(0,.12,0),.57,.08,color);
            m.p.translate(0,.95+.055*Math.cos(time*.2),0);
            m.p.mulPose(Axis.YP.rotation(time*.05f));
            m.p.mulPose(Axis.ZP.rotationDegrees(45));
            m.box(0,0,0,.46,.46,.46,color);
            for (int i=0;i<4;i++) {
                m.p.mulPose(Axis.ZP.rotationDegrees(90));
                m.box(.43,0,0,.07,.88,.08,color);
                m.box(.43,.43,0,.13,.13,.13,0xfffff7c2);
            }
        }
    }
    private static final class KnightRenderer extends Model<ApocalypseKnight> {
        KnightRenderer(EntityRendererProvider.Context ctx) { super(ctx,RemixMaterial.KNIGHT); shadowRadius=1.2f; }
        @Override void draw(ApocalypseKnight k,float time,float yaw,Mesh m) {
            if(k.waitingInRift()) return;
            if(k.isDeadOrDying() && (k.ritual()==6 || KnightRequiem.active())) return;
            if(k.ritual()==0) {
                m.p.pushPose();
                m.p.mulPose(entityRenderDispatcher.cameraOrientation());
                Firmament.draw(m,time,k.aspect(),k.flying(),k.broken(),k.motion());
                m.p.popPose();
            }
            m.p.mulPose(Axis.YP.rotationDegrees(-yaw-90));
            if (k.hurtTime>0) m.flash=k.hurtTime*.036f;
            KnightModel.draw(m,time,k);
        }
    }

    static final class Mesh {
        final PoseStack p;
        private VertexConsumer out;
        private final RemixMaterial.Pages pages;
        private final QuadBatches batches;
        private final Vector3f normal;
        private int corner;
        float flash,ghost;
        Mesh(PoseStack pose,VertexConsumer out) {
            this.p=pose; this.out=out; batches=null; pages=null; normal=null;
        }
        Mesh(PoseStack pose,QuadBatches batches) {
            this.p=pose; this.batches=batches; out=null; pages=null; normal=null;
        }
        Mesh(PoseStack pose,RemixMaterial.Pages pages) {
            this.p=pose; this.pages=pages; batches=null; normal=new Vector3f();
        }
        void cage(Vec3 c,double r,int color) {
            boolean active=(color&0xffffff)==0xe4a1ff;
            int lilac=(color&0xffffff)|((active?180:108)<<24);
            int rim=(color&0xffffff)|((active?122:64)<<24);
            Vec3 apex=c.add(0,6.2,0);
            for (int i=0;i<4;i++) {
                int x=i==0||i==3?-1:1, z=i<2?-1:1;
                Vec3 foot=c.add(x*r,0,z*r), high=foot.add(0,4.15,0);
                Vec3 next=i%2==0?c.add(-x*r,0,z*r):c.add(x*r,0,-z*r);
                beam(foot,high,.17,lilac);
                beam(foot,next,.075,lilac);
                beam(high,next.add(0,4.15,0),.11,lilac);
                beam(high,apex,.075,rim);
                for (int j=1;j<6;j++) {
                    Vec3 pole=foot.lerp(next,j/6.);
                    beam(pole,pole.add(0,4.15,0),.041,rim);
                }
                Vec3 corner=high.add(0,.93,0);
                beam(high.add(x*.27,0,z*.27),corner,.10,lilac);
                beam(high.add(-x*.27,0,-z*.27),corner,.10,lilac);
                Vec3 jewel=apex.add(x*.62,.82,z*.62);
                beam(apex,jewel,.108,lilac);
                beam(jewel,apex.add(0,1.64,0),.108,lilac);
            }
            if (active) {
                box(c.x,c.y+7.02,c.z,.39,.76,.39,0xffc3faff);
                beam(apex.add(0,1.64,0),apex.add(0,4.1,0),.14,0xc887eaff);
            }
        }
        void ring(Vec3 center,double r,double w,int color) {
            if (r<=.02) return;
            int count=Mth.clamp((int)(r*9),16,72);
            Vec3 prev=center.add(r,0,0);
            for (int i=1;i<=count;i++) {
                double angle=2*Math.PI*i/count;
                Vec3 pos=center.add(r*Math.cos(angle),0,r*Math.sin(angle));
                beam(prev,pos,w,color);
                prev=pos;
            }
        }
        void beam(Vec3 a,Vec3 b,double width,int color) {
            Vec3 axis=b.subtract(a);
            if (axis.lengthSqr()<.00001 || width<=0) return;
            Vec3 side=axis.cross(axis.horizontalDistanceSqr()<.00001?new Vec3(1,0,0):new Vec3(0,1,0)).normalize().scale(width/2);
            Vec3 up=axis.cross(side).normalize().scale(width/2);
            quad(a.add(side),b.add(side),b.subtract(side),a.subtract(side),color);
            quad(a.add(up),b.add(up),b.subtract(up),a.subtract(up),color);
        }
        void quad(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int color) {
            if(normal!=null) {
                // The diagonals also work for triangle caps with a repeated corner.
                Vec3 n=c.subtract(a).cross(d.subtract(b));
                face((float)n.x,(float)n.y,(float)n.z);
            }
            v(a.x,a.y,a.z,color); v(b.x,b.y,b.z,color); v(c.x,c.y,c.z,color); v(d.x,d.y,d.z,color);
        }
        private void face(float x,float y,float z) {
            if(normal==null) return;
            // Pass local normals and the pose separately. Remix applies the bone transform itself.
            normal.set(x,y,z);
            if(normal.lengthSquared()>1e-20f) normal.normalize();
            else normal.set(0,1,0);
            corner=0;
        }
        private int shade(int color,float f) {
            int red=(int)(((color>>16&255)*(1-flash)+flash*255)*f);
            int green=(int)((color>>8&255)*f*(1-flash*.7f));
            int blue=(int)((color&255)*f*(1-flash*.7f));
            return (color&0xff000000)|(red<<16)|(green<<8)|blue;
        }
        void box(double x,double y,double z,double w,double h,double depth,int color) {
            double l=x-w/2,r=x+w/2,b=y-h/2,t=y+h/2,n=z-depth/2,f=z+depth/2;
            int c=shade(color,.65f);
            face(-1,0,0);
            v(l,b,n,c);v(l,b,f,c);v(l,t,f,c);v(l,t,n,c);
            c=shade(color,.92f);
            face(1,0,0);
            v(r,b,n,c);v(r,t,n,c);v(r,t,f,c);v(r,b,f,c);
            c=shade(color,.8f);
            face(0,0,-1);
            v(l,b,n,c);v(l,t,n,c);v(r,t,n,c);v(r,b,n,c);
            face(0,0,1);
            v(l,b,f,c);v(r,b,f,c);v(r,t,f,c);v(l,t,f,c);
            c=shade(color,.49f);
            face(0,-1,0);
            v(l,b,n,c);v(r,b,n,c);v(r,b,f,c);v(l,b,f,c);
            c=shade(color,1);
            face(0,1,0);
            v(l,t,n,c);v(l,t,f,c);v(r,t,f,c);v(r,t,n,c);
        }
        private void v(double x,double y,double z,int color) {
            if (ghost>0) {
                int r=color>>16&255,g=color>>8&255,b=color&255;
                int l=(r+2*g+b)/4;
                int a=(int)((color>>>24)*ghost*(l<90?.70:.9));
                color=(a<<24)|((26+l/2)<<16)|(Math.min(255,55+l)<<8)|Math.min(255,140+l);
            }
            if(pages!=null && corner==0) out=pages.nextQuad((color>>>24)!=255);
            var vertex=(batches==null?out:batches.next()).addVertex(p.last(),(float)x,(float)y,(float)z).setColor(color);
            if(normal!=null) {
                // The model already shades its own facets. Keep the silhouette readable at midnight.
                vertex.setUv(corner==1||corner==2?1:0,corner<2?1:0)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(p.last(),normal.x,normal.y,normal.z);
                corner++;
            }
        }
    }
}
