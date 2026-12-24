package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;
import static dev.twf.finalboss.boss.GarrisonKind.*;

/** One server clock for the attack, its animation, and the projected telegraph. */
@Mod.EventBusSubscriber(modid=TwfFinalBoss.ID)
public final class GarrisonMob extends Monster {
    private static <T> EntityDataAccessor<T> key(EntityDataSerializer<T> s) {
        return SynchedEntityData.defineId(GarrisonMob.class,s);
    }
    private static final EntityDataAccessor<Integer> ACTION=key(EntityDataSerializers.INT), LAST=key(EntityDataSerializers.INT),
            LENGTH=key(EntityDataSerializers.INT), BROKEN=key(EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> START=key(EntityDataSerializers.LONG);
    private static final EntityDataAccessor<BlockPos> BASE=key(EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Vector3f> MARK=key(EntityDataSerializers.VECTOR3),
            PIN0=key(EntityDataSerializers.VECTOR3), PIN1=key(EntityDataSerializers.VECTOR3), PIN2=key(EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Float> WALK=key(EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> SLEEP=key(EntityDataSerializers.BOOLEAN), COAT=key(EntityDataSerializers.BOOLEAN),
            SEALED=key(EntityDataSerializers.BOOLEAN), PROJECTION=key(EntityDataSerializers.BOOLEAN);
    private final GarrisonKind kind;
    final GarrisonCombat combat=new GarrisonCombat(this);
    private BlockPos castle,home;
    private long site,coatEnd;
    private int warmup,empty,round;
    private boolean engaged;
    private UUID watching;

    GarrisonMob(GarrisonKind kind,EntityType<? extends Monster> type, Level level) {
        super(type,level);
        this.kind=kind;
        xpReward=kind.elite()?25:5;
        setMaxUpStep(kind==HOUND?1.05f:.65f);
    }
    @SubscribeEvent public static void levelEnd(TickEvent.LevelTickEvent event) {
        if(event.phase==TickEvent.Phase.END&&event.level instanceof ServerLevel level) GarrisonSpawns.tick(level);
    }
    @Override protected void registerGoals() {}
    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(ACTION,0); entityData.define(LAST,0); entityData.define(LENGTH,0);
        entityData.define(START,0L); entityData.define(BROKEN,0); entityData.define(WALK,0f);
        entityData.define(BASE,BlockPos.ZERO); entityData.define(SLEEP,false); entityData.define(COAT,false);
        entityData.define(SEALED,false);
        entityData.define(PROJECTION,false);
        for(var id:List.of(MARK,PIN0,PIN1,PIN2)) entityData.define(id,new Vector3f());
    }
    GarrisonKind kind(){return kind;}
    public boolean canChaseStormEcho(){
        return action()==0 && !suspended() && !sealed() && !projected()
                && (kind==GUARD || kind==HOUND || kind==BEETLE);
    }
    int action(){return entityData.get(ACTION);}
    int lastAction(){return entityData.get(LAST);}
    int duration(){return entityData.get(LENGTH);}
    int age(){return (int)Math.max(0,Math.min(100000,level().getGameTime()-entityData.get(START)));}
    int brokenMask(){return entityData.get(BROKEN);}
    void brokenMask(int n){entityData.set(BROKEN,n);}
    float progress(){return entityData.get(WALK);}
    void progress(float p){entityData.set(WALK,p);}
    boolean suspended(){return entityData.get(SLEEP);}
    boolean sealed(){return entityData.get(SEALED);}
    boolean projected(){return entityData.get(PROJECTION);}
    void projected(boolean value){entityData.set(PROJECTION,value);}
    void sealed(boolean value){
        if(kind.seal()==0||sealed()==value)return;
        entityData.set(SEALED,value);
        setInvulnerable(value||suspended());
        if(value){
            stopFight();setDeltaMovement(Vec3.ZERO);getNavigation().stop();
        }else if(!suspended()){
            sound(SoundEvents.CHAIN_BREAK,.72f);
            sound(SoundEvents.RESPAWN_ANCHOR_CHARGE,1.48f);
        }
    }
    boolean coated(){return entityData.get(COAT);}
    private Vec3 readPoint(EntityDataAccessor<Vector3f> key){
        var v=entityData.get(key);
        return Vec3.atLowerCornerOf(entityData.get(BASE)).add(v.x,v.y,v.z);
    }
    private void writePoint(EntityDataAccessor<Vector3f> key,Vec3 p){
        Vec3 v=p.subtract(Vec3.atLowerCornerOf(entityData.get(BASE)));
        entityData.set(key,new Vector3f((float)(Math.round(v.x*64)/64.),(float)(Math.round(v.y*64)/64.),(float)(Math.round(v.z*64)/64.)));
    }
    Vec3 mark(){return readPoint(MARK);}
    void mark(Vec3 v){writePoint(MARK,v);}
    Vec3 anchor(int i){return readPoint(i==0?PIN0:i==1?PIN1:PIN2);}
    void anchor(int i,Vec3 p){writePoint(i==0?PIN0:i==1?PIN1:PIN2,p);}
    void phase(int state,int length) {
        if(state==1||state==2) {
            entityData.set(BASE,blockPosition());
            entityData.set(LAST,state);
            brokenMask(0); progress(0);
        }
        phase(state,length,0);
    }
    void phase(int state,int length,int elapsed) {
        entityData.set(ACTION,state); entityData.set(LENGTH,length);
        entityData.set(START,level().getGameTime()-elapsed);
        if(state!=0) getNavigation().stop();
        if(kind==BEETLE)getAttribute(Attributes.ARMOR).setBaseValue(state==3?0:kind.armor);
    }
    BlockPos home(){return home==null?blockPosition():home;}
    BlockPos castle(){return castle;}
    long site(){return site;}
    void bind(BlockPos castle,BlockPos home,long site) {
        this.castle=castle.immutable();this.home=home.immutable();this.site=site;
        setPersistenceRequired();
    }
    void coat(){
        setAbsorptionAmount(8);coatEnd=level().getGameTime()+120;entityData.set(COAT,true);
    }
    private void clearCoat(){
        if(coated()||coatEnd>0)setAbsorptionAmount(0);
        coatEnd=0;entityData.set(COAT,false);
    }
    void suspend(boolean hide) {
        if(hide==suspended())return;
        entityData.set(SLEEP,hide);
        setInvisible(hide); setInvulnerable(hide||sealed()); setSilent(hide);
        if(hide) {
            stopFight();clearCoat();setDeltaMovement(Vec3.ZERO);getNavigation().stop();
        }
    }
    @Override public boolean isPushable(){return !suspended()&&!sealed()&&super.isPushable();}
    @Override public boolean isPickable(){return !suspended()&&super.isPickable();}
    @Override protected void pushEntities(){if(!suspended()&&!sealed())super.pushEntities();}
    @Override public AABB getBoundingBoxForCulling(){return getBoundingBox().inflate(action()==0?1.5:16);}
    @Override public void addAdditionalSaveData(CompoundTag tag){
        super.addAdditionalSaveData(tag);
        if(castle!=null){
            tag.putLong("GarrisonCastle",castle.asLong());tag.putLong("GarrisonHome",home.asLong());
            tag.putLong("GarrisonSite",site);tag.putBoolean("GarrisonHidden",suspended());
        }
        tag.putBoolean("GarrisonEngaged",engaged);tag.putLong("CoatUntil",coatEnd);
        tag.putInt("GarrisonStatsVersion",1);
        tag.putBoolean("SealIntact",sealed());
        tag.putBoolean("SealProjection",projected());
    }
    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        // Old saves may carry the old party-scaled base, or omit an unmodified
        // attribute. A fresh /summon with custom NBT has no GarrisonEngaged key.
        if(tag.contains("GarrisonEngaged")&&tag.getInt("GarrisonStatsVersion")==0){
            var maximum=getAttribute(Attributes.MAX_HEALTH);
            double base=maximum.getBaseValue();
            var attack=getAttribute(Attributes.ATTACK_DAMAGE);
            if(attack.getBaseValue()==5)attack.setBaseValue(10);
            for(int n=1;n<=4;n++){
                int next=kind.healthForParty(n);
                if(base==next/2 || n==1&&base==kind.hp){
                    maximum.setBaseValue(next);
                    if(tag.contains("Health"))setHealth(tag.getFloat("Health")*2);
                    break;
                }
            }
        }
        if(tag.contains("GarrisonCastle")) bind(BlockPos.of(tag.getLong("GarrisonCastle")),
                BlockPos.of(tag.getLong("GarrisonHome")),tag.getLong("GarrisonSite"));
        engaged=tag.getBoolean("GarrisonEngaged"); coatEnd=tag.getLong("CoatUntil");
        entityData.set(COAT,coatEnd>0);
        phase(0,0);
        if(tag.getBoolean("GarrisonHidden"))suspend(true);
        sealed(tag.getBoolean("SealIntact"));
        projected(tag.getBoolean("SealProjection"));
    }
    @Override public void die(DamageSource source){
        boolean eligible=!dead&&!suspended()&&!sealed()&&!level().isClientSide;
        super.die(source);
        if(eligible&&dead){
            combat.cleanup();
            if(castle!=null)GarrisonSpawns.killed(this);
        }
    }
    @Override public boolean hurt(DamageSource source,float amount) {
        if(suspended()||sealed())return false;
        if(kind==GUARD&&action()<2&&source.getDirectEntity() instanceof AbstractArrow arrow
                &&getLookAngle().multiply(1,0,1).normalize().dot(arrow.getDeltaMovement().multiply(1,0,1).normalize())<-.6428){
            amount*=.5f;
            sound(SoundEvents.SHIELD_BLOCK,1.1f);
        }
        boolean hurt=super.hurt(source,action()==3&&kind.elite()?amount*1.35f:amount);
        if(hurt&&isAlive()&&kind==MOTH&&action()==1)combat.cut();
        return hurt;
    }
    void sound(SoundEvent event,float pitch){
        if(!level().isClientSide&&!isSilent())level().playSound(null,getX(),getY(),getZ(),event,SoundSource.HOSTILE,.85f,pitch);
    }
    @Override protected SoundEvent getHurtSound(DamageSource s){
        return switch(kind) {
            case HOUND -> SoundEvents.WOLF_HURT;
            case RAVEN -> SoundEvents.PARROT_HURT;
            case MOTH -> SoundEvents.BEE_HURT;
            case SPIDER -> SoundEvents.SPIDER_HURT;
            case BEAST -> SoundEvents.RAVAGER_HURT;
            case JAILER -> SoundEvents.STRAY_HURT;
            default -> SoundEvents.IRON_GOLEM_HURT;
        };
    }
    @Override protected SoundEvent getDeathSound(){
        return switch(kind){
            case HOUND -> SoundEvents.WOLF_DEATH;
            case RAVEN -> SoundEvents.PARROT_DEATH;
            case MOTH -> SoundEvents.BEE_DEATH;
            case SPIDER -> SoundEvents.SPIDER_DEATH;
            case BEAST -> SoundEvents.RAVAGER_DEATH;
            case JAILER -> SoundEvents.STRAY_DEATH;
            default -> SoundEvents.IRON_GOLEM_DEATH;
        };
    }
    boolean accepts(ServerPlayer p) {
        return p.level()==level()&&p.distanceToSqr(this)<=400&&GarrisonSpawns.allowed(p)
                &&(castle==null||GarrisonSpawns.inRoom(this,p));
    }
    private List<ServerPlayer> targets(){
        return ((ServerLevel)level()).players().stream().filter(this::accepts)
                .filter(this::hasLineOfSight).sorted(Comparator.comparingInt(Entity::getId)).toList();
    }
    private void stopFight(){
        combat.cleanup();phase(0,0);setTarget(null);warmup=round=0;watching=null;
    }
    private void resetIfEmpty(){
        if(engaged&&++empty>=200){
            getAttribute(Attributes.MAX_HEALTH).setBaseValue(kind.hp);
            setHealth(getMaxHealth());engaged=false;empty=0;clearCoat();
        }
        if(home!=null&&tickCount%20==0&&!blockPosition().closerThan(home,1.6))
            getNavigation().moveTo(home.getX()+.5,home.getY(),home.getZ()+.5,1);
    }
    void engage(int players) {
        if(engaged)return;
        engaged=true;
        if(kind.elite()){
            float ratio=getHealth()/getMaxHealth();
            getAttribute(Attributes.MAX_HEALTH).setBaseValue(kind.healthForParty(players));
            setHealth(getMaxHealth()*ratio);
        }
    }
    @Override protected void customServerAiStep(){
        if(suspended())return;
        if(sealed()){
            if(tickCount%5==0&&GarrisonSpawns.wake(this))sealed(false);
            return;
        }
        if(coated()&&(level().getGameTime()>=coatEnd||getAbsorptionAmount()<=0))clearCoat();
        if(canChaseStormEcho() && dev.twf.finalboss.boss.armor.pieces.StormEcho.pursue(this))return;
        if(action()!=0){
            if(action()>=3){
                if(age()>=duration()){phase(0,0);setTarget(null);round++;}
                return;
            }
            // A chunk may be loaded but outside the player's simulation distance.
            // Never replay missed damage beats when it starts ticking again.
            if(age()>duration()){stopFight();return;}
            if(getTarget() instanceof ServerPlayer player&&accepts(player)){
                combat.step(player);
            }else stopFight();
            return;
        }
        if(!(getTarget() instanceof ServerPlayer p&&accepts(p)&&hasLineOfSight(p))){
            setTarget(null);
            if(tickCount%5!=0){resetIfEmpty();return;}
            var players=targets();
            if(players.isEmpty()){watching=null;warmup=0;resetIfEmpty();return;}
            setTarget(players.get(round%players.size()));
        }
        empty=0;
        ServerPlayer p=(ServerPlayer)getTarget();
        getLookControl().setLookAt(p,40,35);
        if(!engaged){
            if(!p.getUUID().equals(watching)){watching=p.getUUID();warmup=0;}
            if(!p.onGround()||p.onClimbable()){warmup=0;return;}
            if(++warmup<20)return;
            engage(targets().size());
        }
        if(!onGround()||tickCount%3!=0)return;
        if(!combat.tryStart(p,round)&&tickCount%9==0){
            if(home==null||home.closerToCenterThan(p.position(),kind==GUARD?5:13))
                getNavigation().moveTo(p,1);
            else getNavigation().stop();
        }
    }
}
