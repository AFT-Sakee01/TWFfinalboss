package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.monster.Monster;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredHolder;

/** The dimensions describe the damageable body, excluding raised weapons, halos and wings. */
enum GarrisonKind {
    GUARD("cracked_halberdier",64,6,.23,.89f,1.85f,22,0),
    HOUND("briar_hound",44,2,.32,.94f,1.08f,30,16),
    RAVEN("starfeather_raven",36,0,.28,.87f,1.49f,28,0),
    MOTH("lantern_moth",32,0,.245,.88f,1.52f,40,22),
    BEETLE("bell_beetle",56,8,.20,1.07f,.90f,26,0),
    SPIDER("starweaver_matriarch",152,6,.22,1.87f,1.49f,72,26),
    BELL("crescent_bellkeeper",168,8,.22,1.25f,2.16f,56,56),
    FORGE("sunforge_warden",192,10,.21,1.95f,2.18f,70,32),
    GOLEM("shackle_golem",264,12,.21,2.25f,2.8f,50,28),
    JAILER("storm_jailer",216,8,.27,1.25f,2.38f,44,38),
    BEAST("rotthorn_beast",240,6,.25,2f,1.75f,64,30);

    final String id;
    final int hp,armor,main,secondary;
    final double speed;
    final float width,height;
    private DeferredHolder<EntityType<?>, EntityType<GarrisonMob>> entry;
    GarrisonKind(String id,int hp,int armor,double speed,float w,float h,int main,int secondary) {
        this.id=id;this.hp=hp;this.armor=armor;this.speed=speed;
        width=w;height=h;this.main=main;this.secondary=secondary;
    }
    int seal() { return this==GOLEM?1:this==JAILER?2:this==BEAST?4:0; }
    boolean elite() { return this==SPIDER||this==BELL||this==FORGE||seal()!=0; }
    int healthForParty(int players) {
        if(!elite())return hp;
        // Round in hearts so every party size gets exactly twice its old, rounded health.
        int extra=Math.min(3,Math.max(0,players-1));
        return 2*(int)Math.round((hp/2)*(1+.3*extra));
    }
    EntityType<GarrisonMob> type() { return entry.get(); }
    void register(DeferredRegister<EntityType<?>> types) {
        entry=types.register(id,()-> EntityType.Builder.<GarrisonMob>of(
                (type,level)->new GarrisonMob(this,type,level),MobCategory.MONSTER)
                .sized(width,height).clientTrackingRange(8).updateInterval(2).build(TwfFinalBoss.ID+":"+id));
    }
    AttributeSupplier attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH,hp)
                .add(Attributes.MAX_ABSORPTION,8) // silk coat cap, no initial absorption
                .add(Attributes.ARMOR,armor).add(Attributes.MOVEMENT_SPEED,speed)
                .add(Attributes.FOLLOW_RANGE,20).add(Attributes.ATTACK_DAMAGE,10)
                .add(Attributes.KNOCKBACK_RESISTANCE,elite()?.85:this==BEETLE?.65:.12).build();
    }
}
