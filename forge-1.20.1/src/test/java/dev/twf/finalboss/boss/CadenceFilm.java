package dev.twf.finalboss.boss;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Optional camera in the disposable test world. Skip to the next health
 * threshold after the ground sequence, then let both flight rotations run. */
final class CadenceFilm {
    private Vec3 aim,eye,oldAim,oldEye;
    private int last=-1, phase=1, ending=-1;
    private boolean rested,ground,air;
    private volatile String error;

    boolean advance(Minecraft mc,ApocalypseKnight k,int clock) {
        if(error!=null) throw new IllegalStateException(error);
        mc.options.hideGui=true;
        int m=k.motion();
        if(m!=last || k.rest()>0 && !rested) {
            LogUtils.getLogger().info("Knight cadence move {} rest {} at {} ms, observer tick {} position {}",
                    m,k.rest(),System.nanoTime()/1_000_000,clock,k.position());
            last=m;
        }
        if(k.rest()>0) rested=true;
        if(m==19) ground=true;
        if(m==610) air=true;
        if(phase==1 && m==5 && ground && k.motionTime(k.tickCount)>=20) {
            if(!rested) throw new IllegalStateException("No rest before melee");
            phase=4;
            advancePhase(mc,k.getId(),4);
        }
        if(phase==4 && m==610 && k.motionTime(k.tickCount)>=12) {
            phase=5;
            advancePhase(mc,k.getId(),5);
        }
        if(m==712 && ending<0) {
            if(!air) throw new IllegalStateException("Missing fourth-phase rush");
            ending=clock+50;
        }
        Vec3 rider=k.position().add(0,1.6,0), pilot=mc.player.position().add(0,1,0);
        double span=rider.distanceTo(pilot), t=clock*.011;
        double close=max(0,min(1,(span-4)/14));
        Vec3 focus=rider.lerp(pilot,.1+.29*close);
        double range=9.8+span*.75;
        double angle=phase==1?.68+.48*sin(t):3.77+.42*sin(t*.84);
        Vec3 offset=new Vec3(cos(angle)*range,(.27+.26*close)*range,sin(angle)*range);
        Vec3 cam=focus.add(offset);
        for(int i=1;i<=6 && !OrbitCapture.clear(mc,cam,rider);i++) {
            double shrink=1-i*.12;
            cam=focus.add(offset.x*shrink,offset.y+i*4,offset.z*shrink);
        }
        oldAim=aim==null?focus:aim;
        oldEye=eye==null?cam:eye;
        aim=oldAim.lerp(focus,.34);
        eye=oldEye.lerp(cam,cam.distanceTo(oldEye)>18?.33:.19);
        if(!OrbitCapture.clear(mc,eye,rider)) eye=cam;
        return ending>=0 && clock>=ending;
    }

    private void advancePhase(Minecraft mc,int id,int next) {
        var server=mc.getSingleplayerServer();
        if(!KnightBattleSmoke.ownWorld(server)) throw new IllegalStateException("Not the test world");
        var uuid=mc.player.getUUID();
        server.execute(()->{
            var p=server.getPlayerList().getPlayer(uuid);
            var k=p==null?null:TowerEvents.current(p);
            if(!KnightBattleSmoke.ownWorld(server) || k==null || k.getId()!=id ||
                    !k.demo() || !k.range.owns(p) || !p.isCreative() || k.team().size()!=1) {
                error="Unexpected test world";
                return;
            }
            if(next==4) {
                k.resetTarget();
                k.rotation.enter(3);
            }
            k.setHealth(k.getMaxHealth()*Rotation.threshold(next-1));
        });
    }
    RitualFilm.Shot frame(float partial) {
        return eye==null?null:new RitualFilm.Shot(oldEye.lerp(eye,partial),oldAim.lerp(aim,partial));
    }
}
