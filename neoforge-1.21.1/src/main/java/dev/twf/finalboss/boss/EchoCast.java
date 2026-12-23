package dev.twf.finalboss.boss;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/** Realm-wide echoes reserve one server level. A rehearsal belongs only to its own knight. */
@EventBusSubscriber(modid = "twffinalboss")
final class EchoCast extends Cast {
    private static final ResourceLocation TWILIGHT = ResourceLocation.fromNamespaceAndPath("twilightforest","twilight_forest");
    private static final Map<ServerLevel,EchoCast> ACTIVE = new HashMap<>();
    private final Map<ServerPlayer,Mark> marks = new HashMap<>();
    private final EchoThrows throwsInFlight = new EchoThrows();
    private final EchoPattern pattern;
    private final boolean practice, global;
    private final int damage;
    private final boolean finalPhase;
    private EchoFront front;

    private static final class Mark {
        final int join;
        Vec3 anchor, shelter, rift, source;
        int safeWave = -1, struck = -1;

        Mark(int join, ServerPlayer p) {
            this.join = join;
            anchor = floor(p);
        }
    }

    EchoCast(ApocalypseKnight boss, int phase, int variant) {
        super(boss, 200+variant);
        pattern = EchoPattern.values()[variant];
        damage = pattern.damage + (phase >= 3 ? 4 : 0);
        finalPhase = phase >= 3;
        practice = boss.range!=null;
        global = !practice && boss.world().dimension().location().equals(TWILIGHT);
        if (!practice && ACTIVE.putIfAbsent(boss.world(), this) != null)
            throw new IllegalStateException("Echo already active in this dimension");
    }

    static boolean busy(ServerLevel level) { return ACTIVE.containsKey(level); }

    // Frame 70 freezes the weapon socket. The first ARC leaves six ticks later.
    // Only the opening sky accelerates. Never advance a thrown trophy by visual frames.
    private static int captureTick(boolean finale) { return finale?4:14; }
    static int frame(int elapsed,boolean finale) {
        int capture=captureTick(finale);
        if (elapsed<0) return elapsed;
        if (elapsed>=capture) return 70+elapsed-capture;
        // Four ticks cannot divide the tracked pattern's frame-60 lock evenly.
        if (finale && elapsed==3) return 60;
        return 70*elapsed/capture;
    }

    int frame(int elapsed) { return frame(elapsed,finalPhase); }
    private int liveTick(int visual) { return visual-70+captureTick(finalPhase); }

    private static boolean inRange(ServerPlayer p) {
        var knight=TowerEvents.current(p);
        return knight!=null && knight.range!=null;
    }

    static void practiceThrow(ServerPlayer p) {
        if (p==null || !inRange(p) || !p.getMainHandItem().isEmpty()) return;
        attempt(p,InteractionHand.MAIN_HAND);
    }

