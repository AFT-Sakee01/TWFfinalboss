package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Flight is authoritative. A shot reads its socket after the mount has moved for the tick. */
final class KnightOrbit {
    private KnightOrbit() {}
    static int direction(int move) {
        return switch(move) {
            case 7,14,304 -> 1;
            case 107,302,305 -> -1;
            default -> 0;
        };
    }
    static int period(int move,int radius) {
        return switch(move) {
            case 7,107 -> 56;
            case 14 -> PatternGeometry.clockEnd(radius);
            case 302 -> 75;
            case 304 -> 62;
            case 305 -> Math.min(90,61+3*radius);
            default -> throw new IllegalArgumentException("Grounded move "+move);
        };
    }
    static Vec3 offset(int move,int r,double tick) {
        double u=2*PI*tick/period(move,r);
        // Two outward surges along the walls. Stay inside the satellite parapets on diagonals.
        double a=direction(move)*(u-.20*sin(2*u))-PI*.5;
        // The bell tower starts at ±17.5. Allow for the mount's 1.025-block half width.
        double radius=radius(r,a);
        double height=(move==14?12.5:9.6)+3.15*cos(u*2+.45)+1.32*sin(3*u);
        return new Vec3(cos(a)*radius,height,sin(a)*radius);
    }
    static double radius(int r,double a) {
        // The full roof reaches 24 along the walls but its four corners contain towers.
        // Cut inside their masonry on the diagonals instead of orbiting through a spire.
        double diagonal=r>=16?16.35:r+.86;
        return sqrt(2)*diagonal+1.45*(1+cos(4*a))*.5;
    }
    static Vec3 path(ApocalypseKnight k,int move,double tick) {
        Vec3 p=offset(move,k.radius(),tick);
        return switch(k.orbitQuarter & 3) {
            case 1 -> new Vec3(-p.z,p.y,p.x);
            case 2 -> new Vec3(-p.x,p.y,-p.z);
            case 3 -> new Vec3(p.z,p.y,-p.x);
            default -> p;
        };
    }
    static Vec3 heading(ApocalypseKnight k,int move,double t) {
        return path(k,move,t+.5).subtract(path(k,move,t-.5))
                .multiply(1,0,1).normalize().subtract(path(k,move,t).scale(.009));
    }
    static boolean fly(ApocalypseKnight k,int move,int t) {
        if(direction(move)==0) return false;
        Vec3 feet=k.center().add(path(k,move,t));
        k.pose(feet,feet.add(heading(k,move,t)),true);
        return true;
    }
}
