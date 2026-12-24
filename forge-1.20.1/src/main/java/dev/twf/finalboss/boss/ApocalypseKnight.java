package dev.twf.finalboss.boss;

import dev.twf.finalboss.combat.WeaponCombat;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** One entity for mount and rider. Casts own no clocks or world state after close(). */
public final class ApocalypseKnight extends PathfinderMob implements Enemy, WeaponCombat.EncounterTarget {
    private static final EntityDataAccessor<Integer> FORM = SynchedEntityData.defineId(ApocalypseKnight.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ASPECT = SynchedEntityData.defineId(ApocalypseKnight.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> MOVE = SynchedEntityData.defineId(ApocalypseKnight.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> COUNTER = SynchedEntityData.defineId(ApocalypseKnight.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> REST = SynchedEntityData.defineId(ApocalypseKnight.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> TOLL = SynchedEntityData.defineId(ApocalypseKnight.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> RITE = SynchedEntityData.defineId(ApocalypseKnight.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> UNSEATED = SynchedEntityData.defineId(ApocalypseKnight.class,EntityDataSerializers.LONG);
    final KnightSeals seals=new KnightSeals(this);
    void unseat(){entityData.set(UNSEATED,level().getGameTime());}
    float fallAge(float time){
        long start=entityData.get(UNSEATED);
        return start<0?-1:Math.max(0,level().getGameTime()-start+time-tickCount);
    }
    private int invocation;
    int ritual() { return entityData.get(RITE)>>>8; }
    float ritualAge(float time) {
        int frame=entityData.get(RITE)&255;
        return Math.max(0,frame+(time-tickCount)-(level().isClientSide?1:0));
    }
    private void ritualFrame(int id,int age) {
        entityData.set(RITE,(id<<8)|age);
        if(id!=0) KnightRite.emit(this,id,age);
    }
    int toll() { return entityData.get(TOLL); }
    private boolean revealed;
    private int poseStart, restStart;
    private boolean tired;
    int rest() { return entityData.get(REST); }
    float restAge(float time) { return time-restStart; }
    private int lastScene=-1;
    private final ServerBossEvent bar = new ServerBossEvent(Component.literal("天启骑士"),
            BossEvent.BossBarColor.YELLOW,BossEvent.BossBarOverlay.PROGRESS);
    private final List<ServerPlayer> party = new ArrayList<>();
    // Only original casualties of this still-running fight can return.
    private final Set<UUID> fallen = new HashSet<>();
    private final Map<Integer,Sigil> sigils = new HashMap<>();
    final DungeonMirror mirror=new DungeonMirror(this);
    private final Fx effects = new Fx(party);
    final Aftershock aftershock=new Aftershock(this);
    final Airborne airborne=new Airborne(this);
    final KnightAim aim=new KnightAim(this);
    final OuterSpears spears=new OuterSpears(this);
    final RelicReprisal reprisal=new RelicReprisal();
    final TowerJudgement judgement=new TowerJudgement(this);
    final Rotation rotation = new Rotation();
    TowerArena arena;
    RangeSession range;
    Cast cast;
    int countdown=KnightRite.COUNTDOWN, recovery, forced;
    private int coopTurn;
    private static final float MAX_HIT=20;
    private float scale=1;
    private boolean closed, training, rewarded, resumeAir;
    private LastJudgment finale;
    private boolean survived;
    boolean inFinale() { return finale!=null; }
    int finaleAge() { return finale==null?Integer.MIN_VALUE:finale.age; }
    private Landing pending;
    private KnightTransit transit;
    private int staged;
    private boolean needsEntry;
    private int combo, followUp;
    private Vec3 hoverOrigin;
    private int ascent;
    private Vec3 liftOff;
    private final CastlePursuit pursuit=new CastlePursuit();
    private final KnightNavigation route=new KnightNavigation();
    int orbitQuarter;
    private record Landing(Vec3 pos,int ticks,boolean broken) {}

    ApocalypseKnight(EntityType<? extends ApocalypseKnight> type, Level level) {
        super(type,level);
        setNoAi(true);
        setNoGravity(true);
        setPersistenceRequired();
        xpReward=0;
    }
    @Override protected void defineSynchedData() { super.defineSynchedData(); entityData.define(FORM,0); entityData.define(ASPECT,0); entityData.define(MOVE,0); entityData.define(COUNTER,-1); entityData.define(REST,0); entityData.define(TOLL,0); entityData.define(RITE,0); entityData.define(UNSEATED,-1L); }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (MOVE.equals(key)) poseStart=tickCount;
        if (REST.equals(key)) restStart=tickCount;
    }
    @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int steps,boolean teleport) {
        // A streamed dive already has a position every tick. Vanilla's extra three-tick
        // smoothing would leave the rider several blocks above the first ground fragments.
        boolean diving=level().isClientSide && y<getY()-.15 && (flying() || motion()==0 && steps>1);
        // The same one-tick interpolation must hold throughout a bank. Switching from
        // three ticks to one mid-turn can jump the horse ahead of its own trail.
        boolean circling=level().isClientSide && (KnightOrbit.direction(motion())!=0 || KnightTransit.active(motion()));
        super.lerpTo(x,y,z,yaw,pitch,diving || circling || aerialPose() || ritual()!=0 ? 1 : steps,teleport);
    }
    int motion() { return entityData.get(MOVE); }
    private boolean aerialPose() { return WeaponPose.winged(motion()); }
    @Override public net.minecraft.world.phys.AABB getBoundingBoxForCulling() {
        var box=super.getBoundingBoxForCulling();
        return aerialPose() || ritual()!=0?box.inflate(7):box;
    }
    // Reserve pose frames 0..39 for the passive guard. Only a successful block starts the thrust.
    void counter(int tick) { entityData.set(COUNTER,tick); }
    private int counterOffset() {
        int start=entityData.get(COUNTER);
        return motion()==6 && start>=0 ? PatternGeometry.GUARD_TICKS-start : 0;
    }
    boolean rapid() { return AerialCast.isAir(motion()); }
    float motionTime(float time) {
        float elapsed=time-poseStart+counterOffset();
        if(!rapid()) return elapsed;
        // The server may be solving the first of two frames within one game tick.
        if(cast!=null) return cast.t+(time-tickCount);
        float rate=AerialCast.rate(motion());
        int end=AerialCast.duration(motion());
        return elapsed*rate<=end?elapsed*rate:end+elapsed-end/rate;
    }
    Vec3 origin() { return WeaponPose.point(this); }
    Vec3 shieldSocket() { return WeaponPose.shield(this); }
    int aspect() { return entityData.get(ASPECT); }
    @Override public boolean isPushable() { return false; }
    @Override public void push(Entity e) {}
    @Override public boolean canChangeDimensions() { return false; }
    @Override public boolean isPersistenceRequired() { return true; }
    @Override public boolean canBeAffected(net.minecraft.world.effect.MobEffectInstance effect) { return false; }
    @Override public Component getTypeName() { return Component.literal("天启骑士"); }

    public boolean armorPractice() { return training || range!=null; }
    public static boolean armorPractice(ServerPlayer p) {
        var knight=TowerEvents.current(p);
        return knight!=null && knight.armorPractice();
    }
    boolean demo() { return range!=null && range.demo(); }
    boolean airBattle() { return range==null ? rotation.phase>=4 : range.airPractice(); }
    void closeIn() { pursuit.closeIn(this,focus().position()); }
    boolean needsApproach() { return pursuit.needsApproach(this); }
    boolean flying() { return (entityData.get(FORM)&1)!=0; }
    boolean broken() { return (entityData.get(FORM)&2)!=0; }
    ServerLevel world() { return (ServerLevel)level(); }
    Vec3 center() { return arena.sites[0]; }
    int radius() { return arena.radius; }
    List<ServerPlayer> team() { return List.copyOf(party); }
    boolean showing() { return range!=null && range.program!=null; }
    List<ServerPlayer> targets() { return showing()?range.program.targets():team(); }
    ServerPlayer focus() { return aim.primary(showing()?range.program.targets():party); }
    Fx personalFx(ServerPlayer p) { return showing()?effects:Fx.of(p); }
    Fx fx() { return effects; }
    Vec3 site(int slot) { return arena.sites[slot]; }
    int siteOf(ServerPlayer p) { return showing()?range.program.site(p):arena.slots.getOrDefault(p.getUUID(),0); }
    void tower(ServerPlayer p,int slot) {
        if(showing()) { range.program.tower(p,slot); return; }
        judgement.reset(p);
        arena.tower(p,slot);
        judgement.entered(p);
    }
    Vec3 clamp(Vec3 pos,double margin) {
        Vec3 c=center();
        double r=Math.max(0,radius()-margin);
        return new Vec3(Mth.clamp(pos.x,c.x-r,c.x+r),c.y,Mth.clamp(pos.z,c.z-r,c.z+r));
    }
    Vec3 landing() {
        if (party.isEmpty() || siteOf(focus())!=0) return center();
        Vec3 p=focus().position();
        Vec3 dir=center().subtract(p).multiply(1,0,1).normalize();
        return clamp(p.add(dir.lengthSqr()<.1 ? new Vec3(0,0,-3) : dir.scale(3)),1);
    }
    void pose(Vec3 feet,Vec3 lookAt,boolean flying) {
        pose(feet,lookAt,flying,Double.POSITIVE_INFINITY);
    }
    void pose(Vec3 goal,Vec3 lookAt,boolean flying,double speed) {
        Vec3 feet=route.move(this,goal,speed,flying);
        Vec3 d=lookAt.subtract(feet);
        float yaw=(float)(Mth.atan2(-d.x,d.z)*180/Math.PI);
        if (flying && !flying() && !party.isEmpty() && position().distanceToSqr(feet)>25)
            effects.cue(Fx.Cue.DRAW,position().add(0,2,0),feet.add(0,2,0),0x8acbff,4);
        place(feet,yaw,flying,false);
    }
    void travel(Vec3 feet,float yaw,boolean flying,boolean broken) {
        place(route.move(this,feet,Double.POSITIVE_INFINITY,flying),yaw,flying,broken);
    }
    // Only initial placement and an explicit training reset skip the route.
    private void place(Vec3 feet,float yaw,boolean flying,boolean broken) {
        if(!level().isClientSide && isAddedToWorld()) pursuit.follow(this,feet,flying && (aerialPose() || pursuit.tracking()));
        setPos(feet);
        setYRot(yaw);
        setYHeadRot(yaw);
        setYBodyRot(yaw);
        entityData.set(FORM,(flying?1:0)|(broken?2:0));
    }
    void target(int key,Vec3 feet,int rgb,String label) {
        if (closed || cast==null) return;
        Sigil s=sigils.get(key);
        boolean create=s==null || !s.isAlive();
        if (create) s=KnightRegistry.SIGIL.get().create(world());
        s.set(this,key,feet,rgb,label);
        if (create && world().addFreshEntity(s)) sigils.put(key,s);
    }
    void say(String msg) { for (var p:party) p.sendSystemMessage(Component.literal("§6♜ §f"+msg)); }
    void hint(String msg) {
        if(showing()) for(var p:party) p.displayClientMessage(Component.literal(msg),true);
    }
    void hint(ServerPlayer p,String msg) {
        if(showing()) p.displayClientMessage(Component.literal(msg),true);
    }
    void sound(Vec3 pos,SoundEvent sound,float pitch) {
        if(range!=null) {
            var packet=new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                    net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound),
                    SoundSource.HOSTILE,pos.x,pos.y,pos.z,1.65f,pitch,random.nextLong());
            for(var p:party) p.connection.send(packet);
        } else world().playSound(null,pos.x,pos.y,pos.z,sound,SoundSource.HOSTILE,1.65f,pitch);
    }

    // The invitation lasts longer than the entrance. Keep the actual mount
    // inside the unopened rift until the final five seconds of assembly.
    void assemble(int duration) {
        resumeAir=!training && range==null && arena.hasCheckpoint();
        countdown=duration;
        place(KnightRite.entry(center(),0),0,true,false);
        entityData.set(FORM,5);
    }
    boolean waitingInRift() { return (entityData.get(FORM)&4)!=0; }
    void prepare(TowerArena arena, int testId) {
        this.arena=arena;
        forced=testId;
        training=testId!=0 || !arena.managed;
        if(arena.natural&&!training)seals.readCastle();
        place(center().add(0,0,-3),0,false,false);
    }
    boolean join(ServerPlayer p) {
        if (closed || !p.isAlive() || p.isSpectator() || party.contains(p) || p.level()!=level() || (range==null ? countdown<=0 : !range.accepts())) return false;
        arena.admit(p,demo());
        registerFighter(p);
        if(resumeAir && arena.natural)
            p.sendSystemMessage(Component.literal("§e黄色力场已激活，集结结束后从第四阶段继续挑战。"));
        if(seals.active())p.sendSystemMessage(Component.literal("§6天启骑士  §f·  "+seals.banner()+
                "  §7（已破 "+Integer.bitCount(seals.mask())+"/3）"));
        if(range!=null) { training=true; range.enter(p); }
        if(demo()) return true;
        if(range==null && party.size()==1) seals.equip();
        float hp=range!=null?1024:KnightConfig.HEALTH.get()+KnightConfig.EXTRA.get()*(party.size()-1f);
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(hp);
        scale=hp/getMaxHealth();
        setHealth(getMaxHealth()*(resumeAir?Rotation.threshold(3):1));
        if(range==null) updateBar();
        return true;
    }
    private void registerFighter(ServerPlayer p) {
        judgement.reset(p);
        judgement.entered(p);
        party.add(p);
        TowerEvents.attach(p,this);
        lastScene=-1;
        if(range==null || demo()) bar.addPlayer(p);
    }
    private void rejoinFallen() {
        if(fallen.isEmpty()) return;
        for(var it=fallen.iterator();it.hasNext();) {
            if(!(world().getPlayerByUUID(it.next()) instanceof ServerPlayer p)
                    || !p.isAlive() || p.isRemoved() || p.isSpectator() || p.isCreative()
                    || TowerEvents.inFight(p) || !arena.contains(0,p.position())) continue;
            it.remove();
            arena.recordEntry(p);
            registerFighter(p);
            if(airBattle()) arena.flight.start(p);
        }
    }
    void leave(ServerPlayer p) {
        if (!party.remove(p)) return;
        if(!closed && range==null && arena.managed && countdown==0 && p.isDeadOrDying())
            fallen.add(p.getUUID());
        reprisal.leave(p);
        if(finale!=null) finale.depart(p);
        mirror.remove(p);
        judgement.reset(p);
        TowerEvents.detach(p,this);
        boolean needsGround=arena.flight.stop(p);
        if(range!=null) range.exit(p);
        bar.removePlayer(p);
        Fx.of(p).scene(new Fx.Scene(getId(),0,0,0,List.of()));
        arena.slots.remove(p.getUUID());
        if (arena.managed) TowerArena.returnHome(p,demo() && !needsGround);
        if(!closed && range!=null && range.owns(p)) discard();
    }
    @Override public void tick() {
        super.tick();
        if (level().isClientSide || closed || !isAlive()) return;
        setDeltaMovement(Vec3.ZERO);
        if (arena==null) {
            // Bare /summon is an unranked local practice on an existing platform.
            prepare(new TowerArena(world(),position(),KnightConfig.RADIUS.get(),false),0);
            for (var p:world().players()) if (p.position().distanceTo(center())<radius() && !TowerEvents.inFight(p)) join(p);
        }
        for (var p:team()) {
            boolean far=!airBattle() && !judgement.active(p) && p.distanceToSqr(center())>10000
                    && !(demo() && arena.flight.contains(p.position(),4));
            if (p.isRemoved() || p.level()!=level() || !p.isAlive() || p.isSpectator() || far) leave(p);
            else {
                boolean offRoof=judgement.sample(p);
                if (closed) return;
                if (p.isAlive()) {
                    if(airBattle()) arena.flight.guard(p);
                    else if(demo() && rotation.phase>=4) arena.flight.observe(p);
                    else if(!demo() && !offRoof) arena.guard(p);
                }
                else leave(p);
            }
        }
        if (closed) return;
        if (party.isEmpty()) { discard(); return; }
        rejoinFallen();
        if (tickCount%40==0) arena.keepFlightLoaded();
        if (aerialPose() && tickCount%20==0 && isAddedToWorld()) pursuit.follow(this,position(),true);
        if(ritual()!=0 && !inFinale()) {
            int age=entityData.get(RITE)&255;
            if(age+1>=KnightRite.duration(ritual())) ritualFrame(0,0);
        }
        if(inFinale()) {
            airborne.tick();
            if(closed) return;
            tickFinale();
            return;
        }
        reprisal.tick(this);
        if(closed) return;
        boolean proceed=range==null || range.advance();
        if(!closed) airborne.tick();
        if(closed) return;
        if(!closed) aim.observe();
        if(!proceed) {
            if(!closed) { outline(); range.publish(); }
            return;
        }
        if (countdown>0) {
            if (countdown%20==0) {
                sound(center(),SoundEvents.BELL_BLOCK,.65f+countdown*.004f);
            }
            entrance(countdown);
            if(!resumeAir) warmup(countdown,preview());
            if (--countdown==0) {
                if(!training && party.stream().allMatch(ServerPlayer::isCreative)) {
                    training=true;
                    seals.bind(-1);
                    say("全员创造模式，本次为无奖励训练。");
                }
                if(resumeAir) {takeOff(4);resumeAir=false;}
            }
        } else if(invocation>0 && invocation<KnightRite.CHANGE) {
            invoke();
        } else if (ascent>0) {
            rise();
        } else if (transit!=null) {
            advanceTransit();
        } else if (aftershock.active()) {
            // The landing is already hittable. Outgoing fronts never consume the clean punish window.
        } else if (recovery>0 && aerialPose()) {
            if (--recovery==0) {
                travel(position(),getYRot(),true,false);
                hoverOrigin=null;
            } else {
                if(hoverOrigin!=null) glide();
                if (tickCount%4==0) effects.ring(position(),1.8,broken()?0x5bffcb:0x94efff);
            }
            mirror.tick();
        } else if (recovery>0) {
            if(!tired && !broken() && (range==null || demo())) {
                var d=focus().position().subtract(position());
                if(d.horizontalDistanceSqr()>2.25) {
                    float toward=(float)Math.toDegrees(Math.atan2(-d.x,d.z));
                    travel(position(),Mth.approachDegrees(getYRot(),toward,2.4f),false,false);
                }
            }
            if (--recovery==0) {
                if(entityData.get(UNSEATED)>=0){
                    entityData.set(UNSEATED,-1L);
                    entityData.set(FORM,0);
                }
                tired=false;
                entityData.set(REST,0);
                // Keep this drill's name, round and targets through its entire counter window.
                if(showing()) range.landed();
                if(broken()) startTransit(KnightTransit.recover(this));
                else entityData.set(FORM,0);
            }
            else if (broken() && tickCount%2==0) {
                effects.ring(position(),1.7,0x54ffce);
                effects.ring(position(),1.65*recovery/140,0xb3ffd4);
            }
        } else {
            if (cast==null && (range==null || demo())) {
                int next=preview();
                if(next==200 && forced==0 && !showing() && invocation==0 && rotation.phase<3
                        && rotation.pending(getHealth()/getMaxHealth())) {
                    // Approach the original echo perch while winding up. Reserve the
                    // dimension only once the salute has finished.
                    liftOff=position();
                    needsEntry=false;
                    staged=0;
                    invoke();
                } else if(AerialCast.isAir(next) && aerialPose() && needsApproach()) {
                    // Close the distance to the next pilot before committing to a new lock.
                    closeIn();
                } else if(next!=19 && !AerialCast.isAir(next) && (needsEntry || staged!=0 && next!=staged)) {
                    startTransit(KnightTransit.enter(this,next,0,0,0));
                    needsEntry=false;
                } else begin();
            }
            Cast active=cast;
            if (active!=null) {
                int frames=AerialCast.isAir(active.id)?AerialCast.frames(active.id,active.t):1;
                for(int frame=0;frame<frames;frame++) {
                    if(active instanceof AerialCast air) air.draw=frame==frames-1;
                    if(!stepCast(active)) return;
                    if(pending!=null) { land(active,pending); break; }
                }
                sigils.values().removeIf(s -> {
                    if (s.updated==tickCount) return false;
                    s.discard(); return true;
                });
            }
        }
        seals.tick();
        spears.tick();
        if(closed) return;
        if(aftershock.advance() && showing() && recovery==0) range.landed();
        if(closed) return;
        outline();
        if(range!=null) range.publish();
        if(range==null || demo()) updateBar();
    }
    private boolean stepCast(Cast active) {
        int clock=active.t-(active instanceof CoopCast?CoopRules.prep(active.id):0);
        int next=quietMelee()?0:active instanceof CoopCast && active.id==108
                ?(clock<90?Celestial.SUN:Celestial.MOON):Celestial.aspect(active.id,clock);
        if (next!=aspect()) {
            entityData.set(ASPECT,next);
            Celestial.announce(this,next);
        }
        if (active.t==0) {
            if(showing() && active instanceof PatternCast) {
                int window=switch(active.id) {
                    case 4,104 -> PatternGeometry.plungeLock(active.id)+1;
                    case 5,6,3,11,16 -> 20;
                    case 9 -> 100;
                    case 15 -> 60;
                    default -> 0;
                };
                if(window>0) aim.mark(focus(),window);
            }
            entityData.set(MOVE,active instanceof CoopCast?-active.id:active.id);
        }
        active.tick();
        if (closed || inFinale()) return false;
        if(!revealed && arena.natural && active instanceof PatternCast &&
                (active.id==4 || active.id==104) && active.t==PatternGeometry.plungeImpact(active.id)) {
            revealed=true;
            CastleToll.reveal(this);
        }
        staged=0;
        active.t++;
        return true;
    }
    private void outline() {
        int occupied=1 | (arena.natural ? Fx.Scene.CASTLE_ROOF : 0);
        if(airBattle() || aerialPose() || airborne.active()) {
            occupied|=Fx.Scene.AIRBORNE;
            var flight=arena.flight;
            int color=rotation.phase==4?YellowField.COLOR:rotation.phase==5?0xd689ff:0x79eaff;
            effects.shape(Fx.Kind.AIRSPACE,new Vec3(flight.minX(),flight.minY(),flight.minZ()),
                    new Vec3(flight.maxX(),flight.maxY(),flight.maxZ()),color,1);
            effects.shape(Fx.Kind.SKY_BEACON,position().add(0,1.6,0),null,color,1);
        }
        for (int slot:arena.slots.values()) occupied|=1<<slot;
        if(showing()) for(var actor:targets()) occupied|=1<<siteOf(actor);
        int status=occupied | (aspect()<<8);
        if (status==lastScene && tickCount%20!=0) return;
        lastScene=status;
        effects.scene(new Fx.Scene(getId(),aspect(),radius(),occupied,
                arena.managed?List.of(arena.sites):List.of(center())));
    }
    void entrance(int remaining) {
        int age=KnightRite.COUNTDOWN-remaining;
        if(age<0) {
            if(age%4==0) {
                Vec3 center=KnightRite.entry(center(),0).add(0,2,0);
                double a=age*.28;
                effects.cue(Fx.Cue.DRAW,center,center.add(Math.cos(a)*.48,Math.sin(a)*2.3,0),0xac87ff,9);
            }
            return;
        }
        if(age>=KnightRite.ARRIVAL) return;
        Vec3 pos=KnightRite.entry(center(),age);
        if(age==0) { route.reset(); place(pos,0,true,false); }
        else travel(pos,0,age<KnightRite.LAND,false);
        ritualFrame(1,age);
    }
    private void invoke() {
        int t=invocation++, id=rotation.phase+1;
        double u=Math.min(1,t/21.);
        Vec3 goal=liftOff.lerp(center().add(0,9,0),u*u*(3-2*u));
        Vec3 pos=goal.add((id==2?-1:1)*1.9*Math.sin(Math.PI*u),2.2*Math.sin(u*Math.PI),0);
        Vec3 d=focus().position().subtract(pos);
        float yaw=(float)Math.toDegrees(Math.atan2(-d.x,d.z));
        travel(pos,Mth.approachDegrees(getYRot(),yaw,12),true,false);
        ritualFrame(id,t);
    }
    private int preview() {
        if(invocation!=0) return 200;
        if(showing()) return range.program.preview();
        if(range!=null && range.orbit()) return range.peekOrbit();
        if(forced>=200 && forced<=207) return 200;
        if(forced==0 && rotation.phase==3 && seals.ready() && rotation.peek()==18)return 18;
        if(forced==0 && rotation.pending(getHealth()/getMaxHealth())) return rotation.opener();
        if(forced==0 && followUp!=0) return followUp;
        int id=forced!=0?forced:rotation.peek();
        return !demo() && arena.managed && party.size()>=2 && KnightConfig.COOP.get() && Rotation.coop(id)?-id:id;
    }
    // The existing countdown doubles as a runway. Never consume a rotation or reserve an echo here.
    void warmup(int remaining,int id) {
        if(AerialCast.isAir(id)) return;
        if(remaining==24) startTransit(KnightTransit.enter(this,id,0,0,23));
        else if(transit!=null) advanceTransit();
    }
    boolean arrivedFor(int id) { return staged==id; }
    boolean movingBetweenCasts() { return transit!=null; }
    private void startTransit(KnightTransit next) {
        transit=next;
        staged=0;
        entityData.set(MOVE,next.move);
    }
    private void advanceTransit() {
        if(!transit.advance(this)) return;
        staged=transit.target;
        transit=null;
        if(staged==0) {
            entityData.set(MOVE,0);
            if(tired && recovery>0) entityData.set(REST,recovery+aftershock.remaining());
        }
    }
    private void begin() {
        if (range!=null && range.orbit()) forced=range.nextOrbit();
        if(showing()) cast=range.program.open();
        else if(forced==0&&rotation.phase==3&&seals.ready()&&rotation.peek()==18){
            rotation.next(KnightConfig.RANGED.get());
            seals.betray(18);
            cast=new OathCast(this);
        }
        else if(AerialCast.isAir(forced) && rotation.phase<4 ||
                forced==0 && rotation.phase>=3 && rotation.pending(getHealth()/getMaxHealth())) {
            takeOff(forced==0?rotation.phase+1:AerialCast.phase(forced));
            return;
        }
        else if (invocation!=0 || forced>=200 && forced<=207 || forced==0 && rotation.pending(getHealth()/getMaxHealth())) {
            if (!demo() && EchoCast.busy(world())) return;
            combo=followUp=0;
            invocation=0;
            int variant=forced==0 ? rotation.advance(random) : forced-200;
            cast=new EchoCast(this,rotation.phase,variant);
            cast.inRotation=forced==0;
        } else {
            int id=forced!=0?forced:followUp!=0?followUp:rotation.next(KnightConfig.RANGED.get());
            followUp=0;
            if (KnightRush.skill(id)) cast=new KnightRush(this,id);
            else if (!demo() && arena.managed && party.size()>=2 && KnightConfig.COOP.get() && Rotation.coop(id)) {
                // Rotate co-op duties independently of the number of ordinary casts in between.
                party.sort(Comparator.comparing(ServerPlayer::getUUID));
                Collections.rotate(party,-(coopTurn++%party.size()));
                cast=new CoopCast(this,id);
            } else if (AerialCast.isAir(id)) cast=new AerialCast(this,id);
            else if (id>=301) cast=new RangedCast(this,id);
            else cast=new PatternCast(this,id);
            cast.inRotation=forced==0;
        }
        forced=0;
        if (!quietMelee() && aspect()==0) sound(position(),SoundEvents.AMETHYST_BLOCK_CHIME,1.2f);
    }
    private void takeOff(int next) {
        combo=followUp=0;
        rotation.enter(next);
        if(next==4 && !training && range==null) arena.checkpoint(true);
        needsEntry=false;
        spears.clear();
        aftershock.clear();
        if(!demo() && (next==4 || forced!=0)) for(var player:party) arena.flight.start(player);
        liftOff=position();
        ascent=KnightRite.CHANGE;
        entityData.set(MOVE,next==4?605:705);
        rise();
    }
    private void rise() {
        double u=1-(ascent-1.)/KnightRite.CHANGE;
        Vec3 perch=arena.flight.clamp(liftOff.add(0,rotation.phase==4?12:16,-6),2);
        Vec3 pos=arena.flight.clamp(liftOff.lerp(perch,u*u*(3-2*u)).add(0,3*Math.sin(u*Math.PI),0),0);
        pose(pos,focus().position(),true);
        if(ascent==40 || ascent==20) {
            for(var p:party) soundAtEar(p,SoundEvents.BELL_BLOCK,ascent==40?.68f:1.14f);
        }
        ritualFrame(rotation.phase,KnightRite.CHANGE-ascent);
        ascent--;
    }
    void soundAtEar(ServerPlayer p, SoundEvent sound,float pitch) {
        if(p.connection!=null) p.playNotifySound(sound,SoundSource.HOSTILE,.8f,pitch);
    }
    private boolean quietMelee() {
        return cast instanceof PatternCast && (cast.id==5 || cast.id==6) || cast instanceof KnightRush && cast.id==19;
    }
    void demoBar(boolean on) {
        float hp=on?KnightConfig.HEALTH.get()+KnightConfig.EXTRA.get()*Math.max(0,party.size()-1):1024;
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(hp);
        scale=hp/getMaxHealth();
        setHealth(getMaxHealth());
        if(on) {
            updateBar();
            for(var player:party) bar.addPlayer(player);
        } else bar.removeAllPlayers();
    }
    void beginFinale() {
        if (inFinale() || survived || closed || level().isClientSide) return;
        // Replace the lethal transition before vanilla sees zero HP. No death event or loot yet.
        super.setHealth(1);
        setInvulnerable(true);
        ritualFrame(0,0);
        invocation=ascent=recovery=staged=forced=0;
        combo=followUp=0;
        hoverOrigin=null;
        transit=null;
        needsEntry=tired=false;
        clearCast();
        reprisal.clear();
        // Already released attacks coast away harmlessly during the final fight.
        spears.clear();
        aftershock.clear();
        aim.reset();
        entityData.set(REST,0);
        entityData.set(MOVE,700);
        entityData.set(ASPECT,Celestial.STARS);
        invulnerableTime=hurtTime=0;
        finale=new LastJudgment(this);
        if(!training && range==null && arena.natural && !arena.pieces.isEmpty())
            arena.collapse=new CastleCollapse(arena);
        lastScene=-1;
        for(var p:party) {
            if(!demo()) arena.flight.start(p);
            Fx.take(p);
            soundAtEar(p,SoundEvents.END_PORTAL_SPAWN,.62f);
        }
        updateBar();
    }
    private boolean survivor(ServerPlayer p) {
        return p.isAlive() && !p.isRemoved() && p.level()==level() && !p.isSpectator()
                && (training || !p.isCreative());
    }
    private void tickFinale() {
        LastJudgment current=finale;
        if(arena.collapse!=null) arena.collapse.step(this,current.age);
        if(arena.natural && current.age>=0) {
            entityData.set(TOLL,1+Math.max(0,(current.age-380)/20));
            CastleToll.pulse(this,current.age);
        }
        int collapse=current.age-(LastJudgment.DURATION-KnightRite.COLLAPSE);
        if(collapse>=0) ritualFrame(6,collapse);
        current.step();
        if(closed || current!=finale) return;
        // A lethal last bullet, logout, or death callback must settle before checking the clock.
        for(var p:team()) if(!survivor(p)) leave(p);
        if(closed) return;
        if(party.isEmpty()) { discard(); return; }
        if(current.age>=LastJudgment.DURATION) {
            survived=true;
            if(arena.natural) entityData.set(TOLL,12);
            finale=null;
            setInvulnerable(false);
            if(demo()) { finishDemo(); return; }
            bar.setProgress(0);
            super.setHealth(0);
            die(damageSources().playerAttack(party.get(0)));
            return;
        }
        outline();
        updateBar();
        if(range!=null) range.publish();
    }
    void finishDemo() {
        if(!demo() || closed) return;
        bar.setProgress(0);
        range.narrate("§6终钟止息  ·  骑士的铠甲碎成了星光");
        super.setHealth(0);
        die(damageSources().generic());
    }
    private void updateBar() {
        if(inFinale()) {
            int left=LastJudgment.DURATION-Math.max(0,finale.age);
            bar.setColor(finale.age<0?BossEvent.BossBarColor.BLUE:left<=200?BossEvent.BossBarColor.RED:BossEvent.BossBarColor.PURPLE);
            bar.setProgress(left/(float)LastJudgment.DURATION);
            if(!demo()) return;
            String title=finale.age<0?"终钟回塔  ✦  无敌":
                    (left<=200?"日月合蚀":"终钟绝响")+"  ✦  无敌  ·  存活 "+((left+19)/20)+" 秒";
            bar.setName(Component.literal(title+"  ·  演示"));
            return;
        }
        float progress=getHealth()/getMaxHealth();
        bar.setProgress(Mth.clamp(progress,0,1));
        bar.setColor(broken()?BossEvent.BossBarColor.GREEN:aspect()==Celestial.SUN?BossEvent.BossBarColor.YELLOW:
                aspect()==Celestial.MOON?BossEvent.BossBarColor.BLUE:BossEvent.BossBarColor.PURPLE);
        String status=seals.active()?"  §7·  "+seals.banner():showing() && cast!=null?"   ✦ "+cast.name():"";
        String phase=showing()?"稻草人演示":range!=null && range.orbit()?"绕塔演示":switch(rotation.phase) {case 1 -> "试枪"; case 2 -> "围塔"; case 4 -> "破云"; case 5 -> "终钟"; default -> "天启";};
        bar.setName(Component.literal("天启骑士 · "+phase+"   "+Mth.ceil(getHealth()*scale)+" / "+
                Math.round(getMaxHealth()*scale)+status));
    }

    void finish(Vec3 pos,int ticks,boolean broken) { pending=new Landing(pos,ticks,broken); }
    private boolean changingPhase() { return rotation.pending(getHealth()/getMaxHealth()); }
    // Two spells, a fly-by, two spells, then one moving opening for melee and the dungeon mirror.
    boolean linkFlight(AerialCast move) {
        return move.inRotation && combo<3 && !changingPhase()
                || showing() && AerialCast.isAir(range.program.following());
    }
    private static final int GLIDE=36;
    private void glide() {
        double u=1-recovery/(double)GLIDE;
        Vec3 d=focus().position().subtract(hoverOrigin).multiply(1,0,1).normalize();
        Vec3 lateral=new Vec3(-d.z,0,d.x).scale(.95*Math.sin(u*2*Math.PI));
        Vec3 goal=hoverOrigin.add(lateral).add(0,.32*Math.sin(u*Math.PI),0);
        float yaw=(float)Math.toDegrees(Math.atan2(-d.x,d.z));
        travel(arena.flight.clamp(goal,0),Mth.approachDegrees(getYRot(),yaw,6),true,false);
    }
    private void finishFlight(Cast move,Landing arrival) {
        recovery=showing()?Math.min(12,arrival.ticks):arrival.ticks;
        if(move.inRotation) {
            if(recovery>0 || changingPhase()) {
                combo=followUp=0;
                if(!arrival.broken) {
                    recovery=changingPhase()?0:GLIDE;
                    if(recovery>0) hoverOrigin=arrival.pos;
                }
            } else if(move instanceof AerialCast && ++combo==2) followUp=rotation.phase==4?610:712;
        }
        entityData.set(MOVE,move.id>=700?700:600);
        travel(arrival.pos,getYRot(),true,arrival.broken);
        mirror.tick();
        if(range!=null) range.landed();
        else Collections.rotate(party,-1);
        needsEntry=showing() && !AerialCast.isAir(preview());
        if(needsEntry) for(var p:party) arena.flight.stop(p);
    }
    private void land(Cast previous,Landing arrival) {
        int age=previous.t-1+counterOffset(), id=motion(), energy=aspect();
        if(showing() && !(previous instanceof CoopCast)) aim.next();
        clearCast();
        if(previous instanceof OathCast){
            combo=0;
            followUp=changingPhase()?0:19;
            recovery=OathCast.EXPOSED;
            tired=false;
            travel(arrival.pos,getYRot(),false,true);
            touchdown(true);
            needsEntry=true;
            Collections.rotate(party,-1);
            return;
        }
        seals.landed(previous.id);
        if(AerialCast.isAir(previous.id)) {
            finishFlight(previous,arrival);
            return;
        }
        boolean plunge=id==4 || id==104;
        boolean showLink=showing() && flying() && !plunge && !arrival.broken && !aftershock.active()
                && KnightTransit.airEntry(range.program.following());
        if (showLink || range!=null && range.orbit()) {
            // Keep the same sky, mantle and luminous weapon throughout an aerial combination.
            if(showLink) range.landed();
            entityData.set(ASPECT,energy);
            startTransit(KnightTransit.enter(this,preview(),id,age,0));
            return;
        }
        for(var p:party) if(siteOf(p)!=0 && p.isAlive()) tower(p,0);
        if(range==null) Collections.rotate(party,-1);
        // At an HP gate the rider cannot take damage. Start the salute directly
        // instead of offering an invulnerable rest, unless a real stagger was earned.
        if(previous.inRotation && changingPhase() && !arrival.broken) {
            combo=followUp=recovery=0;
            tired=needsEntry=false;
            return;
        }
        int bonus=seals.rest(previous.id);
        boolean routine=previous.inRotation && !changingPhase();
        if(routine) {
            int next=preview();
            boolean airborne=flying() && !plunge && KnightTransit.airEntry(next);
            boolean rush=previous instanceof KnightRush;
            if(!rush) combo++;
            // A plunge physically ends on the deck. Other air-to-air strings defer
            // a normal rest until the next landing, even if the group is already full.
            boolean pause=arrival.broken || aftershock.active() || bonus>0 ||
                    !airborne && combo>=(plunge?2:3);
            if(!pause) {
                recovery=0;
                tired=needsEntry=false;
                if(airborne) entityData.set(ASPECT,energy);
                if(flying() || KnightTransit.airEntry(next) || next<0)
                    startTransit(KnightTransit.enter(this,next,id,age,0));
                return;
            }
            followUp=19;
        }
        combo=0;
        int rest=extraRest(previous);
        int minimum=routine && !arrival.broken?56:0;
        int full=Math.max(minimum,Math.max(arrival.ticks,rest))+bonus;
        tired=!arrival.broken && (rest>0 || full>0 && (previous.inRotation || previous instanceof EchoCast));
        boolean playlist=showing() && range.program.playlist()!=RangeStats.TARGETS;
        recovery=playlist?Math.min(tired || aftershock.active()?32:12,full):full;
        Vec3 dest=arena.nearestDeck(clamp(arrival.pos,.6),1.025);
        startTransit(KnightTransit.settle(this,id,age,dest,arrival.broken));
        if(arrival.broken) entityData.set(FORM,flying()?3:2);
        needsEntry=range==null || demo();
        if(range!=null) {
            if(!showing() || recovery==0 && !aftershock.active()) range.landed();
        }
    }
    // Grounded, vulnerable frames. Their clock starts only once the mount bears its weight.
    private static int extraRest(Cast move) {
        if(move instanceof CoopCast || move instanceof EchoCast) return 0;
        return switch(move.id) {
            case 5 -> 24;
            case 6 -> 30;
            case 12 -> 40;
            case 17 -> 32;
            case 14,304,305 -> 100;
            default -> 0;
        };
    }
    void touchdown(boolean broken) {
        sound(position(),broken?SoundEvents.ANVIL_LAND:SoundEvents.HORSE_LAND,.75f);
        effects.burst(position(),broken?0x50ffbb:0xffc656);
    }
    boolean returningToDummy() {
        Vec3 dummy=center().add(0,0,-3);
        if(position().distanceToSqr(dummy)<.001) return false;
        startTransit(KnightTransit.settle(this,0,0,dummy,false));
        return true;
    }
    void resetTarget() {
        judgement.clear();
        airborne.clear();
        entityData.set(TOLL,0);
        revealed=false;
        finale=null;
        setInvulnerable(false);
        for(var p:party) arena.flight.stop(p);
        ritualFrame(0,0);
        invocation=ascent=0;
        aim.reset();
        tired=false;
        entityData.set(REST,0);
        transit=null;
        needsEntry=false;
        staged=orbitQuarter=0;
        combo=followUp=0;
        hoverOrigin=null;
        clearCast();
        spears.clear();
        aftershock.clear();
        recovery=0;
        lastScene=-1;
        invulnerableTime=0;
        hurtTime=0;
        setHealth(getMaxHealth());
        route.reset();
        place(center().add(0,0,-3),0,false,false);
        for (var p:party) {
            Fx.take(p);
            hint(p,"");
        }
    }
    private void clearCast() {
        mirror.clear();
        setXRot(0);
        pending=null;
        entityData.set(ASPECT,0);
        entityData.set(MOVE,0);
        if (cast!=null) cast.close();
        cast=null;
        sigils.values().forEach(Entity::discard);
        sigils.clear();
    }
    @Override public boolean allowsDamage(ServerPlayer p) {
        return !inFinale() && !showing() && !closed && invocation==0 && countdown==0
                && party.contains(p) && judgement.inBattle(p)
                && (range!=null || !rotation.pending(getHealth()/getMaxHealth()))
                && (cast==null || cast.allows(p));
    }
    @Override public float adjustSkillDamage(ServerPlayer p,float amount) { return amount; }
    @Override public UUID sharedHitId() { return getUUID(); }
    @Override public boolean hurt(DamageSource src,float amount) {
        if (src.is(DamageTypes.GENERIC_KILL)) {
            if(src.getEntity() instanceof ServerPlayer p && (!party.contains(p) || !judgement.inBattle(p))) return false;
            if(range!=null || inFinale() || rotation.phase==5) { discard(); return true; }
            return super.hurt(src,amount);
        }
        if(inFinale()) return false;
        if (!(src.getEntity() instanceof ServerPlayer p) || !p.isAlive() || p.isSpectator()
                || !Float.isFinite(amount) || amount<=0 || countdown>0 || closed) return false;
        if (arena==null || !party.contains(p) || !judgement.permit(p,src)) return false;
        if (showing()) return false;
        if (cast!=null && cast.impact(p,Cast.RIDER,src,amount)) return true;
        if (cast!=null && cast.block(p,src) || !allowsDamage(p)) return false;
        boolean hovering=aerialPose() && recovery>0;
        float adjusted=amount*(broken()?1.5f:flying() && !hovering?.6f:1f)*seals.armour();
        if(range==null) {
            float before=getHealth();
            boolean reflect=RelicReprisal.relic(p,src);
            boolean hit=super.hurt(src,adjusted);
            if(hit && reflect && !closed && !inFinale() && isAlive() && getHealth()<before)
                reprisal.respond(this,p);
            return hit;
        }
        float before=getHealth();
        boolean hit=before>1 && super.hurt(src,Math.min(before-1,adjusted/scale));
        if(hit) range.hit(p,before-getHealth());
        return hit;
    }
    private boolean shouldReturn() {
        return !level().isClientSide && arena!=null && !closed && !survived && range==null
                && rotation.phase==5 && !party.isEmpty();
    }
    @Override public void setHealth(float value) {
        if(inFinale()) return;
        if(value<=0 && shouldReturn()) { beginFinale(); return; }
        super.setHealth(range==null?value:Math.max(1,value));
    }
    @Override public void heal(float amount) { if(!demo() && !inFinale()) super.heal(amount/scale); }
    float limited(float damage) {
        float remaining=getHealth()-getMaxHealth()*Rotation.threshold(rotation.phase);
        // Custom servers may still request a pool above the vanilla attribute limit.
        return Math.min(Math.min(damage,MAX_HIT)/scale,Math.max(0,remaining));
    }
    void fixed(ServerPlayer p,float damage) {
        if (inFinale() || closed || !party.contains(p) || !isAlive() || !judgement.inBattle(p)) return;
        if(range!=null) { range.hit(p,damage); return; }
        float exposed=entityData.get(UNSEATED)>=0&&broken()?1.5f:1;
        setHealth(getHealth()-limited(damage*seals.armour()*exposed));
        if (getHealth()<=0) die(damageSources().playerAttack(p));
    }
    void hurtPlayer(ServerPlayer p,float amount) {
        applyPlayerDamage(p,amount*KnightConfig.DAMAGE.get().floatValue(),true,false);
    }
    void hurtProjectile(ServerPlayer p,float amount) {
        applyPlayerDamage(p,amount*KnightConfig.DAMAGE.get().floatValue(),true,true);
    }
    void hurtByField(ServerPlayer p,float damage) {
        applyPlayerDamage(p,damage,false,false);
    }
    private void applyPlayerDamage(ServerPlayer p,float damage,boolean scaleDifficulty,boolean projectile) {
        if (closed || p.level()!=level() || !p.isAlive() || p.isSpectator()) return;
        if (range!=null) {
            if(showing()) range.program.contact(p,damage);
            else range.incoming(p,damage);
            return;
        }
        if (p.isCreative()) return;
        class KnightHit extends DamageSource {
            KnightHit() { super(ApocalypseKnight.this.damageSources().mobAttack(ApocalypseKnight.this).typeHolder(),ApocalypseKnight.this); }
            // Keep vanilla armour and resistance. Only ordinary attacks scale with difficulty.
            @Override public boolean scalesWithDifficulty() {
                return scaleDifficulty && super.scalesWithDifficulty();
            }
            @Override public boolean is(net.minecraft.tags.TagKey<DamageType> tag) {
                return tag==DamageTypeTags.BYPASSES_COOLDOWN || tag==DamageTypeTags.BYPASSES_SHIELD || super.is(tag);
            }
        }
        class FieldHit extends KnightHit implements dev.twf.finalboss.boss.armor.ArmorGear.Unwardable {}
        DamageSource hit=scaleDifficulty ? new KnightHit() : new FieldHit();
        Vec3 before=p.getDeltaMovement();
        if(projectile) dev.twf.finalboss.boss.armor.stars.StarCatch.hurt(p,hit,damage);
        else p.hurt(hit,damage);
        p.setDeltaMovement(before);
        p.hurtMarked=true;
    }
    @Override public void die(DamageSource source) {
        if (inFinale()) return;
        if (shouldReturn()) { beginFinale(); return; }
        super.die(source);
        if (level().isClientSide || !dead || closed || rewarded) return;
        rewarded=true;
        sound(position(),SoundEvents.END_PORTAL_SPAWN,.8f);
        effects.burst(position().add(0,1,0),0xffdf73);
        if (!training && survived) {
            arena.checkpoint(false);
            var winners=party.stream().filter(this::survivor).toList();
            if(arena.collapse!=null && !winners.isEmpty()) {
                arena.collapse.victory();
                say("§6终钟已息，断壁间只余回声。§f若要再次挑战，请前往另一座最终城堡的主塔。");
            }
            KnightLoot.place(arena,winners);
            SealRewards.victory(seals.mask(),winners);
        }
        // Finish the real return teleports before anchoring each winner's local echo.
        var witnesses=survived ? team() : List.<ServerPlayer>of();
        int result=demo()?-1:training?0:witnesses.size();
        shutdown();
        for(var p:witnesses) if(survivor(p)) {
            KnightRite.end(this,p,result);
            if(arena.natural) CastleToll.end(this,p);
        }
    }
    private void shutdown() {
        if (closed || level().isClientSide) return;
        closed=true;
        reprisal.clear();
        fallen.clear();
        finale=null;
        pursuit.clear(world(),getUUID());
        airborne.clear();
        judgement.clear();
        spears.clear();
        aftershock.clear();
        clearCast();
        if(range!=null) range.stopShow();
        for (var p:team()) leave(p);
        bar.removeAllPlayers();
        if (arena!=null) arena.clean(rewarded && survived);
    }
    @Override public void remove(RemovalReason reason) { shutdown(); super.remove(reason); }
    @Override public void onRemovedFromWorld() {
        // Forge also calls this on a tracking boundary during an aerial dash.
        // A temporary loss of tracking is not an entity removal.
        if (isRemoved()) shutdown();
        super.onRemovedFromWorld();
    }
}