    private void send(ServerPlayer p,int tick,Vec3 rift,boolean safety,EchoFront pose) {
        if(boss.showing()) {
            // Four local strikes share a single sky and sound for each observer.
            if(p!=boss.focus()) return;
            var frame=new EchoNetwork.Frame(pattern,tick,null,true,pose,true);
            for(var viewer:boss.team()) EchoNetwork.send(viewer,frame);
        } else EchoNetwork.send(p,new EchoNetwork.Frame(pattern,tick,rift,safety,pose,practice));
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            EchoCast cast = ACTIVE.get(level);
            if (cast != null) cast.close();
        }
    }

    static boolean attempt(ServerPlayer p, InteractionHand hand) {
        EchoCast cast;
        var knight=TowerEvents.current(p);
        if (knight!=null && knight.range!=null) {
            if (knight.showing() || !(knight.cast instanceof EchoCast local) || !local.practice) return false;
            cast=local;
        } else {
            cast=ACTIVE.get(p.serverLevel());
        }
        if (cast == null || cast.t >= cast.liveTick(EchoPattern.END) || !p.isAlive() || p.isRemoved()
                || p.isSpectator() || p.level()!=cast.boss.level()) return false;
        Mark mark = cast.marks.get(p);
        if (mark == null && !cast.global) return false;
        if (mark != null) cast.throwsInFlight.launch(p,hand,cast.boss,cast.pattern,mark.rift,cast.t);
        return true;
    }

    @Override String name() { return "旧王回响 · " + pattern.name; }
    @Override boolean allows(ServerPlayer p) { return false; }

    @Override void tick() {
        if (t == 0) boss.pose(boss.center().add(0,9,0),boss.focus().position(),true);
        if (throwsInFlight.advance(boss,t)) {
            for (ServerPlayer p : marks.keySet()) {
                if (p.isRemoved() || p.level()!=boss.level() || (practice ? TowerEvents.current(p)!=boss : inRange(p))) continue;
                send(p,-2,null,false,null);
                p.playNotifySound(SoundEvents.AMETHYST_CLUSTER_BREAK,SoundSource.HOSTILE,1,1.4f);
            }
            marks.clear();
            Fx fx = boss.fx();
            fx.cue(Fx.Cue.IMPACT,boss.origin(),boss.position().add(0,1.5,0),0xB781FF,10);
            finish(boss.landing(),120,true);
            return;
        }
        int visual=frame(t);
        if (visual>=EchoPattern.END) {
            throwsInFlight.expire(boss);
            finish();
            return;
        }
        volley(visual);
    }

    private void volley(int t) {
        List<ServerPlayer> audience = global ? boss.world().players() : boss.targets();
        marks.keySet().removeIf(p -> {
            if (!p.isRemoved() && p.isAlive() && p.level()==boss.level()
                    && (global ? !inRange(p) : audience.contains(p))) return false;
            if (!p.isRemoved()) send(p,-1,null,false,null);
            return true;
        });
        int wave = EchoPattern.wave(t), lock = pattern.lock(wave), age = t - EchoPattern.impact(wave);
        List<EchoPattern.Shape> shapes = pattern.shapes(wave,age);
        boolean gatewayOpened = false;
        if (t==0 || t==120) {
            if (global || practice) front=new EchoFront(boss.origin(),boss.getYRot(),finalPhase);
            boss.fx().cue(Fx.Cue.RIFT,boss.origin(),boss.position().add(0,4,0),EchoEffects.color(pattern),t==0 && !finalPhase?20:10);
        }
        for (ServerPlayer p : List.copyOf(audience)) {
            if (!p.isAlive() || p.isRemoved() || p.level()!=boss.level() || global && inRange(p)) continue;
            Mark mark = marks.computeIfAbsent(p, key -> new Mark(t,key));
            boolean joined = t == mark.join;
            if (joined) {
                p.playNotifySound(SoundEvents.BELL_BLOCK,SoundSource.HOSTILE,1,.64f);
            }
            if (joined || t%10 == 0) {
                // Short-circuit before testing sight across unloaded or distant chunks.
                boolean distant = p.distanceToSqr(boss)>32*32 || !p.hasLineOfSight(boss);
                if (!distant) mark.rift = null;
                else if (mark.rift == null) mark.rift = Vec3.directionFromRotation(-11,p.getYRot());
            }
            if (t<=lock) mark.anchor = floor(p);
            if (t==120) mark.shelter = null;
            boolean late = mark.join > EchoPattern.impact(wave)-30;
            Fx fx = boss.personalFx(p);
            // The first image of each weapon is cast from the same portal as the trophy target.
            if ((t==0 || t==120 || joined) && !late) {
                Vec3 socket=mark.rift==null ? boss.origin() : p.getEyePosition().add(mark.rift.scale(EchoThrows.DEPTH));
                Vec3 seed=EchoEffects.crown(pattern,mark.anchor,wave==1);
                if (socket.distanceToSqr(seed)<48*48)
                    fx.cue(Fx.Cue.LINK,socket,seed,EchoEffects.color(pattern),t==0 && finalPhase?10:16);
            }
            // Both locks have settled by -30. Snapshot the source as well as the geometry:
            // even a teleport during the volley must not draw a trail across the world.
            if (age==-30) {
                Vec3 origin = boss.origin();
                if (mark.rift==null && mark.anchor.distanceToSqr(origin)<40*40) {
                    mark.source=origin;
                } else {
                    int tone=EchoEffects.color(pattern);
                    if (!gatewayOpened) {
                        Vec3 gate=boss.position().add(0,4,0);
                        boss.fx().cue(Fx.Cue.RIFT,origin,gate,tone,24);
                        boss.fx().cue(Fx.Cue.BOLT,origin,gate,tone,6);
                        gatewayOpened=true;
                    }
                    mark.source=mark.anchor.add(0,5.25,0);
                    Vec3 projection=mark.rift==null ? mark.source.add(0,3,0)
                            : p.getEyePosition().add(mark.rift.scale(EchoThrows.DEPTH));
                    if (projection.distanceToSqr(mark.source)>32*32) projection=mark.source.add(0,3,0);
                    fx.cue(Fx.Cue.RIFT,projection,mark.source,tone,24);
                }
            }
            if (!late && !p.isSpectator() && t>=lock && mark.safeWave != wave) {
                mark.safeWave = wave;
                if (!canDodge(p,mark.anchor,shapes)) mark.shelter = floor(p);
            }
            if (joined || t<70 || t%5 == 0 || t==lock)
                send(p,t,mark.rift,late || mark.shelter!=null,joined || t==120 ? front : null);
            if (t==lock) boss.aim.mark(p,1+liveTick(EchoPattern.impact(wave))-this.t);
            if ((!boss.showing() || p==boss.focus()) && (t==lock || age==0 || t==120)) p.playNotifySound(age==0 ? SoundEvents.TRIDENT_THUNDER.value() :
                    SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.HOSTILE,age==0?.42f:1,age==0?1.45f:.78f);
            if (!late && age>=-24 && age<18)
                EchoEffects.fire(fx,pattern,wave,age,mark.source,mark.anchor,shapes);
            if (t<70 || t%2 == 0 || t==lock || age>=0)
                EchoEffects.show(fx,pattern,t,mark.anchor,mark.shelter);
            if (late || age<0 || mark.struck==wave || p.isCreative() && !practice || p.isSpectator()) continue;
            if (mark.shelter!=null && distance(p.position(),mark.shelter) <= 1.05) continue;
            if (inside(shapes,p.position().subtract(mark.anchor))) {
                mark.struck = wave;
                boss.hurtPlayer(p,damage);
            }
        }
    }

    private static Vec3 floor(ServerPlayer p) {
        Vec3 feet = p.position();
        if (p.onGround()) return feet;
        var below = p.level().clip(new ClipContext(feet.add(0,.08,0),feet.add(0,-6,0),
                ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,p));
        return below.getType()==HitResult.Type.BLOCK ? below.getLocation() : feet;
    }

    private static boolean inside(List<EchoPattern.Shape> shapes,Vec3 pos) {
        for (var shape : shapes) if (shape.contains(pos.x,pos.z)) return true;
        return false;
    }

    private static double distance(Vec3 a,Vec3 b) { return Math.hypot(a.x-b.x,a.z-b.z); }

    /** Fast conservative fallback in sealed caves: look for an unobstructed walk to safe footing. */
    private static boolean canDodge(ServerPlayer p, Vec3 anchor, List<EchoPattern.Shape> forecast) {
        Vec3 local = p.position().subtract(anchor);
        if (!inside(forecast,local)) return true;
        for (int i=0;i<16;i++) {
            double a=i*Math.PI/8;
            for (int step=1;step<=10;step++) {
                double dx=Math.cos(a)*step*.5, dz=Math.sin(a)*step*.5;
                AABB box = p.getBoundingBox().move(dx,0,dz);
                if (!p.level().hasChunkAt(BlockPos.containing(box.getCenter())) || !p.level().noCollision(p,box)) break;
                if (!inside(forecast,local.add(dx,0,dz)) && !p.level().noCollision(p,box.move(0,-1.2,0)))
                    return true;
            }
        }
        return false;
    }

    @Override void close() {
        if (!practice && !ACTIVE.remove(boss.world(),this)) return;
        for (ServerPlayer p : marks.keySet()) if (!p.isRemoved()) send(p,-1,null,false,null);
        marks.clear();
        throwsInFlight.refund(boss.world());
    }
}
