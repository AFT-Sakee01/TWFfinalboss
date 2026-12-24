package dev.twf.finalboss.boss.armor.stars;

/** Identity of one actual damage budget. Shared tails retain it until the last flight ends.
 * No entity references: cancelling a cast or a world cannot retain the shooter. */
public final class StarVolley {
    private int tails;
    private boolean done;
    private int next=1<<20;

    public void attach() { tails++; done=false; }
    public int reserve(int count) { int first=next; next+=count; return first; }
    public void release() { if(--tails==0) finish(); }
    public void finish() { done=true; }
    boolean ended() { return done; }
}
