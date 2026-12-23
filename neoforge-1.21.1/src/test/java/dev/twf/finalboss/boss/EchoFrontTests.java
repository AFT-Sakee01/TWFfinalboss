package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import io.netty.buffer.Unpooled;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Pure codec and coordinate checks. No players, world lookups or client renderer required. */
@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class EchoFrontTests {
    private static final int EXTRA=3*Double.BYTES+Float.BYTES;
    private static final Vec3 AIM=Vec3.directionFromRotation(-11,-137.25f);

    private static EchoNetwork.Frame roundTrip(GameTestHelper h,FriendlyByteBuf buf,EchoNetwork.Frame sent) {
        buf.clear();
        sent.write(buf);
        // Original payload: one-byte king, short tick, safety byte, optional direction flag and vector.
        int base=5+(sent.rift()==null?0:12);
        h.assertTrue(buf.readableBytes()==base+(sent.front()==null?0:EXTRA),
                "Echo frame grew unexpectedly at "+sent.tick()+" for "+sent.pattern());
        EchoNetwork.Frame read=EchoNetwork.Frame.read(buf);
        h.assertTrue(!buf.isReadable() && read.pattern()==sent.pattern() && read.tick()==sent.tick()
                && read.safety()==sent.safety() && Objects.equals(read.front(),sent.front()),
                "Echo pose, safety or control tick corrupted: "+sent);
        h.assertTrue(sent.rift()==null ? read.rift()==null :
                read.rift()!=null && read.rift().distanceToSqr(sent.rift())<1e-13,
                "Lost trophy throw direction: "+sent);
        return read;
    }

    @GameTest(template="arena")
    public static void echoFrontWireBudget(GameTestHelper h) {
        FriendlyByteBuf buf=new FriendlyByteBuf(Unpooled.buffer(64,128));
        try {
            h.assertTrue(EchoPattern.values().length==8 && EXTRA==28,"Unexpected echo variants or pose size");
            for (EchoPattern king:EchoPattern.values()) for (int phase=2;phase<=3;phase++) {
                for (int wave=0;wave<2;wave++) {
                    int first=wave==0?0:120;
                    EchoFront front=new EchoFront(new Vec3(-28765432.875,214.03125,23555123.125+wave),
                            wave==0?-174.375f:73.25f,phase==3);
                    for (int flags=0;flags<4;flags++) {
                        Vec3 aim=(flags&1)==0?null:AIM;
                        boolean safe=(flags&2)!=0;
                        int overhead=0;
                        for (int tick=first;tick<EchoPattern.END && EchoPattern.wave(tick)==wave;tick+=5) {
                            var frame=new EchoNetwork.Frame(king,tick,aim,safe,tick==first?front:null);
                            roundTrip(h,buf,frame);
                            overhead+=buf.writerIndex()-(aim==null?5:17);
                        }
                        h.assertTrue(overhead==28,"Expected exactly one shared muzzle update per wave");
                        // A viewer entering between regular updates receives the pose at their actual join tick.
                        roundTrip(h,buf,new EchoNetwork.Frame(king,first+17,aim,safe,front));
                    }
                }
                for (int stop=-2;stop<=-1;stop++) {
                    var end=roundTrip(h,buf,new EchoNetwork.Frame(king,stop,null,false,null));
                    h.assertTrue(end.front()==null && end.rift()==null && buf.writerIndex()==5,
                            "End or interruption carried a stale projection");
                }
            }
        } finally {
            buf.release();
        }
        h.succeed();
    }

    private record Grid(int x,int z) {}

    private static Map<Grid,EchoFront.Cell> field(GameTestHelper h,EchoNetwork.Frame frame,double x,double z) {
        int step=EchoFront.STEP, radius=EchoFront.RADIUS;
        int ox=(int)Math.floor(x/step), oz=(int)Math.floor(z/step);
        int wave=EchoPattern.wave(frame.tick());
        Map<Grid,EchoFront.Cell> field=new HashMap<>();
        for (int ix=ox-radius;ix<=ox+radius;ix++) for (int iz=oz-radius;iz<=oz+radius;iz++) {
            var cell=frame.front().cell(ix,iz,wave);
            h.assertTrue(Math.floorDiv(cell.x(),step)==ix && Math.floorDiv(cell.z(),step)==iz,
                    "World-space echo escaped its source cell");
            h.assertTrue(Double.isFinite(cell.angle()) && cell.delay()>=0 && cell.delay()<21
                    && cell.variant()>=0 && cell.variant()<64,"Invalid angle, delay or variant");
            field.put(new Grid(ix,iz),cell);
        }
        return field;
    }

    @GameTest(template="arena")
    public static void echoFrontSharedCoordinates(GameTestHelper h) {
        var buf=new FriendlyByteBuf(Unpooled.buffer(64,128));
        var palette=new HashSet<Integer>();
        try {
            for (EchoPattern king:EchoPattern.values()) for (int phase=2;phase<=3;phase++) {
                var front=new EchoFront(new Vec3(-25.625,202.125,-880.9375),-147.125f,phase==3);
                palette.add(front.tint(king));
                for (int wave=0;wave<2;wave++) {
                    int first=wave==0?0:120;
                    var a=roundTrip(h,buf,new EchoNetwork.Frame(king,first,null,false,front));
                    var b=roundTrip(h,buf,new EchoNetwork.Frame(king,first+23,AIM,true,front));
                    for (int boundary:new int[]{-29_999_680,-32,0,29_999_680}) {
                        // Opposite sides of a grid seam, including negative and world-border cells.
                        var west=field(h,a,boundary-.125,-boundary-.75);
                        var east=field(h,b,boundary+.125,-boundary-.75);
                        int shared=0;
                        for (var entry:west.entrySet()) {
                            var cell=east.get(entry.getKey());
                            if (cell==null) continue;
                            h.assertTrue(cell.equals(entry.getValue()),"Adjacent observers disagree on a shared cell");
                            var index=entry.getKey();
                            var other=front.cell(index.x(),index.z(),1-wave);
                            h.assertTrue(cell.x()==other.x() && cell.z()==other.z() && cell.angle()!=other.angle(),
                                    "Second wave moved the world grid or repeated the same bearing");
                            shared++;
                        }
                        int diameter=2*EchoFront.RADIUS+1;
                        h.assertTrue(shared==diameter*(diameter-1) && shared>0,"Missing shared world cells");
                    }
                }
            }
            h.assertTrue(palette.size()==8 && !palette.contains(0),"Every old king needs its own visible tint");
        } finally {
            buf.release();
        }
        h.succeed();
    }
}
