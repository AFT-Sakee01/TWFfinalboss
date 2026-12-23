package dev.twf.finalboss.boss;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;

/** One server-side action. Time is counted in game ticks, starting at zero. */
abstract class Cast {
    final ApocalypseKnight boss;
    final int id;
    // Only the normal rotation owns follow-ups. Single drills retain their own ending.
    boolean inRotation;
    int t;
    Cast(ApocalypseKnight boss, int id) { this.boss = boss; this.id = id; }
    abstract String name();
    abstract void tick();
    boolean allows(ServerPlayer p) { return true; }
    boolean block(ServerPlayer p, DamageSource source) { return false; }
    static final int RIDER=-1;
    /** A real impact on the rider or on a specific attackable ward. The caller checks attribution. */
    boolean impact(ServerPlayer p,int key,DamageSource source,float amount) { return false; }
    void strike(ServerPlayer p, int key) {}
    void close() {}
    void finish(Vec3 feet, int ticks, boolean broken) { boss.finish(feet, ticks, broken); }
    void finish() { finish(boss.landing(), 80, false); }
}
