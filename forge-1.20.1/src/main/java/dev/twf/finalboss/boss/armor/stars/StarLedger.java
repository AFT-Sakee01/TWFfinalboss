package dev.twf.finalboss.boss.armor.stars;

import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;

/** One ledger per wearer. Never make a provisional award that a later hit has to undo. */
final class StarLedger {
    static final int QUIET=300, INTERVAL=20;
    private long next=Long.MIN_VALUE, combat;
    private int stars;
    private final Map<StarVolley,Pass> groups=new IdentityHashMap<>();

    static final class Pass {
        private final HashSet<Integer> entering=new HashSet<>();
        private boolean hit, crossed;
        private long touched;
        void record(int shot,int phase,long now) {
            touched=now;
            if((phase&StarSweep.HIT)!=0) hit=true;
            if(hit || crossed) return;
            if((phase&StarSweep.IN)!=0) entering.add(shot);
            if((phase&StarSweep.OUT)!=0 && entering.remove(shot)) crossed=true;
        }
        boolean eligible() { return crossed && !hit; }
    }

    void sample(StarVolley group,int shot,int phase,long now) {
        if(phase==0) return;
        combat(now);
        groups.computeIfAbsent(group,g->new Pass()).record(shot,phase,now);
    }
    boolean settle(long now) {
        boolean gained=false;
        for(var it=groups.entrySet().iterator();it.hasNext();) {
            var e=it.next();
            // Interrupted flights have no natural closing event. Never pay on timeout.
            if(e.getKey().ended()) {
                if(e.getValue().eligible()) gained|=gain(now);
                it.remove();
            } else if(now-e.getValue().touched>=QUIET) it.remove();
        }
        return gained;
    }
    void combat(long now) { combat=now; }
    boolean gain(long now) {
        combat(now);
        if(stars==3 || now<next) return false;
        stars++;
        next=now+INTERVAL;
        return true;
    }
    int count() { return stars; }
    boolean expire(long now) {
        if(stars==0 || now-combat<QUIET) return false;
        stars=0;
        return true;
    }
    boolean spend() {
        if(stars!=3) return false;
        clear();
        return true;
    }
    void clear() { stars=0; groups.clear(); }
}
