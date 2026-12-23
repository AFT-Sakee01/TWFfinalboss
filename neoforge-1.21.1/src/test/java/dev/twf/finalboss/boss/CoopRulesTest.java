package dev.twf.finalboss.boss;

import static dev.twf.finalboss.boss.CoopRules.*;

/** Standalone server tick-boundary tests. No game bootstrap is needed. */
public final class CoopRulesTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        check(prep(1)==40 && prep(6)==40 && prep(9)==20 && prep(11)==20
                && prep(108)==10 && prep(18)==10, "portal lead by phase");
        check(!canReflect(19) && canReflect(20) && canReflect(35) && !canReflect(36), "mirror beat");
        check(!mayAttack(50,-1,80) && !mayAttack(49,50,80) && mayAttack(50,50,80)
                && mayAttack(129,50,80) && !mayAttack(130,50,80), "exclusive damage duration");
        check(!coreOpen(-1,true,0) && coreOpen(0,true,0) && !coreOpen(11,false,0), "flag must be charged");
        check(!coreOpen(33,true,1) && !coreOpen(35,false,1) && coreOpen(34,true,1)
                && coreOpen(79,true,1) && !coreOpen(80,true,1) && !coreOpen(78,true,2), "second crack");
        for (int r=9;r<=15;r++) {
            for (double side:new double[]{-2.2,2.2}) {
                check(hooks(side,2,side,-(r+4)), "valid post");
                check(!hooks(side,-1,side,-(r+4)) && !hooks(-side,2,side,-(r+4)), "wrong post");
            }
            for (int k=-10*r;k<=10*r;k++) {
                boolean crossed=false;
                for (int tick=80;tick<=110;tick++) {
                    double z=r*(2*progress(tick,80,110)-1);
                    crossed|=swept(k*.1,z-r/15.0,z);
                }
                check(crossed,"spear sweep skipped floor");
            }
        }
        for (int mask=0;mask<8;mask++) {
            Locks locks=new Locks();
            for (int slot=1;slot<=3;slot++) {
                int start=40*(slot-1);
                check(!locks.turn(start-1,slot) && !locks.turn(start+30,slot), "outside lock window");
                if ((mask & (1 << (slot-1)))==0) continue;
                check(locks.turn(start+29,slot) && !locks.turn(start+29,slot), "one use per lock");
            }
            int obtained=Integer.bitCount(mask);
            check(!locks.repair(119) && !locks.repair(150), "invalid repair time");
            check(locks.repair(149)==(obtained<3) && !locks.repair(149), "one repair only");
            check(locks.count()==Math.min(3,obtained+1), "repair count");
            locks.brace(149);
            locks.crouch(149);
            locks.brace(170);
            locks.crouch(170);
            check(!locks.braced() && !locks.crouched() && !locks.shield(), "invalid shield timing");
            check(!locks.toll(170), "unbraced bell");
            if ((mask&1)==0) {
                locks.brace(150);
                check(!locks.shield(), "missing relay crouch");
                locks.crouch(169);
            } else {
                locks.crouch(150);
                check(!locks.shield(), "missing lead brace");
                locks.brace(169);
            }
            check(locks.shield() && locks.braced() && locks.crouched(), "independent team actions");
            check(!locks.toll(169) && !locks.toll(200), "wrong bell timing");
            check(locks.toll(199)==(obtained>=2) && !locks.toll(199), "final bell conditions");
        }
        Locks soloBrace=new Locks();
        check(soloBrace.turn(0,1) && soloBrace.turn(40,2) && soloBrace.turn(80,3), "three locks");
        soloBrace.brace(150);
        check(!soloBrace.shield() && soloBrace.toll(170), "missed rain cover also blocked the bell");
        check(shock(true,true,true)==36 && shock(true,false,false)==36, "direct hit priority");
        check(shock(false,true,true)==0 && shock(false,false,true)==4 && shock(false,false,false)==28,
                "no stacked punishment");
        System.out.println("CoopRulesTest passed");
    }
}
