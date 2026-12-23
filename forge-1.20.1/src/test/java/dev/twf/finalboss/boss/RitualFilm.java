package dev.twf.finalboss.boss;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Five live actions filmed in the disposable test castle. Only the health
 * thresholds are selected here. Timing, movement and effects run on the boss. */
final class RitualFilm {
    private int phase=1, first=-1, finished=-1, request, age;
    private boolean struck;
    private volatile String error;

    boolean advance(Minecraft mc,ApocalypseKnight boss,int clock) {
        if(error!=null) throw new IllegalStateException(error);
        mc.options.hideGui=true;
        if(boss.ritual()==phase) {
            age=max(0,(int)boss.ritualAge(boss.tickCount));
            if(first<0) {
                first=clock;
                mark("start",clock,boss);
            }
            int pulse=phase==1?48:phase<4?24:20;
            if(!struck && age>=pulse) {
                struck=true;
                mark("impact",clock,boss);
            }
        } else if(first>=0) {
            if(finished<0) {
                if(!struck) throw new IllegalStateException("Missed pulse in phase "+phase);
                finished=clock;
                mark("release",clock,boss);
            }
            age++;
            // Let the opening finish its entire runway, and let each
            // transformation release its first genuine cast before the cut.
            if(phase==1?clock>=105:clock-finished>=(phase==5?13:5)) {
                if(phase==5) {
                    LogUtils.getLogger().info("Knight ritual film complete at {} ticks",clock);
                    return true;
                }
                request=clock;
                first=finished=-1;
                struck=false;
                age=0;
                threshold(mc,boss.getId(),++phase);
            }
        } else if(clock-request>90) throw new IllegalStateException("Phase transition not received: "+phase);
        return false;
    }

    private void mark(String label,int clock,ApocalypseKnight boss) {
        LogUtils.getLogger().info("Knight ritual {} {} at {} ms, observer tick {} age {} position {}",
                phase,label,System.nanoTime()/1_000_000,clock,age,boss.position());
    }

    private void threshold(Minecraft mc,int id,int next) {
        var server=mc.getSingleplayerServer();
        if(!KnightBattleSmoke.ownWorld(server)) throw new IllegalStateException("Not the test world");
        var uuid=mc.player.getUUID();
        server.execute(()->{
            try {
                var p=server.getPlayerList().getPlayer(uuid);
                var k=p==null?null:TowerEvents.current(p);
                if(!KnightBattleSmoke.ownWorld(server) || p==null || !p.isCreative() || !p.hasPermissions(2)
                        || k==null || k.getId()!=id || k.range==null || !k.range.owns(p) || !k.demo()
                        || k.rotation.phase!=next-1 || k.inFinale() || k.team().size()!=1)
                    throw new IllegalStateException("Unexpected owner or demo state at phase "+next);
                k.resetTarget();
                k.rotation.enter(next-1);
                k.setHealth(k.getMaxHealth()*Rotation.threshold(next-1));
            } catch(RuntimeException ex) {
                error="Ritual film: "+ex;
            }
        });
    }

    record Shot(Vec3 eye,Vec3 aim) {}

    private static double ease(double a) {
        a=min(1,max(0,a));
        return a*a*(3-2*a);
    }

    Shot frame(ApocalypseKnight boss,float partial) {
        double t=age+partial;
        Vec3 feet=boss.getPosition(partial);
        double bearing,radius,height,focus;
        if(phase==1) {
            double fall=ease(t/48), stamp=ease((t-38)/11)-ease((t-50)/21);
            double depart=ease((t-72)/23);
            bearing=-.68+1.27*fall+.34*depart;
            radius=14-6.1*fall+3.4*stamp+9*depart;
            height=1.7+2.1*stamp+2.7*depart;
            focus=2.5-.5*fall-.24*stamp;
        } else {
            boolean wings=phase>=4;
            double rise=ease(t/35), flare=ease((t-8)/16)-ease((t-28)/19);
            double cut=ease((t-37)/13);
            bearing=(phase%2==0?1:-1)*(.84-.65*rise+.18*cut);
            radius=(wings?9.6:8)+flare*(wings?6.5:4.5)+5*cut;
            height=3.25-2.8*rise+1.7*flare+3*cut;
            focus=2.1+(wings?.85:.64)*flare;
        }
        Vec3 eye=feet.add(radius*sin(bearing),height,radius*cos(bearing));
        return new Shot(eye,feet.add(0,focus,0));
    }
}
