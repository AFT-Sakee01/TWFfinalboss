package dev.twf.finalboss.boss;

import dev.twf.finalboss.boss.armor.stars.StarCatch;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;

/** A locked, straight shot. Clip terrain first, then find the first player in the remaining segment. */
public final class GarrisonBolt extends Entity {
    private static final EntityDataAccessor<Integer> TINT=SynchedEntityData.defineId(GarrisonBolt.class,EntityDataSerializers.INT);
    private GarrisonMob caster;
    private ServerPlayer intended;
    private double left;
    private int damage;
    GarrisonBolt(EntityType<? extends GarrisonBolt> type,Level level){super(type,level);noPhysics=true;}
    @Override protected void defineSynchedData(SynchedEntityData.Builder data){data.define(TINT,0xffcc98ff);}
    @Override protected void readAdditionalSaveData(CompoundTag tag){}
    @Override protected void addAdditionalSaveData(CompoundTag tag){}
    @Override public void recreateFromPacket(net.minecraft.network.protocol.game.ClientboundAddEntityPacket packet){
        super.recreateFromPacket(packet);
        setDeltaMovement(packet.getXa(),packet.getYa(),packet.getZa());
    }
    int tint(){return entityData.get(TINT);}
    void launch(GarrisonMob mob,ServerPlayer target){
        caster=mob;intended=target;
        setPos(mob.position().add(0,1.1,0));
        double speed=1;
        switch(mob.kind()){
            case RAVEN -> {left=15;damage=10;speed=1.5;}
            case MOTH -> {left=8;damage=8;speed=.75;entityData.set(TINT,0xffffd768);}
            default -> {left=10;damage=10;entityData.set(TINT,0xffff92f8);}
        }
        setDeltaMovement(mob.mark().add(0,.95,0).subtract(position()).normalize().scale(speed));
    }
    @Override public void tick(){
        super.tick();
        if(level().isClientSide){setPos(position().add(getDeltaMovement()));return;}
        if(caster==null||!caster.isAlive()||caster.suspended()||!caster.accepts(intended)||tickCount>22){discard();return;}
        var world=(ServerLevel)level();
        Vec3 a=position(),velocity=getDeltaMovement();
        double step=Math.min(left,velocity.length());
        var wall=world.clip(new ClipContext(a,a.add(velocity.normalize().scale(step)),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,this));
        Vec3 end=wall.getLocation();
        ServerPlayer victim=null;
        double nearest=Double.POSITIVE_INFINITY;
        for(ServerPlayer p:world.players()){
            if(!caster.accepts(p))continue;
            var box=p.getBoundingBox().inflate(.09);
            Vec3 point=box.contains(a)?a:box.clip(a,end).orElse(null);
            if(point!=null&&a.distanceToSqr(point)<nearest){
                victim=p;nearest=a.distanceToSqr(point);end=point;
            }
        }
        if(victim==null && wall.getType()==HitResult.Type.MISS) {
            for(ServerPlayer p:world.players()) {
                if(!caster.accepts(p) || p.distanceToSqr(end)>18*18) continue;
                var watch=StarCatch.watch(p,caster);
                if(watch==null) continue;
                var box=p.getBoundingBox().inflate(.09);
                watch.single(this,box,a,end);
                watch.straightBox(box,end,velocity,(left-step)/velocity.length(),this);
            }
        }
        setPos(end);left-=step;
        if(victim!=null)victim.hurt(damageSources().mobProjectile(this,caster),damage);
        if(victim!=null||wall.getType()!=HitResult.Type.MISS||left<.001){
            world.sendParticles(ParticleTypes.ELECTRIC_SPARK,end.x,end.y,end.z,7,.12,.12,.12,.055);
            discard();
        }
    }
}
