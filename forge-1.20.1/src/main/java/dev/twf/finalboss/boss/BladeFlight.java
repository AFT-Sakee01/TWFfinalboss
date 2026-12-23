package dev.twf.finalboss.boss;

import java.util.function.BooleanSupplier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A wing spans the castle. A released clock hand starts at its moving
 * inner end and points outwards. In both cases the last point to leave
 * the castle moves with the pivot. No chunk loads are needed. */
final class BladeFlight implements BooleanSupplier {
    private final AerialCast cast;
    private final AABB bounds;
    private final int wave,color;
    private final Vec3 pivot,axis,velocity;
    private final boolean split;
    private final double exit;
    private int age;

    private BladeFlight(AerialCast cast,int wave,int color,Vec3 pivot,Vec3 axis,Vec3 velocity) {
        this.cast=cast;
        this.wave=wave;
        this.color=color;
        this.pivot=pivot;
        this.axis=axis;
        this.velocity=velocity;
        bounds=cast.boss.arena.flight.bounds();
        split=cast.id==702;
        exit=Outbound.exit(bounds,pivot,velocity);
    }
    static void launch(AerialCast cast,int wave,int color,Vec3 pivot,Vec3 axis,Vec3 velocity) {
        var blade=new BladeFlight(cast,wave,color,pivot,axis,velocity);
        if(blade.exit>0 && Double.isFinite(blade.exit)) cast.boss.airborne.add(blade);
    }

    static void draw(Fx fx,AABB bounds,Vec3 pivot,Vec3 axis,boolean split,int color,double width) {
        double back=split?0:Outbound.exit(bounds,pivot,axis.reverse());
        double front=Outbound.exit(bounds,pivot,axis);
        if(front+back>1e-6) fx.shape(Fx.Kind.SKY_BLADE,pivot.subtract(axis.scale(back)),
                pivot.add(axis.scale(front)),color,width);
    }

    @Override public boolean getAsBoolean() {
        var boss=cast.boss;
        int tick=age++;
        double dt=Math.min(1,exit-tick);
        Vec3 from=pivot.add(velocity.scale(tick)), to=pivot.add(velocity.scale(tick+dt));
        double width=split?1.65:1.6;
        draw(boss.fx(),bounds,boss.arena.flight.clamp(to,0),axis,split,color,width);
        for(var p:boss.targets()) {
            if(cast.struck(p,wave)) continue;
            Vec3 a=boss.airborne.before(p), b=a.lerp(p.getBoundingBox().getCenter(),dt);
            if(crosses(a.subtract(from),b.subtract(to),axis,split,width))
                cast.hit(p,wave,split?22:20);
        }
        return age<exit;
    }

    // In the translating frame the blade is an axis-aligned line or ray.
    // Within the castle the far end is always on the boundary. Split a pass
    // through the root plane so the opening between the two hands stays safe.
    static boolean crosses(Vec3 a,Vec3 b,Vec3 axis,boolean split,double width) {
        double x=a.dot(axis), y=b.dot(axis);
        Vec3 p=split && x<0?a:a.subtract(axis.scale(x));
        Vec3 q=split && y<0?b:b.subtract(axis.scale(y));
        if(split && x*y<0) {
            Vec3 middle=a.lerp(b,x/(x-y));
            return AerialCast.crosses(p,middle,Vec3.ZERO,Vec3.ZERO,width)
                    || AerialCast.crosses(middle,q,Vec3.ZERO,Vec3.ZERO,width);
        }
        return AerialCast.crosses(p,q,Vec3.ZERO,Vec3.ZERO,width);
    }
}
