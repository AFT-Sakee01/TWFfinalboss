package dev.twf.finalboss.boss;

import java.util.Arrays;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Replays a complete final stand against the real deterministic launch table.
 * Reference enumeration belongs to this test only. */
public final class StarStreamChecks {
    private static final AABB FIELD=new AABB(-176,-132,-181,185,145,173);
    private static final int N=LastSky.END;
    private static final Vec3[] PILOT=new Vec3[N+1];
    static {
        for(int t=0;t<=N;t++) PILOT[t]=new Vec3(19*sin(t*.046),4+8*cos(t*.03),24*cos(t*.052));
    }
    private static int sampled,near,hits,actual;
    private static final LastSalvo.Sample PROBE=(birth,id,ray,a,b,hit)->{
        sampled++;
        if(hit) hits++;
    };
    private static void check(boolean ok,String name) { if(!ok) throw new AssertionError(name); }
    private static void verify() {
        long examined=0;
        int[] last=new int[N];
        for(int t=0;t<N;t++) {
            Vec3 from=PILOT[t],to=PILOT[t+1];
            int[] reference={0,0}, observed={0,0};
            for(int birth=LastSalvo.firstBirth(t,FIELD);birth<=t;birth++) {
                int age=t-birth;
                for(var ray:LastSalvo.launched(birth)) {
                    Vec3 a=ray.start(ray.speed()*age*(LastSalvo.BASE+age*LastSalvo.ACCEL),FIELD);
                    if(a==null) continue;
                    last[birth]=t;
                    examined++;
                    Vec3 b=ray.point(age+1);
                    if(AerialCast.crosses(from,to,a,b,LastSalvo.HIT)) reference[0]++;
                    if(AerialCast.crosses(from,to,a,b,LastSalvo.HIT+.75)) reference[1]++;
                }
            }
            int tick=t;
            boolean hit=LastSalvo.hit(from,to,t,FIELD,.75,12,(birth,index,ray,a,b,contact)->{
                PROBE.segment(birth,index,ray,a,b,contact);
                if(contact) observed[0]++;
                if(AerialCast.crosses(from,to,a,b,LastSalvo.HIT+.75)) observed[1]++;
                check(LastSalvo.launched(birth)[index]==ray,"wrong identity");
                check(abs(LastSalvo.time(ray,ray.distance(tick-birth+1))-(tick-birth+1))<1e-8,"acceleration");
            });
            check(hit==LastSalvo.hit(from,to,t,FIELD),"changed original hit at "+t);
            check(hit==(reference[0]>0) && Arrays.equals(reference,observed),"missed sample at "+t);
            actual+=observed[0]; near+=observed[1]-observed[0];
        }
        for(int birth=0;birth<N;birth++) check(last[birth]==LastSalvo.lastTick(birth,FIELD),"batch end "+birth);
        check(actual>0 && near>0 && sampled*10<examined,"insufficient coverage or culling");
        System.out.printf("600 batches: %,d active segments, %,d shortlisted, %,d hits, %,d near samples, no mismatches%n",
                examined,sampled,actual,near);
    }
    private static long replay(boolean watch) {
        long then=System.nanoTime();
        for(int t=0;t<N;t++) {
            if(LastSalvo.hit(PILOT[t],PILOT[t+1],t,FIELD,watch?.75:0,watch?12:0,watch?PROBE:null)) actual++;
        }
        return System.nanoTime()-then;
    }
    public static void main(String[] args) {
        verify();
        long[] baseline=new long[11], armed=new long[11];
        for(int i=-5;i<armed.length;i++) {
            long normal=replay(false), sampled=replay(true);
            if(i>=0) { baseline[i]=normal; armed[i]=sampled; }
        }
        Arrays.sort(baseline); Arrays.sort(armed);
        System.out.printf("median of 11 runs, LastSalvo.hit only: baseline %.2f us/tick, helmet + graze %.2f us/tick%n",
                baseline[5]/600000.,armed[5]/600000.);
    }
}
