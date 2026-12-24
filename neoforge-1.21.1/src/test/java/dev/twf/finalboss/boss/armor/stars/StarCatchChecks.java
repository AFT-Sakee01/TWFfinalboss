package dev.twf.finalboss.boss.armor.stars;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static dev.twf.finalboss.boss.armor.stars.StarSweep.*;

/** No world or clock mocking. Runs directly on the two test runtime classpaths. */
public final class StarCatchChecks {
    public static void end(net.minecraft.server.level.ServerPlayer player) { StarCatch.end(player); }
    public static void perfect(net.minecraft.server.level.ServerPlayer player) { StarCatch.perfect(player); }
    public static void leave(net.minecraft.server.level.ServerPlayer player) { StarCatch.remove(player); }
    private static final Vec3 ZERO=Vec3.ZERO;
    private static void check(boolean ok,String name) { if(!ok) throw new AssertionError(name); }
    private static Vec3 pos(double x,double z) { return new Vec3(x,0,z); }

    private static void geometry() {
        AABB box=new AABB(-.5,-.5,-.5,.5,.5,.5);
        check(box(box,pos(-3,0),pos(3,0))==HIT,"tunnelling arrow");
        check(box(box,pos(-3,1.25),pos(3,1.25))==(IN|OUT),"exact margin");
        check(box(box,pos(-3,1.25001),pos(3,1.25001))==0,"too far");
        check(box(box,new Vec3(-3,1.1,1.1),new Vec3(3,1.1,1.1))==0,"inflated cube corner");
        check(box(box,pos(-3,1),pos(0,1))==IN,"approach");
        check(box(box,pos(0,1),pos(3,1))==OUT,"depart");
        check(box(box,pos(0,1),pos(0,1))==0,"stuck in wall");
        check(sphere(ZERO,ZERO,pos(-4,1.75),pos(4,1.75),1,false)==(IN|OUT),"crystal radius");
        check(sphere(pos(0,3),pos(0,-3),pos(-4,0),pos(4,0),1,false)==HIT,"moving victim");
        check(sphere(ZERO,ZERO,new Vec3(-3,50,1.2),new Vec3(3,50,1.2),1,true)==(IN|OUT),"flat cast");
        check(sphere(ZERO,ZERO,new Vec3(-3,50,1.2),new Vec3(3,50,1.2),1,false)==0,"3D cast");
        check(eta(pos(13,0),pos(-1,0),ZERO,1,12,false)==12,"12 ticks");
        check(eta(pos(13.01,0),pos(-1,0),ZERO,1,12,false)<0,"horizon");
        check(eta(pos(4,0),pos(1,0),ZERO,1,12,false)<0,"receding");
        check(eta(pos(4,2),pos(-1,0),ZERO,1,12,false)<0,"parallel miss");
    }

    private static void groups() {
        var a=new StarLedger();
        var b=new StarLedger();
        var wave=new StarVolley();
        wave.attach(); wave.attach();
        a.sample(wave,0,IN|OUT,1);
        b.sample(wave,1,IN|OUT,1);
        wave.release();
        check(!a.settle(2) && !b.settle(2),"premature group award");
        a.sample(wave,4,HIT,23);
        b.sample(wave,2,IN|OUT,23);
        wave.release();
        check(!a.settle(24) && b.settle(24),"graze then hit, independent budgets");
        check(!b.settle(48) && b.count()==1,"duplicate wave");
        var stopped=new StarVolley();
        a.sample(stopped,1,IN,50);
        a.sample(stopped,2,OUT,51);
        stopped.finish();
        check(!a.settle(51),"wall, disappearance, different shot");
        var interrupted=new StarVolley();
        a.sample(interrupted,7,IN|OUT,60);
        check(!a.settle(370),"cancelled attack paid on timeout");
        var pass=new StarLedger.Pass();
        pass.record(0,IN,1);
        pass.record(0,HIT,2);
        pass.record(0,OUT,3);
        check(!pass.eligible(),"hit then exit");
        var same=new StarVolley();
        a.sample(same,0,IN,400);
        a.sample(same,0,OUT,401);
        same.finish();
        check(a.settle(401),"same projectile exited");
        check(!a.gain(401) && !a.gain(420) && a.gain(421),"20 tick cap");
        check(!a.spend() && a.count()==2,"partial spend");
        check(a.gain(441) && !a.gain(461) && a.count()==3,"three stars");
        check(a.spend() && !a.spend() && a.count()==0,"atomic spend");
        a.gain(481); a.combat(600);
        check(!a.expire(899) && a.expire(900) && a.count()==0,"300 ticks out of combat");
        var drop=new StarVolley();
        a.sample(drop,4,IN|OUT,901);
        a.clear(); drop.finish();
        check(!a.settle(930),"unequip");
    }

    private static void frequency() {
        var w=new StarWarning();
        Vec3 look=pos(0,1),behind=pos(0,-4);
        int[] n={0,0};
        StarWarning.Sink sink=(at,v,eta,life)->{
            if(life==0) n[1]++;
            else {
                check(at==behind && eta==3 && life==3,"first offscreen arrival");
                n[0]++;
            }
        };
        for(int t=0;t<600;t++) {
            for(int i=0;i<128;i++) w.offer(pos(-5,-1),look,4+i*.04,ZERO,look,0);
            w.offer(pos(0,1),look,1,ZERO,look,0);
            w.offer(behind,look,2.6,ZERO,look,0);
            w.flush(t,true,sink);
        }
        w.offer(behind,look,2,ZERO,look.reverse(),180);
        w.flush(600,true,sink);
        w.flush(601,true,sink);
        check(n[0]==300 && n[1]==1,"warning flood or stale warning");
        var ledger=new StarLedger();
        int awarded=0;
        for(int tick=0;tick<600;tick++) {
            for(int j=0;j<32;j++) if(ledger.gain(tick)) awarded++;
            if(ledger.count()==3) ledger.spend();
        }
        check(awarded==30,"star flood");
        System.out.println("600 ticks: 78000 candidates -> "+n[0]+" warnings + "+n[1]+" clear, 19200 catches -> "+awarded+" stars");
    }
    public static void main(String[] args) {
        geometry(); groups(); frequency();
        System.out.println("StarCatchChecks OK");
    }
}
