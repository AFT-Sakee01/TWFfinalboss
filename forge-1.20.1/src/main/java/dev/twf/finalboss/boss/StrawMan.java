package dev.twf.finalboss.boss;

import net.minecraft.network.syncher.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Visible practice target. The corresponding aim point never joins the server player list. */
final class StrawMan extends ArmorStand {
    private static final EntityDataAccessor<Integer> HIT=SynchedEntityData.defineId(StrawMan.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> GUARD=SynchedEntityData.defineId(StrawMan.class,EntityDataSerializers.BOOLEAN);
    // Bits 0..2 index the four coats. Bit 3 changes only on acquiring or releasing a lock.
    private static final EntityDataAccessor<Byte> BADGE=SynchedEntityData.defineId(StrawMan.class,EntityDataSerializers.BYTE);
    private ApocalypseKnight knight;
    private int pulse=-100;
    StrawMan(EntityType<? extends StrawMan> type, Level level) {
        super(type,level);
        setNoGravity(true);
        setInvulnerable(true);
        setSilent(true);
        noPhysics=true;
    }
    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(HIT,0);
        entityData.define(GUARD,false);
        entityData.define(BADGE,(byte)1);
    }
    void bind(ApocalypseKnight k,int number) {
        knight=k;
        entityData.set(BADGE,(byte)number);
    }
    boolean belongsTo(ApocalypseKnight owner) { return knight==owner; }
    int number() { return entityData.get(BADGE)&7; }
    boolean marked() { return (entityData.get(BADGE)&8)!=0; }
    void marked(boolean value) { entityData.set(BADGE,(byte)(number() | (value?8:0))); }
    @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int steps,boolean teleport) {
        // A server sample arrives every tick. A tower portal is a cut, not a run through the walls.
        if(distanceToSqr(x,y,z)>36) moveTo(x,y,z,yaw,pitch);
        else super.lerpTo(x,y,z,yaw,pitch,1,teleport);
    }
    void guard(boolean guard) { entityData.set(GUARD,guard); }
    boolean guarding() { return entityData.get(GUARD); }
    void strike() { entityData.set(HIT,entityData.get(HIT)+1); }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if(HIT.equals(key)) pulse=tickCount;
    }
    float hitPulse(float partial) { return Math.max(0,1-(tickCount+partial-pulse)/10f); }
    @Override public void tick() {
        super.tick();
        if(!level().isClientSide && (knight==null || !knight.isAlive() || !knight.showing())) discard();
    }
    @Override public boolean hurt(DamageSource damage,float amount) { return false; }
    @Override public boolean isPickable() { return false; }
    @Override public InteractionResult interactAt(Player p,Vec3 pos,InteractionHand hand) { return InteractionResult.PASS; }
}
