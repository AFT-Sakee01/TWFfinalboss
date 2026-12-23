package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Reuse authoritative animation cues. No per-particle or per-frame audio packets.
 *  All recordings are mono, so OpenAL can position each emitter in the world. */
final class KnightAudio {
    private KnightAudio() {}
    private enum Voice {
        SPURS("spurs",9), CRUSH("crush",9), GALLOP("gallop",24), RUSH("rush",18),
        SPECTER("specter",51), FRACTURE("fracture",16), CLEAVE("cleave",8), BOLT("bolt",5);
        final SoundEvent event;
        final int gap;
        long next;
        Voice(String name,int gap) {
            this.gap=gap;
            event=SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(TwfFinalBoss.ID,"knight."+name));
        }
    }
    private record Strike(long at, Voice voice,Vec3 point,float vol,float pitch) {}
    private static final Deque<Strike> pending=new ArrayDeque<>();
    private static int lastId,move,age,airTime;
    private static float hooves,wind;
    private static long last,now;
    private static int bursts;
    private static final Deque<Pass> moving=new ArrayDeque<>();

    static void clear() {
        move=lastId=age=bursts=airTime=0;
        hooves=wind=0;
        pending.clear();
        for(var sound:moving) sound.finish();
        moving.clear();
        for(var voice:Voice.values()) voice.next=0;
    }
    private static boolean accept(Voice voice) {
        if(now!=last) {last=now;bursts=0;}
        if(now<voice.next || bursts>=3) return false;
        bursts++;
        voice.next=now+voice.gap;
        return true;
    }
    private static void play(Voice v,Vec3 point,float volume,float pitch) {
        var level=Minecraft.getInstance().level;
        if(level==null || !accept(v)) return;
        level.playLocalSound(point.x,point.y,point.z,v.event,SoundSource.HOSTILE,volume,pitch,false);
    }
    private static void later(int delay,Voice voice,Vec3 origin,float vol,float pitch) {
        if(delay<=0) play(voice,origin,vol,pitch);
        else if(pending.size()<16) pending.addLast(new Strike(now+delay,voice,origin,vol,pitch));
    }
    /** A short one-shot tied to the rider, or to a moving line through the arena. */
    private static final class Pass extends AbstractTickableSoundInstance {
        private final ApocalypseKnight rider;
        private final Fx.Path path;
        private final Voice voice;
        private final int duration;
        private final float base,gain;
        private int elapsed;
        Pass(Voice v,ApocalypseKnight rider,Fx.Path path,int ticks,float volume,float pitch) {
            super(v.event,SoundSource.HOSTILE,SoundInstance.createUnseededRandom());
            this.rider=rider;
            this.path=path;
            voice=v;
            duration=ticks;
            gain=volume;
            this.volume=rider==null?volume:.16f*volume;
            this.pitch=base=pitch;
            Vec3 a=rider==null?path.from():rider.position().add(0,1,0);
            x=a.x;y=a.y;z=a.z;
        }
        void finish() { stop(); }
        @Override public void tick() {
            if(++elapsed>duration) { stop(); return; }
            Vec3 at;
            if(rider!=null) {
                // A bank changes MOVE twice. Keep the same spatial emitter and
                // release it gently when the horse slows down or touches down.
                float target=rider.isAlive() && rider.getId()==lastId ? (voice==Voice.GALLOP?hooves:wind) : 0;
                volume=Mth.lerp(.38f,volume,gain*target);
                if(duration-elapsed<6) volume*=(duration-elapsed+1)/7f;
                if(target==0 && volume<.009f) { stop(); return; }
                at=rider.position().add(0,1,0);
            } else {
                at=PatternGeometry.trajectory(path.kind(),path.from(),path.to(),(double)elapsed/duration);
                if(duration-elapsed<4) volume*=.63f;
            }
            Vec3 eye=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            double speed=eye.distanceTo(new Vec3(x,y,z))-eye.distanceTo(at);
            float targetPitch=base*(float)(1+Mth.clamp(speed*.057,-.145,.145));
            pitch=rider==null?targetPitch:Mth.lerp(.32f,pitch,targetPitch);
            x=at.x;y=at.y;z=at.z;
        }
    }
    private static void pass(Voice v,ApocalypseKnight k,Fx.Path path,int ticks,float vol,float pitch) {
        if(!accept(v)) return;
        var sound=new Pass(v,k,path,ticks,vol,pitch);
        moving.addLast(sound);
        Minecraft.getInstance().getSoundManager().play(sound);
    }
    private static void ride(ApocalypseKnight k,int id) {
        int kind=KnightTransit.active(id)?KnightTransit.kind(id):0;
        boolean circle=KnightOrbit.direction(id)!=0 || kind==KnightTransit.BANK;
        Vec3 step=k.position().subtract(k.getPosition(0));
        double speed=step.length();
        // Ordinary airborne holds are quiet. A plunge has its own accelerating
        // pass, so leave the impact and the following shock wave room to speak.
        boolean holding=kind==0 && !circle && (speed<.2 || speed>5.2 || step.y<-.4);
        if(kind==KnightTransit.SHIFT || kind==0 && !k.flying() || holding) {
            hooves=wind=0;
            airTime=0;
            return;
        }
        float u=kind==0?0:Mth.clamp(k.motionTime(k.tickCount+1f)/KnightTransit.duration(id),0f,1f);
        float lift=switch(kind) {
            case KnightTransit.RISE -> Mth.clamp(u*3,0f,1f);
            case KnightTransit.LAND -> k.flying()?Mth.clamp((.8f-u)*4,0f,1f):0;
            default -> 1;
        };
        float stride=Mth.clamp((float)step.horizontalDistance()*.74f,0f,1f);
        hooves=lift*(circle?.63f+.37f*stride:.14f+.72f*stride);
        wind=lift*Mth.clamp((float)(.23+speed*.34-step.y*.12),.2f,1f);
        int beat=airTime++;
        if(beat==0 && (circle || kind==KnightTransit.RISE && KnightOrbit.direction(KnightTransit.to(id))!=0))
            play(Voice.SPECTER,k.position().add(0,1,0),.67f,.92f);
        if(kind==KnightTransit.RISE && age==2) play(Voice.SPURS,k.position(),.42f,.83f);
        // The samples run for about 36 ticks at these pitches. Stagger the
        // two layers, with a short overlap between successive recordings.
        if(beat%31==3 && hooves>.045f) pass(Voice.GALLOP,k,null,36,.49f,1.08f);
        if(beat%32==6 && wind>.08f) pass(Voice.RUSH,k,null,37,.61f,.94f);
    }
    static void tick(Fx.Scene scene,long tick) {
        now=tick;
        moving.removeIf(Pass::isStopped);
        while(moving.size()>12) moving.removeFirst().finish();
        pending.removeIf(s->{
            if(s.at>now) return false;
            play(s.voice,s.point,s.vol,s.pitch);
            return true;
        });
        var level=Minecraft.getInstance().level;
        if(scene==null || level==null || !(level.getEntity(scene.owner()) instanceof ApocalypseKnight k)) {
            move=lastId=airTime=0;
            hooves=wind=0;
            return;
        }
        int id=k.motion();
        if(k.getId()!=lastId) airTime=0;
        if(id!=move || k.getId()!=lastId) {
            move=id;lastId=k.getId();age=0;
        }
        ride(k,id);
        if(id==0) return;
        int t=age++;
        if(id==5 && t==PatternGeometry.SWEEP_START) play(Voice.CLEAVE,k.position(),.88f,1.33f);
        if(id==6 && t==0) play(Voice.SPURS,k.position(),.65f,.86f);
        if(id==14 && t==PatternGeometry.CLOCK_SEED) play(Voice.CRUSH,scene.sites().get(0),.68f,.66f);
    }

    static void frame(Fx.Frame frame,long tick) {
        now=tick;
        if(frame.scene()!=null && frame.scene().radius()==0) {
            clear(); return;
        }
        for(var s:frame.shapes()) {
            if(s.kind()==Fx.Kind.BURST && (s.color()&0x00ff00)>=0xd000)
                play(Voice.FRACTURE,s.a(),.35f,1.23f);
            if(s.kind()!=Fx.Kind.CLOCK) continue;
            int t=s.color()>>>24;
            int swing=t-PatternGeometry.CLOCK_START;
            if(swing<0 || swing%12!=0) continue;
            double a=PatternGeometry.clockAngle((int)s.width(),t);
            var arm=PatternGeometry.radial(a,s.width()*.73);
            Vec3 eye=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            Vec3 point=s.a().add(0,.85,0);
            point=eye.subtract(point).dot(arm)>0?point.add(arm):point.subtract(arm);
            play(Voice.CLEAVE,point,.64f,swing%24==0?.87f:.73f);
            if(swing%24==0) later(3,Voice.FRACTURE,point,.45f,.84f);
        }
        boolean row=false;
        for(var p:frame.paths()) {
            Vec3 a=p.from(),b=p.to();
            int life=p.duration();
            switch(p.kind()) {
                case VOLLEY,HOOF -> {
                    if(row) break;
                    row=true;
                    boolean hoof=p.kind()==Fx.Cue.HOOF;
                    Vec3 rack=a.lerp(b,.5);
                    int delay=hoof?PatternGeometry.wallLaunch(true)-PatternGeometry.WALL_FORM:SpearFlight.release(p);
                    if(delay>0) play(Voice.SPURS,rack,.75f,.88f);
                    later(delay,hoof?Voice.GALLOP:Voice.BOLT,rack,.97f,hoof?.88f:.82f);
                    if(!hoof) later(delay+Math.round(.6f*SpearFlight.crossing(p)),Voice.CLEAVE,rack.add(SpearFlight.front(p).scale(12)),.67f,.86f);
                }
                case HORSE -> {
                    if(life>1) {
                        pass(Voice.GALLOP,null,p,life,.82f,life<=14?1.35f:1.01f);
                        play(Voice.CLEAVE,a,.69f,.85f);
                    } else play(Voice.SPURS,b,.38f,1.18f);
                }
                case CRASH -> play(Voice.CRUSH,b,life>=26?1f:.67f,life>=26?.8f:1.21f);
                case PLUNGE -> pass(Voice.CLEAVE,null,p,life,.92f,1.10f);
                case STAMP -> play(Voice.SPECTER,a,.55f,1.14f);
                case HOLLOW,SHOCK -> play(Voice.RUSH,a,.64f,life<=14?1.38f:.92f);
                case RIFT -> play(Voice.SPECTER,a,.58f,.79f);
                case PIN,SHELL,HEAVY_DART -> play(Voice.BOLT,a,.81f,p.kind()==Fx.Cue.PIN?1.12f:.9f);
                case DART -> pass(Voice.BOLT,null,p,life,.42f,1.45f);
                case SWEEP,THUNDER_SWEEP -> play(Voice.RUSH,a,.55f,1.15f);
                case SOLAR,LUNAR -> play(Voice.FRACTURE,a,.68f,p.kind()==Fx.Cue.SOLAR?.76f:.95f);
                case SHIELD,WAVE -> play(Voice.CLEAVE,a,.6f,1.1f);
                case IMPACT,VERDICT -> play(Voice.CRUSH,b,.88f,.96f);
                case BOUNCE -> play(Voice.SPURS,a,.54f,1.12f);
                case RETURN -> pass(Voice.CLEAVE,null,p,Math.max(10,life),.47f,1.24f);
                case DRAW,ARC -> play(Voice.RUSH,a,.43f,1.26f);
                case LINK -> play(Voice.SPURS,a,.38f,1.1f);
                case BOLT -> play(Voice.SPURS,a,.37f,1.37f);
            }
        }
    }
}
