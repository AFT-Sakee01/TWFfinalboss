package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

/** Patterns shared by hit tests and the local reconstruction of secondary shots. */
final class Barrage {
    private Barrage() {}
    record Moon(Vec3 origin,Vec3 muzzle,double lane,int left,int right) {
        static final int LEAD=28, TINT=0x8aeaff;
        static final double SPEED=1.6, WIDTH=2.3, PITCH=8.4;
        static int flight(int radius) { return (int)Math.ceil((2*radius+2)/SPEED); }
        static int sides(double side) { return (int)Math.floor((side+.5)/PITCH); }
        void show(Fx fx,int age) {
            if(left+right!=0) fx.shape(Fx.Kind.SALVO,origin,muzzle,(left<<8)|right,age);
        }
        boolean covers(double side) {
            double d=side-lane;
            return d>=-left*PITCH-WIDTH && d<=right*PITCH+WIDTH && Math.abs(Math.IEEEremainder(d,PITCH))<=WIDTH;
        }
    }

    static final int ECHO_DELAY=8;
    static int shardCount(int r) { return r>=19?24:r>=13?16:12; }
    static double shardAngle(int lanes,int i,boolean echo) {
        return (i+(echo?.5:0))*Math.PI*2/lanes;
    }
    static int shardLife(int r) { return (int)Math.ceil(Math.sqrt(2)*(2*r+1)/RangedCast.SHARD_SPEED); }
    static final int PRIMARY=1, SECONDARY=2;
    static int tint(int mode) { return mode==SECONDARY?0xc798ff:0xffc553; }
}
