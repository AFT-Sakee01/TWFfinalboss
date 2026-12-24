package dev.twf.finalboss.boss;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** All locations are from the current structure. Only the player hears their directional echo. */
final class CastleToll {
    private CastleToll() {}
    private static final int CYAN=0x69cfff,VIOLET=0xb394ff;
    static void reveal(ApocalypseKnight k) {
        Vec3 bell=k.arena.landmarks.bell();
        if(bell==null) return;
        k.fx().cue(Fx.Cue.DRAW,k.position().add(0,.4,0),bell,CYAN,23);
        k.fx().cue(Fx.Cue.SHOCK,bell,bell.add(11,0,0),CYAN,20);
        for(var p:k.team()) chime(k,p,1,.66f);
        if(k.demo()) k.range.narrate("§6外城的空钟响了。钟舌就铸在骑枪的尾端！");
    }
    static void chime(ApocalypseKnight k,ServerPlayer p,double toward,float pitch) {
        if(p.connection==null) return;
        Vec3 bell=k.arena.landmarks.bell();
        if(bell==null) { k.soundAtEar(p,SoundEvents.BELL_BLOCK,pitch); return; }
        // The actual bell can be several hundred blocks away. Keep the audible
        // source within attenuation range but preserve the changing bearing.
        Vec3 ear=p.getEyePosition();
        Vec3 point=ear.add(k.center().lerp(bell,toward).subtract(ear).normalize().scale(5));
        p.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.BELL_BLOCK),
                SoundSource.HOSTILE,point.x,point.y,point.z,1.05f,pitch,p.getRandom().nextLong()));
    }
    static void pulse(ApocalypseKnight k,int age) {
        Vec3 bell=k.arena.landmarks.bell();
        if(age<400 && age%80==12 && bell!=null)
            for(var p:k.team()) chime(k,p,1,.73f+age*.001f);
        if(age%3!=0) return;
        double swing=CastleVisit.swing(age%(age<400?80:20));
        if(bell!=null) k.fx().shape(Fx.Kind.HOLLOW_BELL,bell,null,0,swing);
        Vec3 shaft=k.center().add(0,1.2,0);
        for(int i=1;i<=4;i++) {
            Vec3 tower=k.site(i).add(0,4,0);
            k.fx().shape(Fx.Kind.CASTLE_TOLL,shaft,tower,VIOLET,age);
            if(i==4 && bell!=null) k.fx().shape(Fx.Kind.CASTLE_TOLL,tower,bell,CYAN,age);
        }
        for(var p:k.team()) {
            Vec3 at=p.position();
            if(age%15==0) illuminate(p,shaft,age>=400);
            if(at.distanceToSqr(shaft)<35*35) continue;
            // The low outline travels beneath the pilot, outside the line of sight to the attack.
            Vec3 dir=at.subtract(shaft).multiply(1,0,1).normalize();
            if(dir.lengthSqr()<.1) dir=new Vec3(1,0,0);
            Vec3 mid=at.add(0,-.54,0);
            if(k.arena.landmarks.inDungeon(p.blockPosition())) mid=at.add(0,.12,0);
            Fx.of(p).shape(Fx.Kind.CASTLE_TOLL,mid.subtract(dir.scale(5)),mid.add(dir.scale(5)),0x5889db,age);
        }
    }
    // Look only in the pilot's loaded neighbourhood. A pulse adheres to the face
    // of an actual door, force field or bridge deck, never to an unloaded blueprint.
    private static void illuminate(ServerPlayer p,Vec3 shaft,boolean returning) {
        var level=p.serverLevel();
        var feet=p.blockPosition();
        int lit=0;
        for(Direction face:Direction.values()) {
            for(int j=1;j<=6;j++) {
                BlockPos pos=feet.relative(face,j);
                if(!level.hasChunkAt(pos)) break;
                var state=level.getBlockState(pos);
                if(state.isAir()) continue;
                var key=BuiltInRegistries.BLOCK.getKey(state.getBlock());
                if(!key.getNamespace().equals("twilightforest")) break;
                String type=key.getPath();
                if(!type.endsWith("_force_field") && !type.contains("castle")) break;
                Vec3 normal=Vec3.atLowerCornerOf(face.getOpposite().getNormal());
                Vec3 mid=Vec3.atCenterOf(pos).add(normal.scale(.56));
                Vec3 tangent=face.getAxis().isVertical()?mid.subtract(shaft).multiply(1,0,1).normalize():
                        new Vec3(0,mid.y<shaft.y?-1:1,0);
                Vec3 a=mid.subtract(tangent.scale(1.55)), b=mid.add(tangent.scale(1.55));
                Fx.of(p).cue(Fx.Cue.DRAW,returning?b:a,returning?a:b,returning?CYAN:VIOLET,13);
                if(++lit>=2) return;
                break;
            }
        }
    }
    static void end(ApocalypseKnight k,ServerPlayer p) {
        chime(k,p,1,.56f);
        Vec3 look=p.getLookAngle().multiply(1,0,1).normalize();
        if(look.lengthSqr()<.1) look=new Vec3(0,0,1);
        Vec3 echo=p.position().add(look.scale(2.25));
        Fx.of(p).shape(Fx.Kind.CLAPPER,k.center(),echo,0xffb866,0);
        var landing=k.arena.victoryFeet();
        CastleVisit.moulds(p,landing==null?k.center():Vec3.atBottomCenterOf(landing));
    }
}
