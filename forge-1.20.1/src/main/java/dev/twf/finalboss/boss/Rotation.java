package dev.twf.finalboss.boss;

import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.util.RandomSource;

/** Only two inherited slots per phase. A ranged replacement occupies its original slot. */
final class Rotation {
    private static final int[][] POOL = {{1,4,5,2,6,3}, {101,104,7,11,8,9,12,10}, {18,107,108,13,17,14,16,15},
            {601,606,602,607,603,608,609,604}, {701,706,702,707,703,708,709,704}};
    private static final int[] SUBSTITUTIONS = {3,2,10,12,14,15};
    private final Deque<Integer> queue = new ArrayDeque<>();
    private final RandomSource rareRandom;
    private int rareIn=3, rare;
    private int round;
    private int firstEcho = -1;
    int phase = 1;

    Rotation() { this(RandomSource.create()); }
    Rotation(RandomSource rareRandom) { this.rareRandom=rareRandom; }

    void reset() {
        enter(1);
        firstEcho=-1;
    }
    static float threshold(int phase) {
        // Remaining HP after each phase. At 1000 HP the budgets are 150 / 200 / 150 / 300 / 200.
        return switch(phase) {
            case 1 -> .85f;
            case 2 -> .65f;
            case 3 -> .50f;
            case 4 -> .20f;
            default -> 0;
        };
    }
    boolean pending(double ratio) { return phase<POOL.length && ratio<=threshold(phase)+.000001; }
    int opener() { return phase<3 ? 200 : POOL[phase][0]; }
    void enter(int next) {
        queue.clear();
        round=0;
        phase=next;
        rareIn=3;
        rare=0;
    }
    int advance(RandomSource random) {
        enter(phase+1);
        if (phase>=4) return -1;
        if (phase==2) return firstEcho=random.nextInt(8);
        int next=random.nextInt(7);
        return next>=firstEcho ? next+1 : next;
    }
    // Previewing a cast while closing in on a pilot must never reroll the rare attack.
    int peek() {
        if(phase==5 && rareIn==0) return rare;
        return queue.isEmpty()?POOL[phase-1][0]:queue.getFirst();
    }
    int next(int rangedMask) {
        if(phase==5 && rareIn==0) {
            int id=rare;
            rare=id==710?711:710;
            rareIn=4+rareRandom.nextInt(2);
            return id;
        }
        if (queue.isEmpty()) {
            for (int id:POOL[phase-1]) {
                int choice=id;
                for (int i=0;i<SUBSTITUTIONS.length;i++) {
                    if (id==SUBSTITUTIONS[i] && ((rangedMask < 0 ? round%2==1 : (rangedMask & (1<<i))!=0))) choice=301+i;
                }
                queue.add(choice);
            }
            round++;
        }
        if(phase==5 && --rareIn==0 && rare==0) rare=710+rareRandom.nextInt(2);
        return queue.remove();
    }
    static boolean coop(int id) {
        return id==1 || id==6 || id==9 || id==11 || id==108 || id==18;
    }
}
