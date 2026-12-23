package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.UUID;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public final class StrawManMotionTests {
    private static final TicketType<BlockPos> TRACKING=TicketType.create("knight_test_roof",
            java.util.Comparator.comparingLong(BlockPos::asLong),1250);
    // The synthetic roof extends past the structure. Unlike TowerArena.onCastle(), its
    // constructor doesn't request ticking chunks. Give the server time to register them
    // before running thousands of manual cast ticks in one world tick.
    static void onLoadedRoof(GameTestHelper h,Runnable exercise) {
        var source=h.getLevel().getChunkSource();
        var center=h.absolutePos(new BlockPos(12,0,12));
        var chunk=new ChunkPos(center);
        source.addRegionTicket(TRACKING,chunk,4,center);
        for(int dx=-2;dx<=2;dx++) for(int dz=-2;dz<=2;dz++)
            h.getLevel().getChunk(chunk.x+dx,chunk.z+dz);
        h.startSequence().thenWaitUntil(()->{
            for(int dx=-2;dx<=2;dx++) for(int dz=-2;dz<=2;dz++) {
                var tile=center.offset(16*dx,0,16*dz);
                var at=new ChunkPos(tile);
                h.assertTrue(h.getLevel().areEntitiesLoaded(at.toLong()) && h.getLevel().isPositionEntityTicking(tile),
                        "Waiting for simulated rooftop chunk "+at+" around "+chunk);
            }
        }).thenExecute(()->{
            try { exercise.run(); }
            finally { source.removeRegionTicket(TRACKING,chunk,4,center); }
        });
    }

    @GameTest(template="arena",batch="straw_motion",timeoutTicks=1200)
    public static void strawMotionAndLocks(GameTestHelper h) {
        onLoadedRoof(h,()->motion(h));
    }
    private static void motion(GameTestHelper h) {
        var level=h.getLevel();
        Vec3 c=h.absoluteVec(new Vec3(12.5,83,12.5));
        var host=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"StrawTracker"));
        host.setPos(c);
        host.setOnGround(true);
        var k=KnightRegistry.KNIGHT.get().create(level);
        k.prepare(new TowerArena(level,c,10,true),0);
        k.range=new RangeSession(k,host);
        k.countdown=0;
        var wall=new ArrayList<BlockPos>();
        try {
            h.assertTrue(k.join(host) && k.range.show(host,1)==1,"Could not open movement rehearsal");
            // A solid divider directly across all four opening routes. Keep it inside the
            // footprint of the test and remove only the temporary blocks placed here.
            var middle=BlockPos.containing(c);
            for(int z=-10;z<=10;z++) {
                BlockPos pos=middle.offset(0,1,z);
                h.assertTrue(level.isEmptyBlock(pos) && level.setBlock(pos,Blocks.STONE.defaultBlockState(),2),
                        "Cannot install route obstacle at "+pos);
                wall.add(pos);
            }
            var program=k.range.program;
            var actors=program.targets();
            Vec3[] prior=actors.stream().map(p->p.position()).toArray(Vec3[]::new);
            double[] distance=new double[4];
            var bodies=new StrawMan[4];
            for(int tick=0;tick<=180;tick++) {
                // Drive movement in isolation so no attack is able to extend a lock.
                k.tickCount++;
                program.tick();
                if(tick==0) {
                    var found=level.getEntitiesOfClass(StrawMan.class,new AABB(c,c).inflate(12),b->b.belongsTo(k));
                    h.assertTrue(found.size()==4 && actors.size()==4,"Expected four targets");
                    for(var body:found) {
                        int index=body.number()-1;
                        h.assertTrue(index>=0 && index<4 && bodies[index]==null,"Duplicate coat number");
                        bodies[index]=body;
                    }
                    program.mark(actors.get(0),4);
                    program.mark(actors.get(2),9);
                    program.mark(host,30);
                }
                if(tick==2) program.mark(actors.get(0),1); // A shorter overlapping lock cannot truncate the first.
                if(tick==6) program.mark(actors.get(2),0);
                int locks=(tick<4?1:0)|(tick<6?4:0);
                h.assertTrue(k.range.stats(host,false).targets()==locks, "HUD lock mismatch at "+tick);
                h.assertTrue(bodies[0].marked()==(tick<4) && bodies[2].marked()==(tick<6)
                        && !bodies[1].marked() && !bodies[3].marked(),"Incorrect independent locks at "+tick);
                for(int i=0;i<4;i++) {
                    Vec3 p=actors.get(i).position();
                    double step=p.distanceTo(prior[i]);
                    double side=(p.x-c.x)*(i%2==0?1:-1);
                    h.assertTrue(step<=.391 && side>=1.329 && k.arena.onDeck(p) && bodies[i].position().equals(p),
                            "Runner "+i+" crossed the wall or separated from its body at "+p);
                    if(tick==0) h.assertTrue(step>0 && step<.09,"Missing acceleration");
                    distance[i]+=step;
                    prior[i]=p;
                }
            }
            for(double d:distance) h.assertTrue(d>12,"Runner stayed stuck against the divider");
            program.contact(host,99);
            program.contact(actors.get(3),7);
            h.assertTrue(program.hits==1 && program.loss==7 && bodies[3].hitPulse(0)>0
                    && bodies[0].hitPulse(0)==0,"Hit was delivered to the wrong body");
            program.mark(actors.get(1),20);
            var buf=new FriendlyByteBuf(Unpooled.buffer());
            try {
                k.range.stats(host,false).write(buf);
                h.assertTrue(RangeStats.read(buf).targets()==0x82 && !buf.isReadable(),
                        "Simultaneous #2 lock and #4 hit lost in transit");
            } finally {
                buf.release();
            }
            h.assertTrue(k.range.barrage(host)==1 && !bodies[1].marked() && k.range.stats(host,false).targets()==0,
                    "A lock or hit leaked into another playlist");
            for(var body:bodies) h.assertTrue(body.isAlive(),"Playlist change replaced an actor");
        } finally {
            k.discard();
            Fx.take(host);
            for(var pos:wall) level.removeBlock(pos,false);
        }
        h.succeed();
    }
}
