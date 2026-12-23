package dev.twf.finalboss.boss;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

/** Celestial energy changes the attack itself, as well as the mantle, corona and weapon. */
final class Celestial {
    static final int SUN=1, MOON=2, STARS=3;

    static int aspect(int id,int tick) {
        return switch(id) {
            case 1,4,5,8,10,11,101,104,303,304,601,606,609,610,711 -> SUN;
            case 604 -> tick<=44?SUN:MOON;
            case 704 -> tick<=60?MOON:SUN;
            case 108 -> tick<PatternGeometry.MOON_RISE?SUN:MOON;
            case 2,3,6,9,12,15,16,17,301,602,702,706,709,712 -> MOON;
            case 7,13,14,18,107,302,305,306,603,607,608,701,703,707,708,710 -> STARS;
            default -> 0;
        };
    }
    static String title(int aspect) {
        return switch(aspect) {case SUN -> "日冕"; case MOON -> "月蚀"; default -> "星辰";};
    }
    static void announce(ApocalypseKnight k,int aspect) {
        if (aspect==0) return;
        k.sound(k.center(), switch(aspect) {
            case SUN -> SoundEvents.BEACON_ACTIVATE;
            case MOON -> SoundEvents.AMETHYST_BLOCK_CHIME;
            default -> SoundEvents.END_PORTAL_FRAME_FILL;
        },aspect==SUN?.88f:aspect==MOON?1.22f:1.55f);
    }
    static void flare(Fx fx,Vec3 top,Vec3 feet,boolean sun) {
        int color=sun?0xffcf76:0x7ceaff;
        fx.line(top,feet,color,.30);
        fx.line(top,feet,0xecf7ff,.09);
        fx.burst(feet,color);
    }
    static void star(Fx fx,Vec3 c,double r,int color) {
        for(int i=0;i<4;i++) {
            double a=i*Math.PI/2;
            fx.line(c,c.add(Math.cos(a)*r,Math.sin(a)*r,0),color,.094);
            fx.line(c,c.add(0,Math.sin(a)*r,Math.cos(a)*r),color,.094);
        }
    }
}
