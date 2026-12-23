package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** World coordinates, with the same cell positions and launch times for every observer. */
record EchoFront(Vec3 muzzle,float yaw,boolean finalPhase) {
    static final int STEP=32;
    static final int RADIUS=5;
    record Cell(int x,int z,double angle,double delay,int variant) {}

    // Stagger the rows by the flight distance from the castle. Even at extreme coordinates
    // the wrapped delay stays shorter than the secondary wave's windup.
    Cell cell(int ix,int iz,int wave) {
        long h=(ix*73856093L ^ iz*19349663L ^ (long)floor(muzzle.x)*127 ^ (long)floor(muzzle.z)*577);
        h=(h^(h>>>17))*0x94d049bb133111ebL;
        h=h^(h>>>32);
        int x=ix*STEP+5+(int)(h&63)*22/64, z=iz*STEP+5+(int)((h>>>6)&63)*22/64;
        double dx=x-muzzle.x, dz=z-muzzle.z;
        double dist=hypot(dx,dz);
        double angle=atan2(dz,dx)+wave*.72+.29*sin(toRadians(yaw)+ix+iz);
        double delay=(dist*.18+((h>>>12)&7))%21;
        return new Cell(x,z,angle,delay,(int)((h>>>16)&63));
    }

    int tint(EchoPattern pattern) {
        return switch(pattern) {
            case NAGA -> 0x42ed94;
            case LICH -> 0xb476ff;
            case MINO -> 0xff4a2c;
            case HYDRA -> 0xff7529;
            case PHANTOM -> 0xf6c46a;
            case GHAST -> 0xff4699;
            case YETI -> 0x75c2ff;
            case QUEEN -> 0x50f7ff;
        };
    }
}
