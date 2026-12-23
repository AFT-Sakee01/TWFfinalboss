package dev.twf.finalboss.boss;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.Level;

/** Pickable only while a shuttle is planted. Its visible model is part of the web. */
public final class GarrisonPin extends Entity {
    private GarrisonMob mother;
    private int bit;
    GarrisonPin(EntityType<? extends GarrisonPin> type,Level level){super(type,level);noPhysics=true;}
    @Override protected void defineSynchedData(SynchedEntityData.Builder data){}
    @Override protected void readAdditionalSaveData(CompoundTag t){}
    @Override protected void addAdditionalSaveData(CompoundTag t){}
    @Override public boolean isPickable(){return isAlive();}
    void place(GarrisonMob m,int i){mother=m;bit=1<<i;setPos(m.anchor(i));}
    private boolean open(){
        return mother!=null&&mother.isAlive()&&!mother.suspended()&&mother.action()==1
                &&mother.age()>=16&&mother.age()<56&&(mother.brokenMask()&bit)==0;
    }
    @Override public void tick(){
        super.tick();
        if(!level().isClientSide&&!open())discard();
    }
    @Override public boolean hurt(DamageSource source,float amount){
        if(!isAlive()||!open()||amount<=0||!(source.getEntity() instanceof ServerPlayer p)||!mother.accepts(p))return false;
        if(!(source.getDirectEntity() instanceof AbstractArrow)&&!(source.is(DamageTypes.PLAYER_ATTACK)
                &&source.getDirectEntity()==p&&p.canInteractWithEntity(this,.5)&&p.hasLineOfSight(this)))return false;
        mother.brokenMask(mother.brokenMask()|bit);mother.sound(SoundEvents.TRIPWIRE_DETACH,1.5f);
        discard();return true;
    }
}
