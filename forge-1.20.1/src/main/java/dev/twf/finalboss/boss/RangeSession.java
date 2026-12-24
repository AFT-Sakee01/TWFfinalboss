package dev.twf.finalboss.boss;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import static dev.twf.finalboss.boss.RangeStats.*;

/** A training session owns the cadence, while the same Cast instances own geometry and timings. */
final class RangeSession {
    private final ApocalypseKnight boss;
    private final UUID host;
    private final Map<UUID,Score> scores=new HashMap<>();
    private int state=IDLE, selection, round, generation=1, ready, wait;
    private boolean repeat,dirty=true;
    private static final int DEMO_TICKS=200*20; // 0.5% maximum HP per second outside intermissions
    private static final int[] ORBIT={7,14,302,107,304,305};
    private int orbitIndex=-1, chapter;
    ShowProgram program;
    boolean demo() { return state==DEMO || state==SHOW; }
    boolean airPractice() {
        return (state==READY || state==CAST || state==RECOVER) && AerialCast.isAir(selection);
    }
    void stopShow() {
        if(program!=null) program.close();
        program=null;
    }
    boolean orbit() { return demo() && orbitIndex>=0; }

    private static final class Score {
        int hits, taken, clean, previous, first=-1;
        float damage, loss, last;
        final float[] recent=new float[100];
        void hit(int now,float amount) {
            hits++;
            damage+=amount;
            last=amount;
            recent[now%100]+=amount;
            if(first<0) first=now;
        }
        float dps(int now) {
            if(first<0) return 0;
            float sum=0;
            for(float n:recent) sum+=n;
            return sum*20/Math.max(20,Math.min(100,now-first+1));
        }
    }

    RangeSession(ApocalypseKnight boss,ServerPlayer owner) {
        this.boss=boss;
        host=owner.getUUID();
    }
    boolean owns(ServerPlayer p) { return host.equals(p.getUUID()); }
    boolean accepts() { return state==IDLE || state==DONE || demo(); }
    private Score score(ServerPlayer p) { return scores.computeIfAbsent(p.getUUID(),id->new Score()); }

