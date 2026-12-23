package dev.twf.finalboss.boss;

import dev.twf.finalboss.combat.WeaponCombat;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Only explicit elemental wards accept splash damage. Ordinary locks require a direct attack. */
public final class Sigil extends Entity {
    private static final EntityDataAccessor<Integer> COLOR = SynchedEntityData.defineId(Sigil.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> MIRROR = SynchedEntityData.defineId(Sigil.class, EntityDataSerializers.INT);
    private ApocalypseKnight owner;
    private Cast action;
    private int key;
    int updated;
    Sigil(EntityType<? extends Sigil> type, Level level) { super(type,level); noPhysics = true; }
    @Override protected void defineSynchedData(SynchedEntityData.Builder data) { data.define(COLOR,0xffffff); data.define(MIRROR,-1); }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
    @Override public boolean isPickable() { return isAlive(); }
    int color() { return entityData.get(COLOR); }
    int facing() { return entityData.get(MIRROR); }
    void reflect(ApocalypseKnight knight,Vec3 feet,int direction) {
        set(knight,-1,feet,0x90daff,"斩击镜中背甲");
        entityData.set(MIRROR,direction);
    }
    void set(ApocalypseKnight knight, int id, Vec3 feet, int color, String label) {
        owner=knight;
        action=owner.cast;
        key=id;
        updated=owner.tickCount;
        setPos(feet);
        entityData.set(COLOR,color);
        setCustomName(Component.literal(label));
        setCustomNameVisible(knight.demo() && !label.isEmpty());
    }
    @Override public void tick() {
        super.tick();
        if (!level().isClientSide && (owner==null || !owner.isAlive() || owner.cast!=action || owner.tickCount-updated>2)) discard();
    }
    @Override public boolean hurt(DamageSource source,float amount) {
        if(facing()>=0) return owner!=null && owner.mirror.strike(this,source,amount);
        if (action==null || owner.showing() || owner.cast!=action || !isAlive() || !(source.getEntity() instanceof ServerPlayer p)
                || !owner.team().contains(p) || WeaponCombat.isSkillDamage(source)) return false;
        if (!Float.isFinite(amount) || amount<=0 || !owner.judgement.permit(p,source)) return false;
        boolean melee=source.is(DamageTypes.PLAYER_ATTACK) && source.getDirectEntity()==p;
        if(melee && !p.canInteractWithEntity(this,.5)) return false;
        if(action.impact(p,key,source,amount)) return true;
        if (!melee && !(source.getDirectEntity() instanceof AbstractArrow)) return false;
        action.strike(p,key);
        return true;
    }
}
