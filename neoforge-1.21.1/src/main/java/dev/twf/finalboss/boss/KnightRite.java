package dev.twf.finalboss.boss;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** The server owns the mount, weapon anchor, impact ticks and victory trigger. */
final class KnightRite {
    static final int COUNTDOWN=100, ARRIVAL=76, LAND=48, CHANGE=40, COLLAPSE=24;
    private KnightRite() {}
    static int duration(int phase) { return phase==1?ARRIVAL:phase==6?COLLAPSE:CHANGE; }
    static Vec3 entry(Vec3 roof,double t) {
        double u=max(0,min(1,(t-6)/(LAND-6.)));
        double lift=2.65*sin(PI*u);
        return roof.add(2.7*sin(PI*u)*sin(PI*u),16*(1-u*u)+lift,-12+9*u*u*(3-2*u));
    }
    private static void note(ApocalypseKnight k,SoundEvent sound,float pitch) {
        for(var p:k.team()) k.soundAtEar(p,sound,pitch);
    }
    static void emit(ApocalypseKnight k,int phase,int age) {
        Vec3 feet=k.position();
        Vec3 source=RitualPose.socket(phase,age,feet,k.getYRot(),phase==2);
        k.fx().shape(Fx.Kind.RITE,feet,source,k.getId()<<3|phase,age);
        switch(phase) {
            case 1 -> {
                if(age==0) note(k,SoundEvents.BEACON_ACTIVATE,.65f);
                if(age==12) note(k,SoundEvents.HORSE_ANGRY,.79f);
                if(age==33) note(k,SoundEvents.ELYTRA_FLYING,1.5f);
                if(age==LAND) {
                    k.fx().crash(feet.add(0,3,0),feet,0x839bff,22);
                    note(k,SoundEvents.HORSE_LAND,.58f);
                    note(k,SoundEvents.GENERIC_EXPLODE.value(),.76f);
                }
                if(age==61) note(k,SoundEvents.TRIDENT_RETURN,1.35f);
            }
            case 2,3 -> {
                if(age==0) note(k,phase==2?SoundEvents.BEACON_POWER_SELECT:SoundEvents.RESPAWN_ANCHOR_CHARGE,.69f);
                if(age==13) note(k,SoundEvents.TRIDENT_RETURN,phase==2?1.28f:.65f);
                if(age==24) {
                    note(k,phase==2?SoundEvents.TRIDENT_HIT_GROUND:SoundEvents.FIRECHARGE_USE,.67f);
                    note(k,SoundEvents.BELL_BLOCK,phase==2?1.52f:.61f);
                }
            }
            case 4,5 -> {
                if(age==6) note(k,SoundEvents.ENDER_DRAGON_FLAP,phase==4?.86f:.53f);
                if(age==20) note(k,phase==4?SoundEvents.TRIDENT_THUNDER.value():SoundEvents.LIGHTNING_BOLT_IMPACT,.71f);
            }
            case 6 -> {
                if(age==1) note(k,SoundEvents.SHIELD_BREAK,.54f);
                if(age==15) note(k,SoundEvents.ANVIL_LAND,.61f);
            }
        }
    }

    // One packet on a confirmed win, including the four authoritative vectors.
    // Releasing the arena and granting loot never depend on the animation.
    static void end(ApocalypseKnight k,ServerPlayer p,int result) {
        Vec3 feet=k.position();
        for(int i=0;i<DyingStar.LEADING;i++) {
            Fx.of(p).shape(Fx.Kind.NOVA,feet,feet.add(DyingStar.velocity(i)),result<<3|i,k.getYRot());
        }
    }
}
