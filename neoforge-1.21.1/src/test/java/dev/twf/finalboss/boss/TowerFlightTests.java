package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import dev.twf.finalboss.TwfFinalBoss;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundPlayerAbilitiesPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class TowerFlightTests {
    @GameTest(template="arena",batch="tower_flight")
    public static void practiceCastleEnvelope(GameTestHelper h) {
        var c=h.absoluteVec(new Vec3(12.5,130,12.5));
        var arena=new TowerArena(h.getLevel(),c,10,true);
        var air=arena.flight;
        h.assertTrue(air.minY()==c.y-104 && air.maxY()==c.y+80,"Wrong practice height");
        for(var site:arena.sites)
            h.assertTrue(air.contains(site) && air.contains(site.add(5,5,5)),"Clipped tower "+site);
        var outer=c.add(120,-88,-112);
        h.assertTrue(air.clamp(outer,2).equals(outer),"Practice clipped to main roof");
        h.assertTrue(air.clamp(c.add(156,81,-150),2).equals(c.add(142,78,-142)),"Bad inset");
        h.assertTrue(!air.contains(c.add(144.1,0,0)) && !air.contains(c.add(0,-105,0))
                && !air.contains(c.add(0,81,0)),"Open practice boundary");
        h.succeed();
    }

    @GameTest(template="arena",batch="tower_flight")
    public static void asymmetricCastleEnvelope(GameTestHelper h) {
        // Different pieces own each extreme. A radius about the gazebo would clip
        // the western keep or incorrectly include a large strip east of the castle.
        var air=new TowerArena(h.getLevel(),new Vec3(-511.5,162,-767.5),24,true).flight;
        air.include(new BoundingBox(-536,120,-792,-488,174,-744));
        air.include(new BoundingBox(-789,68,-780,-552,80,-756));
        air.include(new BoundingBox(-510,87,-930,-482,223,-855));
        air.include(new BoundingBox(-397,47,-731,-341,150,-681));
        air.include(new BoundingBox(-525,-26,-741,-440,45,-606));
        h.assertTrue(air.minX()==-813 && air.maxX()==-316 && air.minZ()==-954 && air.maxZ()==-581
                && air.minY()==-34 && air.maxY()==272,"Lost an asymmetric castle extent");
        for(var point:new Vec3[]{new Vec3(-788.5,81,-761),new Vec3(-496,224,-929),
                new Vec3(-340.5,149,-702),new Vec3(-500,-25,-606)}) {
            h.assertTrue(air.contains(point) && air.clamp(point,2).equals(point),"Lost castle piece at "+point);
        }
        h.assertTrue(air.clamp(new Vec3(-840,-200,-960),2).equals(new Vec3(-811,-32,-952))
                && air.clamp(new Vec3(-168,292,-435),2).equals(new Vec3(-318,270,-583)),
                "Clamp projected onto the main roof");
        h.assertFalse(air.contains(new Vec3(-315,60,-702)),"Overextended eastern boundary");
        air.include(new BoundingBox(-500,-120,-700,-488,425,-688));
        h.assertTrue(air.minY()==h.getLevel().getMinBuildHeight()
                && air.maxY()==h.getLevel().getMaxBuildHeight()-2,"Missing build limit clip");
        h.succeed();
    }

    @GameTest(template="arena",batch="tower_flight")
    public static void airborneAttacksAndEscape(GameTestHelper h) {
        var level=h.getLevel();
        for(int id:new int[]{601,701}) {
            var c=h.absoluteVec(new Vec3(12.5,64,12.5));
            var p=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"TowerPilot"));
            p.setPos(c);
            p.setOnGround(true);
            var k=KnightRegistry.KNIGHT.get().create(level);
            k.prepare(new TowerArena(level,c,10,true),id);
            try {
                h.assertTrue(k.join(p),"Pilot not admitted");
                k.countdown=0;
                for(int i=0;i<60 && !p.getAbilities().mayfly;i++) { k.tickCount++; k.tick(); }
                h.assertTrue(k.airBattle() && p.getAbilities().mayfly && p.getAbilities().flying,
                        "Air opener did not enable flight "+id);
                p.setOnGround(false);
                var tip=c.add(113,-42,-116);
                h.assertFalse(k.judgement.teleport(p,tip),"Legal move between towers blocked");
                p.setPos(tip);
                for(int i=0;i<70;i++) {
                    k.tickCount++;
                    k.judgement.sample(p);
                    k.arena.flight.guard(p);
                }
                h.assertTrue(p.position().equals(tip) && k.judgement.permit(p,p.damageSources().playerAttack(p))
                        && k.judgement.protectedSpace(BlockPos.containing(tip)),"Legal flight judged or unprotected");
                var arrow=new Arrow(level,p,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW),null);
                k.judgement.launch(p,arrow);
                p.setPos(c.add(143.8,0,0));
                h.assertTrue(k.judgement.permit(p,p.damageSources().arrow(arrow,p)),"Legal shot rejected after movement");
                p.setPos(c.add(144.2,0,0));
                h.assertFalse(k.judgement.permit(p,p.damageSources().arrow(arrow,p)),"Arrow counted after leaving combat");
                h.assertFalse(k.judgement.permit(p,p.damageSources().playerAttack(p)),"Out-of-bounds hit accepted");
                h.assertTrue(Fx.take(p).paths().stream().noneMatch(a->a.kind()==Fx.Cue.VERDICT),"False flight warning");
                h.assertTrue(k.judgement.teleport(p,c.add(0,81,0)),"Ceiling escape allowed");
                h.assertTrue(Fx.take(p).paths().stream().anyMatch(a->a.kind()==Fx.Cue.VERDICT),"Escape warning missing");
                if(id==601) TowerEvents.logout(new PlayerEvent.PlayerLoggedOutEvent(p));
                else { p.setHealth(0); k.tick(); }
                h.assertTrue(!TowerEvents.inFight(p) && !p.getAbilities().mayfly && !p.getAbilities().flying,
                        "Flight survived logout or death "+id);
            } finally {
                k.discard();
                Fx.take(p);
            }
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="tower_flight")
    public static void flightGrantAndRecovery(GameTestHelper h) {
        var level=h.getLevel();
        var p=new ServerPlayer(level.getServer(),level,new GameProfile(UUID.randomUUID(),"TowerWing"),ClientInformation.createDefault());
        var packets=new ArrayList<ClientboundPlayerAbilitiesPacket>();
        new ServerGamePacketListenerImpl(level.getServer(),new Connection(PacketFlow.SERVERBOUND),p,CommonListenerCookie.createInitial(p.getGameProfile(),false)) {
            @Override public void send(Packet<?> packet,PacketSendListener listener) {
                if(packet instanceof ClientboundPlayerAbilitiesPacket change) packets.add(change);
            }
        };
        var c=h.absoluteVec(new Vec3(12.5,64,12.5));
        p.setPos(c);
        level.addNewPlayer(p);
        try {
            var air=new TowerArena(level,c,10,false).flight;
            var a=p.getAbilities();
            p.setOnGround(true);
            p.setXRot(22);
            p.setYRot(74);
            a.setFlyingSpeed(.07f);
            packets.clear();
            air.start(p);
            air.start(p);
            h.assertTrue(p.getY()>c.y && packets.size()==1 && packets.get(0).canFly() && packets.get(0).isFlying(),
                    "Missing or repeated takeoff");
            var edge=c.add(145,18,4);
            var obstruction=BlockPos.containing(air.clamp(edge,1.5));
            level.getChunkAt(obstruction);
            if((obstruction.getX()&15)==0) level.getChunkAt(obstruction.west());
            p.setPos(edge);
            air.guard(p);
            h.assertTrue(air.contains(p.position()) && p.getY()==c.y+18 && p.getXRot()==22 && p.getYRot()==74,
                    "Boundary correction grounded or turned player");
            var prior=level.getBlockState(obstruction);
            try {
                level.setBlock(obstruction,Blocks.STONE.defaultBlockState(),2);
                p.setPos(edge);
                air.guard(p);
                h.assertTrue(air.contains(p.position()) && p.position().distanceTo(edge)<8
                        && level.noCollision(p,p.getBoundingBox()),"Wall forced a collision or a return to the roof");
            } finally { level.setBlock(obstruction,prior,2); }
            a.flying=false;
            p.setPos(new Vec3(c.x+6,air.minY()-1,c.z+7));
            air.guard(p);
            h.assertTrue(a.flying && air.contains(p.position()),"Missed landing was not caught");
            TowerEvents.login(new PlayerEvent.PlayerLoggedInEvent(p));
            h.assertTrue(p.position().equals(c) && !a.mayfly && !a.flying && !packets.get(packets.size()-1).canFly(),
                    "Unmanaged flight leaked across re-login or left player aloft");
            a.mayfly=true;
            a.flying=true;
            air.start(p);
            a.flying=false;
            air.stop(p);
            h.assertTrue(a.mayfly && a.flying && a.getFlyingSpeed()==.07f,"Prior flight settings lost");
        } finally {
            level.removePlayerImmediately(p,Entity.RemovalReason.DISCARDED);
        }
        h.succeed();
    }
}
