package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** An additional real ServerPlayer with no network peer, confined to the disposable test world. */
final class KnightTrialShot implements AutoCloseable {
    private final ServerPlayer pilot,observer;
    private final Vec3 start;
    private boolean warned,executed;
    KnightTrialShot(ApocalypseKnight boss,ServerPlayer observer) {
        var level=boss.world();
        var server=level.getServer();
        if (!KnightBattleSmoke.ownWorld(server)) throw new IllegalStateException("Missing disposable world");
        this.observer=observer;
        start=boss.center().add(4,0,1);
        pilot=new ServerPlayer(server,level,new GameProfile(UUID.randomUUID(),"Skybound"),net.minecraft.server.level.ClientInformation.createDefault());
        new ServerGamePacketListenerImpl(server,new Connection(PacketFlow.SERVERBOUND),pilot,net.minecraft.server.network.CommonListenerCookie.createInitial(pilot.getGameProfile(),false)) {
            @Override public void send(Packet<?> packet,PacketSendListener listener) {}
        };
        pilot.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        pilot.setPos(start);
        observer.connection.send(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(pilot)));
        level.addNewPlayer(pilot);
        if(!boss.join(pilot)) throw new IllegalStateException("Flight test admission");
        pilot.moveTo(start.x,start.y,start.z,104,0);
        pilot.setYHeadRot(104);
        pilot.setYBodyRot(104);
        pilot.setNoGravity(true);
    }

    boolean step(int t) {
        if(t>=44 && pilot.isAlive()) {
            double u=Math.min(1,(t-44)/15.);
            pilot.getAbilities().flying=true;
            pilot.setPos(start.add(0,3.22*u*u*(3-2*u),0));
            pilot.setDeltaMovement(Vec3.ZERO);
        }
        for(var path:Fx.take(pilot).paths()) if(path.kind()==Fx.Cue.VERDICT) {
            if(path.color()==0xc092ff) warned=true;
            if(path.color()==0xff3859) executed=true;
            LogUtils.getLogger().info("Knight trial strike at tick {} from {} to {} alive={}",t,path.from(),path.to(),pilot.isAlive());
        }
        return t<95 || warned && executed && !pilot.isAlive();
    }

    @Override public void close() {
        if(!pilot.isRemoved()) pilot.serverLevel().removePlayerImmediately(pilot,Entity.RemovalReason.DISCARDED);
        observer.connection.send(new ClientboundPlayerInfoRemovePacket(List.of(pilot.getUUID())));
    }
}