    void enter(ServerPlayer p) {
        score(p);
        if(!demo()) {
            int index=boss.team().indexOf(p);
            TowerArena.move(p,boss.center().add(offset(index),0,5),180);
        }
        dirty=true;
        Fx.scoreboard(p,stats(p,false));
    }
    void exit(ServerPlayer p) {
        scores.remove(p.getUUID());
        Fx.scoreboard(p,OFF);
        dirty=true;
    }
    private double offset(int i) { return i==0?0:((i+1)/2)*2.2*(i%2==0?1:-1); }
    void hit(ServerPlayer p,float amount) {
        if(amount<=0 || !Float.isFinite(amount)) return;
        score(p).hit(boss.tickCount,amount);
        dirty=true;
    }
    void incoming(ServerPlayer p,float amount) {
        if(amount<=0 || !boss.arena.slots.containsKey(p.getUUID())) return;
        var s=score(p);
        s.taken++;
        s.loss+=amount;
        dirty=true;
    }
    RangeStats stats(ServerPlayer p,boolean menu) {
        if(program!=null) return new RangeStats(boss.getId(),generation,program.id(),SHOW,
                program.index+1,program.playlist(),boss.team().size(),owns(p),true,menu,0,0,0,0,program.hits,program.loss,0,program.targetFlags());
        var s=score(p);
        int clock=switch(state) {
            case DEMO -> orbit()?-1:boss.inFinale()?6:boss.rotation.phase;
            case READY -> ready;
            case CAST -> boss.cast==null?0:boss.cast.t;
            case RECOVER -> Math.max(boss.recovery,wait);
            default -> 0;
        };
        return new RangeStats(boss.getId(),generation,selection,state,round,clock,boss.arena.slots.size(),
                owns(p),repeat,menu,s.hits,s.damage,s.last,s.dps(boss.tickCount),s.taken,s.loss,s.clean,0);
    }
    private int lastFlags;
    void publish() {
        if(program!=null && lastFlags!=program.targetFlags()) {
            lastFlags=program.targetFlags();
            dirty=true;
        }
        if(!dirty && boss.tickCount%5!=0) return;
        dirty=false;
        for(var p:boss.team()) Fx.scoreboard(p,stats(p,false));
    }
    void menu(ServerPlayer p) { Fx.scoreboard(p,stats(p,true)); }
    void reset(ServerPlayer p) {
        scores.remove(p.getUUID());
        Fx.scoreboard(p,stats(p,false));
    }
    private int error(ServerPlayer p,String msg) {
        p.displayClientMessage(Component.literal("§e"+msg),true);
        return 0;
    }
    int play(ServerPlayer p,int id,boolean loop) {
        if(!owns(p)) return error(p,"由房主切换招式");
        var drill=RangeBook.get(id);
        if(drill==null) return error(p,"该招式不存在");
        if(drill.page()==5 && boss.team().size()<2) return error(p,"协作练习需要至少两人");
        if(demo()) boss.demoBar(false);
        stopShow();
        orbitIndex=-1;
        selection=id;
        repeat=id!=0 && loop;
        round=0;
        scores.clear();
        restart();
        publish();
        return 1;
    }
    int show(ServerPlayer p,int phase) {
        if(ShowProgram.size(phase)==0) return error(p,"阶段为 1 到 5");
        return beginShow(p,phase);
    }
    int targets(ServerPlayer p,int id) {
        if(id<=0 || RangeBook.get(id)==null) return error(p,"该招式不存在");
        return beginShow(p,-id);
    }
    int barrage(ServerPlayer p) { return beginShow(p,0); }
    private int beginShow(ServerPlayer p,int phase) {
        if(!owns(p)) return error(p,"由房主切换演示阶段");
        boss.resetTarget();
        orbitIndex=-1;
        boss.rotation.reset();
        scores.clear();
        if(program==null) program=new ShowProgram(boss,phase);
        else program.seek(phase);
        boss.rotation.phase=program.phase;
        selection=round=0;
        repeat=false;
        state=SHOW;
        ready=32;
        generation++;
        boss.arena.slots.replaceAll((member,slot)->0);
        boss.demoBar(true);
        dirty=true;
        publish();
        return 1;
    }
    int startFinale(ServerPlayer p) {
        if(startDemo(p)==0) return 0;
        ready=0;
        boss.rotation.enter(5);
        boss.pose(boss.center().add(19,16,-17),boss.center(),true);
        boss.setHealth(1);
        return 1;
    }
    int startDemo(ServerPlayer p) { return startDemo(p,false); }
    int startDemo(ServerPlayer p,boolean orbit) {
        if(!owns(p)) return error(p,"由房主开启战斗演示");
        boss.resetTarget();
        stopShow();
        boss.rotation.reset();
        orbitIndex=orbit?0:-1;
        scores.clear();
        selection=round=0;
        repeat=false;
        state=DEMO;
        chapter=0;
        ready=orbit?40:KnightRite.COUNTDOWN;
        generation++;
        // Observe from each player's current position, including the satellite towers.
        boss.arena.slots.replaceAll((member,slot)->0);
        boss.demoBar(true);
        dirty=true;
        publish();
        return 1;
    }

    // Advance only when the knight actually starts a cast, after landing and recovery.
    int peekOrbit() { return ORBIT[orbitIndex%ORBIT.length]; }
    int nextOrbit() {
        if(orbitIndex==ORBIT.length) {
            orbitIndex=0;
            boss.setHealth(boss.getMaxHealth());
        }
        return ORBIT[orbitIndex++];
    }

