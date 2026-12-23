package dev.twf.finalboss.boss;

import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

/** One door choice per heading. The rack remains a projection until the actual release. */
final class CastleGate {
    private static final int GOLD=0xffc641, PALE=0xffee9a, MINT=0x66ffcf;
    private final ApocalypseKnight boss;
    private final boolean second, cross, teaching;
    private final int release, key;
    private final Vec3[] seals=new Vec3[2];
    private final double[] lanes;
    private int age, opened=-1;
    private double passage=Double.NaN;

    CastleGate(ApocalypseKnight boss,int pass,boolean cross,int release,double[] front,double[] staggered) {
        this.boss=boss;
        this.second=pass!=0;
        this.cross=cross;
        this.release=release;
        key=60+pass*2;
        teaching=!cross && !boss.arena.gateSeen && (boss.range==null || boss.demo());
        if (!cross) boss.arena.gateSeen=true;
        ServerPlayer focus=boss.focus();
        Vec3 feet=boss.clamp(focus.position(),0);
        Vec3 offset=feet.subtract(boss.center());
        double axis=second?offset.z:offset.x;
        // The back row is solid at every ORIGINAL front gap. A basic wall is solid
        // halfway BETWEEN adjacent gaps. Pick two neighbouring, reachable cuts.
        double[] candidates=cross || teaching?front:staggered;
        int i=0;
        while(i+2<candidates.length && Math.abs(candidates[i+2]-axis)<Math.abs(candidates[i]-axis)) i++;
        lanes=new double[]{candidates[i],candidates[i+1]};
        if(teaching) {
            passage=Math.abs(lanes[0]-axis)<=Math.abs(lanes[1]-axis)?lanes[0]:lanes[1];
            opened=PatternGeometry.WALL_FORM+3;
            return;
        }
        // Aim into the deck near a parapet. Keep both sigils within sword range.
        Vec3 forward=second?new Vec3(1,0,0):new Vec3(0,0,-1);
        Vec3 side=second?new Vec3(0,0,1):new Vec3(1,0,0);
        for(int turn=0;turn<8;turn++) {
            Vec3 facing=forward.yRot((float)(turn*Math.PI/4));
            Vec3 across=side.yRot((float)(turn*Math.PI/4));
            if(across.dot(side)<0) across=across.reverse();
            Vec3 p=feet.add(facing.scale(1.7));
            Vec3 left=p.subtract(across.scale(1.12)), right=p.add(across.scale(1.12));
            if(boss.arena.onDeck(left) && boss.arena.onDeck(right)) {
                seals[0]=left;
                seals[1]=right;
                return;
            }
        }
        Vec3 mid=boss.arena.nearestDeck(boss.clamp(feet,1.5),1.35);
        seals[0]=mid.subtract(side);
        seals[1]=mid.add(side);
    }

    private Vec3 rack(double lane) {
        return boss.center().add(second?boss.radius():lane,0,second?lane:-boss.radius());
    }

    void strike(ServerPlayer player,int id) {
        int index=id-key;
        if(index<0 || index>=2 || opened>=0 || age>=release || boss.siteOf(player)!=0) return;
        opened=age+1;
        passage=lanes[index];
        boss.fx().burst(seals[index].add(0,1,0),MINT);
        boss.sound(seals[index],SoundEvents.AMETHYST_BLOCK_CHIME,1.4f);
        boss.hint(cross?"§b后排已开 · 沿同一列穿过":"§b门纹已亮 · 额外通道打开");
    }

    boolean extra(double axis) { return !teaching && Math.abs(axis-passage)<=2; }

    void step(int age) {
        this.age=age;
        if(age>release) return;
        // A spectator cannot hit sigils. In the target showcase, let one dummy
        // shoot alternating seals so observers see the choice and the resulting cut.
        if(boss.showing() && opened<0) {
            int choice=second?1:0;
            if(age==release-22)
                boss.fx().cue(Fx.Cue.ARC,boss.focus().getEyePosition(),seals[choice].add(0,.95,0),PALE,6);
            if(age==release-16) strike(boss.focus(),key+choice);
        }
        if(opened>=0) {
            if((age&1)==0 || age==opened)
                reveal(boss.fx(),rack(passage),second,age-opened,release-age);
            return;
        }
        if(age==release) return;
        if(age==0) boss.hint(cross?"§e敲一块门纹 · 对齐前后两排":"§e敲一块门纹 · 多开一道门");
        for(int i=0;i<2;i++) {
            boss.target(key+i,seals[i],GOLD,i==0?"门纹 Ⅰ":"门纹 Ⅱ");
            if((age&1)!=0) continue;
            Vec3 end=rack(lanes[i]).add(0,1.2,0);
            Vec3 from=seals[i].add(0,.96,0);
            boss.fx().line(from,end,GOLD,.038);
            boss.fx().dot(from.lerp(end,age%12/12.),.14,PALE);
            boss.fx().ring(seals[i].add(0,.07,0),.69,GOLD);
        }
    }

    // Four door tiles dissolve from the central join, just like the entrance.
    static void reveal(Fx fx,Vec3 base,boolean second,int elapsed,int remaining) {
        Vec3 axis=second?new Vec3(0,0,1):new Vec3(1,0,0);
        for(int side:new int[]{-1,1}) {
            Vec3 post=base.add(axis.scale(2*side));
            fx.line(post,post.add(0,2.65,0),GOLD,.14);
            fx.line(post.add(0,2.65,0),base.add(0,3.1,0),PALE,.09);
            for(int i=0;i<2;i++) {
                Vec3 p=base.add(axis.scale(side*(i+.5)));
                if(elapsed<2+4*i && remaining>1)
                    fx.line(p.add(0,.22,0),p.add(0,2.44,0),GOLD,.59);
                else if(elapsed<5+4*i || remaining==1)
                    fx.dot(p.add(0,1.2,0),.28,MINT);
            }
        }
    }

    // A live mutable preview cannot also be an immutable flying projectile.
    // Freeze identical spans for the renderer, tower overrun and player collision.
    void span(double left,double right,int color,int form,Set<UUID> hits) {
        if(!teaching && Double.isFinite(passage)) {
            emit(left,Math.min(right,passage-2),color,form,hits);
            emit(Math.max(left,passage+2),right,color,form,hits);
        } else emit(left,right,color,form,hits);
    }
    private void emit(double left,double right,int color,int form,Set<UUID> hits) {
        if(right<=left) return;
        Vec3 a=rack(left), b=rack(right);
        if(age==release)
            boss.spears.fire(new Fx.Path(Fx.Cue.VOLLEY,a,b,color,cross?SpearFlight.CROSS:SpearFlight.OPENING),hits);
        else if(age>=form && (age-form)%2==0)
            boss.fx().shape(Fx.Kind.SPEARS,a.add(0,SpearFlight.LIFT,0),b.add(0,SpearFlight.LIFT,0),color,
                    .06+.94*(age-form)/(release-form));
    }
}
