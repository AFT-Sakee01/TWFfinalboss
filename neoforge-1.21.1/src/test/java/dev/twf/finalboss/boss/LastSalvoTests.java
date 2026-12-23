package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import java.util.Arrays;
import java.util.Locale;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static java.lang.Math.*;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class LastSalvoTests {
    // All coordinates are relative to the knight's chest. This isolates the
    // shared volley from the individual locks, auroras and other finale moves.
    private static final AABB FIELD=new AABB(-182,-112,-224,271,98,194);
    private static final int[] HEIGHTS={-1,7,20};
    private static final int GRID=5, DIRECTIONS=8;
    private static final double HALF_WIDTH=23, SPEED=.83;

    private static void check(boolean condition,String message) {
        if(!condition) throw new AssertionError(message);
    }

    private static final class Probe {
        final Vec3 initial;
        final double turn;
        Vec3 previous;
        int next,hits;

        Probe(Vec3 initial,double turn) {
            previous=this.initial=initial;
            this.turn=turn;
        }
        void step(int tick) {
            Vec3 now=turn==0?initial:initial.yRot((float)(tick*turn));
            if(tick>=next && LastSalvo.hit(previous,now,tick,FIELD)) {
                hits++;
                next=tick+LastJudgment.protection(tick);
            }
            // The orbit continues through immunity. On the first vulnerable
            // tick, sweep only the last movement, not the entire protected arc.
            previous=now;
        }
    }

    private static final class Layer {
        final Probe[] roof=new Probe[GRID*GRID], rim=new Probe[DIRECTIONS], orbit=new Probe[DIRECTIONS];
        Layer(double y) {
            for(int x=0;x<GRID;x++) for(int z=0;z<GRID;z++) {
                double stride=2*HALF_WIDTH/(GRID-1);
                roof[x*GRID+z]=new Probe(new Vec3(x*stride-HALF_WIDTH,y,z*stride-HALF_WIDTH),0);
            }
            for(int i=0;i<DIRECTIONS;i++) {
                double angle=2*PI*i/DIRECTIONS;
                var start=new Vec3(cos(angle)*50,y,sin(angle)*50);
                rim[i]=new Probe(start,0);
                orbit[i]=new Probe(start,(i%2==0?1:-1)*SPEED/50);
            }
        }
        void step(int tick) {
            for(var p:roof) p.step(tick);
            for(var p:rim) p.step(tick);
            for(var p:orbit) p.step(tick);
        }
    }

    private static int sum(Probe[] group) {
        return Arrays.stream(group).mapToInt(p->p.hits).sum();
    }

    // Re-identify a moving shot by its shared endpoint in adjacent render
    // frames. Test the actual swept path against the production collision API.
    private record Segment(Vec3 from,Vec3 to,int kind) {}
    private static final class Census implements LastSalvo.Visitor {
        int count,peak,peakTick,mappedAt=-1;
        Segment previous,first,continuation;
        @Override public void shot(Vec3 before,Vec3 now,int kind,double alpha) {
            if(alpha<=0) return;
            count++;
            if(mappedAt>=0 || alpha<.8 || before.distanceToSqr(now)<.0001) return;
            if(previous!=null && previous.kind==kind && previous.to.distanceToSqr(before)<1.e-8)
                continuation=new Segment(before,now,kind);
            if(first==null && now.lengthSqr()>16 && now.lengthSqr()<30*30)
                first=new Segment(before,now,kind);
        }
        void step(int tick) {
            count=0;
            first=continuation=null;
            LastSalvo.visit(tick,FIELD,this);
            if(count>peak) { peak=count; peakTick=tick; }
            if(continuation!=null && LastSalvo.hit(previous.from,previous.to,tick-1,FIELD)
                    && LastSalvo.hit(continuation.from,continuation.to,tick,FIELD)) mappedAt=tick;
            previous=first;
        }
    }

    private static void run() {
        var census=new Census();
        var layers=Arrays.stream(HEIGHTS).mapToObj(Layer::new).toArray(Layer[]::new);
        for(int tick=0;tick<600;tick++) {
            census.step(tick);
            for(var layer:layers) layer.step(tick);
        }
        int inner=0,outer=0,moving=0;
        for(int i=0;i<layers.length;i++) {
            Layer layer=layers[i];
            int roof=sum(layer.roof), rim=sum(layer.rim), orbit=sum(layer.orbit);
            inner+=roof;
            outer+=rim;
            moving+=orbit;
            long reached=Arrays.stream(layer.roof).filter(p->p.hits>0).count();
            check(reached>=layer.roof.length-1,"Missed a roof point at height "+HEIGHTS[i]);
            System.out.printf(Locale.ROOT,"Last salvo y=%d roof=%d hits (%d/%d sites), r50 stationary=%d hits (%d pilots), orbit=%d hits (%d pilots)%n",
                    HEIGHTS[i],roof,reached,layer.roof.length,rim,DIRECTIONS,orbit,DIRECTIONS);
        }
        double inside=inner/(double)(GRID*GRID*layers.length);
        double far=outer/(double)(DIRECTIONS*layers.length);
        double flying=moving/(double)(DIRECTIONS*layers.length);
        System.out.printf(Locale.ROOT,"Last salvo peak=%d at %d, rendered hit ticks %d,%d, hits/pilot roof=%.3f r50=%.3f orbit=%.3f%n",
                census.peak,census.peakTick,census.mappedAt-1,census.mappedAt,inside,far,flying);
        check(census.peak>=1200 && census.peak<=3200,"Shared salvo outside the intended density budget");
        check(census.mappedAt>0,"Failed to match a moving rendered shot to live contacts");
        // Only upper and grazing rays remain. The spread must still put
        // at least four times as much pressure on the roof as on either orbit.
        check(inside>=8 && far>0 && flying>0 && inside>4*far && inside>4*flying,
                "The same stream must reach the perimeter but be denser close to its source");
    }

    @GameTest(template="arena",batch="last_sky")
    public static void crystalFlightAndNetOrigin(GameTestHelper h) {
        int[] launches=new int[LastLoom.NODES];
        boolean crossed=false,netCrossed=false;
        for(int birth=0;birth<600;birth++) {
            int[] counts=new int[LastLoom.NODES];
            for(var ray:LastSalvo.launched(birth)) {
                int node=ray.node();
                boolean direct=node==LastSalvo.CORE;
                Vec3 origin=direct?Vec3.ZERO:LastLoom.node(node,birth);
                check(ray.point(0).distanceToSqr(origin)<1e-10,"Wrong muzzle for crystal");
                if(!direct) counts[node]++;
                check(ray.point(25).distanceToSqr(origin)<ray.point(75).distanceToSqr(origin),
                        "Bullet returned to the roof");
                if((direct?crossed:netCrossed) || birth>300) continue;
                Vec3 contact=ray.point(80);
                if(!FIELD.contains(contact) || contact.horizontalDistanceSqr()<100*100) continue;
                Vec3 p=ray.point(79).lerp(contact,.5);
                check(LastSalvo.hit(p,p,birth+79,FIELD),"Lost a projectile before reaching the outer castle");
                if(direct) crossed=true;
                else netCrossed=true;
            }
            for(int j=0;j<counts.length;j++) {
                boolean allowed=birth>=400 ? counts[j]==5 || counts[j]==6 : counts[j]==4;
                check(LastLoom.fire(j,birth)?allowed:counts[j]==0,"Net discharge timing mismatch");
                if(counts[j]>0) launches[j]++;
            }
        }
        check(crossed && netCrossed && Arrays.stream(launches).min().orElse(0)>=16,"Missing remote shots");
        System.out.println("Loom launch counts "+Arrays.toString(launches)+"; both muzzles struck beyond 100 blocks");
        h.succeed();
    }

    @GameTest(template="arena",batch="last_sky")
    public static void upperSalvoEverySecond(GameTestHelper h) {
        // The top two bands and the original grazing jets keep their old directions.
        int launches=0;
        for(int start=0;start<LastSky.END;start+=20) {
            int[] bins=new int[16];
            for(int t=start;t<start+20;t++) {
                int up=0,core=0;
                for(var ray:LastSalvo.launched(t)) {
                    launches++;
                    Vec3 v=ray.axis();
                    check(abs(v.lengthSqr()-1)<1e-8,"Invalid launch axis");
                    if(ray.node()!=LastSalvo.CORE) {
                        check(v.y>=0,"Downward knot spray at "+t);
                        continue;
                    }
                    core++;
                    if(core<=(t<400?13:18)) check(v.y>0,"Lower hemisphere still active");
                    else check(abs(v.y)<=.226,"Grazing jet left the battlements");
                    if(v.y<0) continue;
                    if(v.y>.5) up++;
                    int bearing=(int)floor(atan2(v.z,v.x)*4/PI)&7;
                    int band=min(1,(int)(v.y*2));
                    bins[band*8+bearing]++;
                }
                check(up>=6 && core==(t<400?20:25)+t%3,"Unexpected core count at "+t);
            }
            check(Arrays.stream(bins).min().orElse(0)>0,"Empty sector during second "+start/20);
        }
        System.out.println("Upper and grazing shots plus loom launches: "+launches);
        h.succeed();
    }

    @GameTest(template="arena",batch="last_sky")
    public static void towerSalvoCoverage(GameTestHelper h) {
        run();
        h.succeed();
    }

    public static void main(String[] args) { run(); }
}