    void narrate(String line) {
        if(state==DEMO) for(var p:boss.team()) p.displayClientMessage(Component.literal(line),true);
    }
    private boolean battle() {
        if(chapter!=boss.rotation.phase && boss.getHealth()>1) {
            chapter=boss.rotation.phase;
            narrate(orbit()?"§b绕塔巡演  ·  从侧面能看到骑枪划出的弧线":switch(chapter) {
                case 1 -> "§6试枪  ·  裂隙在主塔上空张开，第一声马蹄响起";
                case 2 -> "§b围塔  ·  月盾升空，旧王的回响穿过林海";
                case 3 -> "§6天启  ·  日冕点燃，四座角塔与主塔相连";
                case 4 -> "§e破云  ·  战场扩展到整座城堡，团灭后可从第四阶段继续";
                default -> "§d终钟  ·  幽灵骑兵追随骑士飞过城墙";
            });
        }
        if(ready>0) {
            if(!orbit()) boss.entrance(ready);
            boss.warmup(ready,orbit()?peekOrbit():1);
            ready--;
            return false;
        }
        if(!(boss.cast instanceof EchoCast)) {
            float max=boss.getMaxHealth();
            float floor=orbit()?1f:Math.max(1f,max*Rotation.threshold(boss.rotation.phase));
            if(boss.getHealth()>floor)
                boss.setHealth(Math.max(floor,boss.getHealth()-max/DEMO_TICKS));
            if(!orbit() && boss.rotation.phase==5 && boss.getHealth()<=1 && boss.cast==null && !boss.movingBetweenCasts()) {
                narrate("§6终钟绝响  ·  骑士重返塔心，星流即将漫过城墙");
                boss.beginFinale();
                return false;
            }
        }
        return true;
    }

    private void restart() {
        boss.resetTarget();
        boss.rotation.reset();
        generation++;
        ready=selection==0?0:30;
        state=selection==0?IDLE:READY;
        if(state==READY) round++;
        int index=0;
        var drill=RangeBook.get(selection);
        if(airPractice()) boss.rotation.enter(AerialCast.phase(selection));
        boolean close=drill.skill()==5 || drill.skill()==6 || drill.skill()==12;
        for(var p:boss.team()) {
            var s=score(p);
            s.previous=s.taken;
            boss.arena.slots.put(p.getUUID(),0);
            TowerArena.move(p,boss.center().add(offset(index++),0,close?0:selection==0?5:3),180);
            if(airPractice()) boss.arena.flight.start(p);
        }
        dirty=true;
    }
    private void complete() {
        for(var s:scores.values()) if(s.previous==s.taken) s.clean++;
        if(repeat && airPractice()) {
            // A pilot practising over a bridge or a remote spire keeps that location
            // and the original ability grant across consecutive aerial rounds.
            for(var s:scores.values()) s.previous=s.taken;
            ready=30;
            state=READY;
            generation++;
            round++;
            dirty=true;
        } else if(repeat) restart();
        else {
            state=DONE;
            boss.resetTarget();
            boss.rotation.reset();
            generation++;
            dirty=true;
        }
    }
    boolean advance() {
        for(var s:scores.values()) s.recent[boss.tickCount%100]=0;
        if(program!=null) {
            program.tick();
            float high=program.phase==1?1f:Rotation.threshold(program.phase-1);
            float low=Rotation.threshold(program.phase);
            boss.setHealth(Math.max(1,boss.getMaxHealth()*(high-(high-low)*program.phaseIndex()/ShowProgram.size(program.phase))));
            if(ready>0) {
                boss.warmup(ready--,program.preview());
                return false;
            }
            return true;
        }
        if(demo()) return battle();
        boss.setHealth(boss.getMaxHealth());
        if(state==IDLE || state==DONE) return false;
        var drill=RangeBook.get(selection);
        if(drill.page()==5 && boss.team().size()<2) {
            boss.hint("§d队友离开，已返回定桩");
            selection=0;
            repeat=false;
            round=0;
            restart();
            return false;
        }
        if(state==RECOVER) {
            if(wait>0) wait--;
            if(boss.recovery>0 || boss.movingBetweenCasts()) return true;
            if(wait==0) {
                if(!(repeat && airPractice()) && boss.returningToDummy()) return true;
                complete();
            }
            return false;
        }
        if(state==READY) {
            if(ready>0) {
                boss.warmup(ready,drill.page()==5?-drill.skill():drill.skill());
                ready--;
                return false;
            }
            boss.cast=drill.open(boss,3,round-1);
            state=CAST;
            dirty=true;
        }
        return true;
    }
    void landed() {
        if(program!=null) { program.next(); dirty=true; return; }
        if(demo()) return;
        state=RECOVER;
        wait=24;
        dirty=true;
    }
}
