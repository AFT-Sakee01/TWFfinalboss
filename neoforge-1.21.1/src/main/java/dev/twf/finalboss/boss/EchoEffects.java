package dev.twf.finalboss.boss;

import java.util.List;
import net.minecraft.world.phys.Vec3;

/** Personal effects. A socket (nearby) or its projected rift (distant) feeds each volley. */
final class EchoEffects {
    private static final int GOLD=0xFFCF53, RED=0xFF553F, ICE=0x7EE5FF, VIOLET=0xCB82FF, GREEN=0x6EFF9D;

    static int color(EchoPattern pattern) {
        return switch (pattern) {
            case YETI, QUEEN -> ICE;
            case HYDRA, MINO -> RED;
            case GHAST, LICH -> VIOLET;
            case PHANTOM, NAGA -> GOLD;
        };
    }

    private static Vec3 radial(Vec3 origin,double degrees,double r) {
        double a = Math.toRadians(degrees);
        return origin.add(Math.sin(a)*r,0,Math.cos(a)*r);
    }

    private static Vec3 axis(Vec3 c,boolean swap,double x,double z) {
        return swap ? c.add(z,0,x) : c.add(x,0,z);
    }

    static Vec3 crown(EchoPattern pattern, Vec3 c, boolean turn) {
        return switch (pattern) {
            case NAGA -> c.add(turn?9:-9,.55,0);
            case HYDRA -> c.add(0,.55,-8);
            case QUEEN -> axis(c,turn,0,-9).add(0,3.7,0);
            case LICH -> axis(c,turn,0,-3).add(0,3.7,0);
            case YETI -> c.add(0,7.5,0);
            default -> c.add(0,4.2,0);
        };
    }

    private static Vec3 frost(EchoPattern.Lane lane,Vec3 c) {
        return c.add((lane.x()+lane.toX())*.5,.64,(lane.z()+lane.toZ())*.5);
    }

    /** The first twelve ticks feed a shared origin. The next twelve split to individual emitters. */
    static void fire(Fx fx, EchoPattern pattern, int wave, int age, Vec3 source, Vec3 c,
                     List<EchoPattern.Shape> shapes) {
        boolean turn=wave==1;
        Vec3 hub=crown(pattern,c,turn);
        if (age==-24) {
            fx.cue(Fx.Cue.ARC,source,hub,color(pattern),12);
            return;
        }
        if (age<0 && age!=-12) return;
        switch (pattern) {
            case NAGA -> {
                if (age==-12) fx.cue(Fx.Cue.RIFT,source,hub,GOLD,15);
                // Trace one pair of curved segments per tick until the head clears the lane.
                if (age>=0 && age<6) {
                    double x=3.*age-9, next=x+3, dir=turn?-1:1;
                    fx.cue(Fx.Cue.BOLT,c.add(dir*x,.55,EchoPattern.bend(x)),
                            c.add(dir*next,.55,EchoPattern.bend(next)),GOLD,1);
                }
            }
            case LICH -> {
                if (age>0) return;
                for (int lane=-1;lane<=1;lane++) {
                    double x=lane==0 ? -9:9;
                    Vec3 a=axis(c,turn,x,lane*3.5).add(0,.86,0);
                    Vec3 b=axis(c,turn,-x,lane*3.5).add(0,.86,0);
                    fx.cue(age<0?Fx.Cue.BOLT:Fx.Cue.SHIELD,age<0?hub:a,age<0?a:b,lane==0?GOLD:VIOLET,age<0?12:EchoPattern.TRAVEL);
                }
            }
            case MINO -> {
                Vec3 ground=c.add(0,.18,0);
                if (age==-12) fx.cue(Fx.Cue.BOLT,hub,ground,RED,12);
                if (age==0) {
                    fx.crash(hub,c,GOLD,26);
                    if (turn) for (int i=0;i<360;i+=90)
                        fx.cue(Fx.Cue.WAVE,radial(ground,i,3),radial(ground,i,16.5),RED,EchoPattern.TRAVEL);
                }
            }
            case HYDRA -> {
                if (age==-12) fx.cue(Fx.Cue.RIFT,source,hub,RED,18);
                if (age>=0 && age%6==0) for (var shape:shapes) {
                    var fan=(EchoPattern.Fan)shape;
                    fx.cue(Fx.Cue.BOLT,hub,radial(hub,fan.angle(),18),GOLD,6);
                }
            }
            case PHANTOM -> {
                // At age 0 shapes contain just one swept tick. Use the complete locked lanes.
                if (age>0) return;
                for (var shape:pattern.shapes(wave,-1)) {
                    var lane=(EchoPattern.Lane)shape;
                    Vec3 a=c.add(lane.x(),.62,lane.z()), b=c.add(lane.toX(),.62,lane.toZ());
                    fx.cue(Fx.Cue.BOLT,age<0?hub:a,age<0?a:b,GOLD,age<0?12:EchoPattern.TRAVEL);
                }
            }
            case GHAST -> {
                Vec3 ground=c.add(0,.28,0);
                if (age==-12) fx.cue(Fx.Cue.BOLT,hub,ground,RED,12);
                if (age!=0) return;
                fx.crash(hub,c,VIOLET,21);
                // Burst at the centre first. Only send a tear on its first live tick.
                for (int delay=2;delay<=4;delay++) {
                    var prev=pattern.shapes(wave,delay-1);
                    for (var part:pattern.shapes(wave,delay))
                        if (part instanceof EchoPattern.Lane lane && !prev.contains(lane))
                            fx.cue(Fx.Cue.ARC,ground,ground.add(lane.x(),0,lane.z()),VIOLET,delay);
                }
            }
            case YETI -> {
                if (age>0) return;
                for (var shape:shapes) {
                    var lane=(EchoPattern.Lane)shape;
                    Vec3 ground=c.add(lane.x(),.12,lane.z());
                    if (age<0) fx.cue(Fx.Cue.ARC,hub,ground,ICE,12);
                    else fx.crash(hub,ground.add(0,-.12,0),ICE,14);
                }
            }
            case QUEEN -> {
                if (age>0) return;
                Vec3 delta=axis(Vec3.ZERO,turn,0,18);
                for (int i=0;i<2;i++) {
                    Vec3 edge=frost((EchoPattern.Lane)shapes.get(i),c).subtract(delta.scale(1./30));
                    if (age<0) fx.cue(Fx.Cue.BOLT,hub,edge,ICE,12);
                    else fx.cue(Fx.Cue.WAVE,edge,edge.add(delta),ICE,8);
                }
            }
        }
    }

    // Send a personal, locked emitter. The client rebuilds the same analytic field as the hit test.
    static void show(Fx fx,EchoPattern pattern,int t,Vec3 c,Vec3 shelter) {
        if (shelter!=null) fx.shape(Fx.Kind.SIGIL,shelter,null,GREEN,1.05);
        int wave=EchoPattern.wave(t);
        if (t>=wave*120+4 && t<EchoPattern.impact(wave)+18)
            fx.shape(Fx.Kind.ECHO,c,null,pattern.ordinal(),t);
    }
}
