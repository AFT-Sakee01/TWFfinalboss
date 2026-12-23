package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static java.lang.Math.*;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class LastPatrolTests {
    private static final Vec3 CROWN=new Vec3(-952483.5,162,1140872.5);
    private static void check(boolean condition,String reason) {
        if(!condition) throw new AssertionError(reason);
    }
    private static boolean same(Vec3 a,Vec3 b) { return a.distanceToSqr(b)<1e-12; }
    private static final class Pilot {
        final LastPatrol patrol=new LastPatrol(CROWN);
        final List<Fx.Shape> frame=new ArrayList<>();
        int hits;
        Vec3 before;

        int fly(int tick,Vec3 position) {
            frame.clear();
            if(before==null) before=position;
            int damage=patrol.advance((k,a,b,id,age)->frame.add(new Fx.Shape(k,a,b,id,age)),before,position,tick);
            check(frame.size()<32,"Patrol packet overflow");
            check(damage==0 || damage==(tick<400?14:18),"Unexpected missile damage");
            if(damage!=0) hits++;
            before=position;
            return damage;
        }
    }

    @GameTest(template="arena",batch="castle_air")
    public static void patrolTracksAndIntercepts(GameTestHelper h) {
        checkAll();
        h.succeed();
    }

    private static void checkAll() {
        checkPatrol();
        checkMissiles();
        checkLock();
        checkIntercept();
        checkPlayers();
    }

    private static void checkPatrol() {
        for(int i=0;i<4;i++) {
            Vec3 previous=LastPatrol.feet(CROWN,i,0);
            check(same(previous,CROWN.add(0,-1.32,0)),"Horse spawned away from the rider");
            double low=99, high=-99;
            for(int t=1;t<600;t++) {
                Vec3 feet=LastPatrol.feet(CROWN,i,t), d=feet.subtract(CROWN);
                if(t>=26) {
                    check(d.horizontalDistance()>=50 && d.horizontalDistance()<=60,"Left the outer orbit");
                    check(feet.distanceTo(previous)>1 && feet.distanceTo(previous)<3.5,"Horse halted or warped");
                    low=min(low,d.y);
                    high=max(high,d.y);
                }
                check(LastPatrol.heading(i,t).dot(feet.subtract(previous).normalize())>.98,"Incorrect heading at "+t);
                previous=feet;
            }
            check(low>=24 && low<25 && high>35 && high<=36,"No banking in patrol");
        }
    }

    private static void checkMissiles() {
        var pilot=new Pilot();
        var previous=new HashMap<Integer,Fx.Shape>();
        int turns=0,coasts=0,early=0,late=0,blue=0;
        for(int t=0;t<600;t++) {
            pilot.fly(t,CROWN.add(OuterFlight.offset(t,50,OuterFlight.SPEED)));
            int darts=0;
            for(var s:pilot.frame) {
                int id=s.color();
                var old=previous.put(id,s);
                boolean seeker=s.kind()==Fx.Kind.PATROL_SEEKER;
                Vec3 v=s.b().subtract(s.a());
                if(old==null) {
                    check(s.width()==1 && same(s.a(),LastPatrol.muzzle(CROWN,LastPatrol.horse(id),t)),
                            "Launch did not coincide with the horse's muzzle");
                    check(LastPatrol.arming(t)==(seeker?-1:1),"Charge and payload disagree");
                    if(t<400) early++;
                    else late++;
                    if(!seeker) darts++;
                    continue;
                }
                check(same(s.a(),old.b()) && abs(s.width())==abs(old.width())+1,"Broken trail");
                Vec3 v0=old.b().subtract(old.a());
                if(!seeker || s.width()<0) {
                    check(same(v0,v),"Locked projectile turned");
                    if(seeker) coasts++;
                } else {
                    check(old.width()>0,"Reacquired after turning orange");
                    double angle=v0.normalize().dot(v.normalize());
                    check(angle>=cos(.095),"Instant missile turn");
                    if(angle<.99999) turns++;
                }
            }
            if(darts>0) {
                check(darts>=3 && darts<=5,"Unexpected interception burst size");
                blue++;
            }
        }
        check(blue>=5 && turns>12 && coasts>22,"Missing interception or guided flight");
        check(early>0 && 2*late>early && pilot.frame.isEmpty(),"No acceleration or unfinished last volley");
    }

    private static void checkLock() {
        var up=new Pilot();
        var down=new Pilot();
        var evade=new Pilot();
        Vec3 lock=CROWN.add(44,34,19);
        int coast=-1;
        boolean steered=false;
        for(int t=0;t<92;t++) {
            double lift=min(5,max(0,t-37))*.83;
            up.fly(t,lock.add(0,lift,0));
            down.fly(t,lock.add(0,-lift,0));
            evade.fly(t,lock.add(0,coast<0?0:(t-coast)*.78,0));
            if(t==36) check(up.frame.equals(down.frame),"Different launches for identical positions");
            if(t>37 && !up.frame.isEmpty() && !down.frame.isEmpty()) {
                var a=up.frame.get(0);
                var b=down.frame.get(0);
                if(a.width()>0 && b.width()>0 && a.b().y-b.b().y>.5) steered=true;
            }
            if(coast<0 && !evade.frame.isEmpty() && evade.frame.get(0).width()<0) coast=t;
        }
        check(steered && up.hits==1 && down.hits==1,"A change of altitude did not draw the seeker");
        check(coast>36 && evade.hits==0,"No opportunity to dodge a committed missile");
    }

    private static void checkIntercept() {
        var straight=new Pilot();
        var dodge=new Pilot();
        Vec3 start=CROWN.add(-24,35,47), motion=new Vec3(.56,0,0);
        int fire=-1;
        boolean hit=false, cleared=false;
        for(int t=65;t<152;t++) {
            Vec3 p=start.add(motion.scale(t-65));
            int damage=straight.fly(t,p);
            int evade=dodge.fly(t,fire<0?p:p.add(0,(t-fire)*.71,0));
            for(var s:straight.frame) if(s.kind()==Fx.Kind.PATROL_BLUE && s.width()==1) fire=t;
            if(fire>=0) {
                check(evade==0,"Changing altitude failed to evade the blue burst");
                if(damage>0) {
                    check(t-fire>=10,"Did not leave a reaction window");
                    hit=true;
                }
                for(var s:dodge.frame) if(s.kind()==Fx.Kind.PATROL_BLUE && s.width()>30
                        && s.b().distanceTo(p)>12) cleared=true;
            }
        }
        check(hit && cleared,"Blue burst failed to intercept or continue past the predicted point");
    }

    private static void checkPlayers() {
        var high=new Pilot();
        var low=new Pilot();
        var forward=new Pilot();
        var reverse=new Pilot();
        // OuterFlight gives foot positions. The pilot's torso is .9 above the
        // roof baseline, while the knight launches from two blocks above it.
        var base=CROWN.add(0,-1.1,0);
        for(int t=0;t<600;t++) {
            high.fly(t,CROWN.add(-167,54,139));
            low.fly(t,CROWN.add(218,-86,-105));
            forward.fly(t,base.add(OuterFlight.offset(t,50,OuterFlight.SPEED)));
            reverse.fly(t,base.add(OuterFlight.offset(t,50,-OuterFlight.SPEED)));
            if(t==36) check(high.frame.get(0).b().subtract(high.frame.get(0).a()).dot(
                    low.frame.get(0).b().subtract(low.frame.get(0).a()))<0,"Pilots shared a lock");
        }
        System.out.println("Patrol contacts at two remote targets "+high.hits+"/"+low.hits+
                ", banking both ways "+forward.hits+"/"+reverse.hits);
        check(min(high.hits,low.hits)>=10,"Remote pilot escaped the patrol");
        check(max(forward.hits,reverse.hits)<=2,"Guidance left no escape for a banking player");
    }

    public static void main(String[] args) { checkAll(); }
}
