package dev.twf.finalboss.boss;

import dev.twf.finalboss.combat.WeaponCombat;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** A pickable reflection during air recovery. Neither health nor cooldown is duplicated. */
final class DungeonMirror {
    private final ApocalypseKnight boss;
    private record Face(BlockPos field,Direction side,Vec3 feet) {}
    private record Reflection(Face face,Sigil target) {}
    private final Map<ServerPlayer,Reflection> active=new HashMap<>();
    DungeonMirror(ApocalypseKnight boss) { this.boss=boss; }
    void remove(ServerPlayer player) {
        var r=active.remove(player);
        if(r!=null) r.target.discard();
    }
    void clear() {
        for(var r:active.values()) r.target.discard();
        active.clear();
    }
    private boolean open() {
        return boss.isAlive() && boss.arena.natural && !boss.inFinale() && !boss.showing()
                && boss.cast==null && boss.recovery>0 && (boss.motion()==600 || boss.motion()==700);
    }
    private boolean field(BlockPos pos) {
        var world=boss.world();
        if(!world.hasChunkAt(pos)) return false;
        var key=BuiltInRegistries.BLOCK.getKey(world.getBlockState(pos).getBlock());
        return key.getNamespace().equals("twilightforest") && key.getPath().endsWith("_force_field");
    }
    private boolean eligible(ServerPlayer p) {
        if(!p.isAlive() || p.isSpectator() || p.level()!=boss.level()
                || !boss.arena.landmarks.inDungeon(p.blockPosition())) return false;
        // Don't raycast through hundreds of unloaded blocks for a remote pilot.
        return p.distanceToSqr(boss)>16*16 || !KnightNavigation.clear(boss,boss.position(),p.position(),false);
    }
    private boolean visible(ServerPlayer p,Vec3 point) {
        return boss.world().clip(new ClipContext(p.getEyePosition(),point,ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,p)).getType()==HitResult.Type.MISS;
    }
    private Face find(ServerPlayer p) {
        var center=p.blockPosition();
        var eye=p.getEyePosition();
        Face best=null;
        double near=5.5*5.5;
        for(var block:BlockPos.betweenClosed(center.offset(-6,0,-6),center.offset(6,2,6))) {
            if(!field(block) || !boss.arena.landmarks.inDungeon(block)) continue;
            for(Direction side:Direction.Plane.HORIZONTAL) {
                var normal=Vec3.atLowerCornerOf(side.getNormal());
                var point=Vec3.atCenterOf(block).add(normal.scale(1.01));
                double y=Math.max(block.getY()-1,Math.min(block.getY()+.25,p.getY()));
                var feet=new Vec3(point.x,y,point.z);
                var middle=feet.add(0,.94,0);
                double d=eye.distanceToSqr(middle);
                if(d>=near || eye.subtract(point).dot(normal)<.12) continue;
                var box=AABB.ofSize(feet.add(0,.825,0),.95,1.65,.95);
                if(!boss.world().noCollision(box) || !visible(p,middle)) continue;
                near=d;
                best=new Face(block.immutable(),side,feet);
            }
        }
        return best;
    }
    void tick() {
        if(!open()) { clear(); return; }
        for(var p:boss.team()) {
            if(!eligible(p)) { remove(p); continue; }
            var r=active.get(p);
            if(r!=null && (!r.target.isAlive() || r.target.distanceToSqr(p)>36 || !field(r.face.field)
                    || !visible(p,r.face.feet.add(0,.94,0)))) { remove(p); r=null; }
            if(r!=null) { r.target.updated=boss.tickCount; continue; }
            if(boss.recovery%4!=0) continue;
            Face f=find(p);
            if(f==null) continue;
            Sigil target=KnightRegistry.SIGIL.get().create(boss.world());
            if(target==null) continue;
            target.reflect(boss,f.feet,f.side.get2DDataValue());
            if(!boss.world().addFreshEntity(target)) continue;
            active.put(p,new Reflection(f,target));
            boss.soundAtEar(p,SoundEvents.AMETHYST_BLOCK_CHIME,.78f);
            boss.hint(p,"§b镜中背甲 · 趁收招贴近力场挥剑");
        }
    }
    boolean strike(Sigil target,DamageSource src,float amount) {
        if(!open() || !target.isAlive() || !src.is(DamageTypes.PLAYER_ATTACK) || WeaponCombat.isSkillDamage(src)
                || !(src.getEntity() instanceof ServerPlayer p) || src.getDirectEntity()!=p) return false;
        if(!active.containsKey(p) || !eligible(p) || !p.canInteractWithEntity(target,.5)
                || !visible(p,target.position().add(0,.94,0))) return false;
        // Two players may be looking at overlapping images on the same panel.
        Reflection panel=active.values().stream().filter(x->x.target==target).findFirst().orElse(null);
        if(panel==null || !field(panel.face.field) || !boss.hurt(src,amount)) return false;
        boss.fx().burst(boss.position().add(0,2.34,0),0xffc065);
        boss.fx().burst(target.position().add(0,.94,0),0xa9eaff);
        boss.sound(target.position(),SoundEvents.ANVIL_HIT,1.4f);
        return true;
    }
}
