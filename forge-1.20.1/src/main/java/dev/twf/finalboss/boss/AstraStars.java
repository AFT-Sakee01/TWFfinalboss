package dev.twf.finalboss.boss;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** One zenith emblem with opposing captions. The existing finale clock animates every star. */
final class AstraStars {
    private static final String CAPTION="GPT6.3-Astra";
    // 巨献 uses a finer grid than the Latin caption to keep the strokes separate.
    private static final String[] CREDIT={
        "............."+"...#.....#...",
        ".###########."+"...#.....#.#.",
        ".#..........."+"#######..#..#",
        ".#..........."+"...#.....#...",
        ".##########.."+"#######.#####",
        ".#........#.."+"#.....#..#...",
        ".#........#.."+"#.#.#.#..#...",
        ".#........#.."+"#..#..#..#...",
        ".##########.."+"#.###.#..#...",
        ".#..........."+"#..#..#.#.#..",
        ".#..........."+"#.###.#.#.#..",
        ".###########."+"#..#..##...#.",
        ".#..........."+"#..#.##....#."
    };
    private record Star(Vec3 position,int arm,int index,boolean bright) {
        Star(double x,double y,int arm,int index,boolean bright) {
            this(new Vec3(-x*SIZE,74,y*SIZE),arm,index,bright);
        }
    }
    private static final double SIZE=1.73;
    private static final List<Star> STARS=build();

    private static List<Star> build() {
        List<Star> stars=new ArrayList<>();
        // Six equal lobes. Each tangent bends into a side of the central hexagon.
        for(int i=0;i<6;i++) {
            double a=PI*i/3;
            for(int k=0;k<=30;k++) {
                double arc=PI+k*toRadians(167)/30;
                knot(stars,i,a,1.25+5.25*cos(arc),-5.94+5.25*sin(arc),30-k);
            }
            for(int k=1;k<=12;k++) knot(stars,i,a,-4,-5.94+5.94*k/12,30+k);
            for(int k=1;k<=9;k++) knot(stars,i,a,-4+.4*k,.4*k/sqrt(3),42+k);
        }
        int firstLetter=stars.size();
        double dx=.56;
        for(int i=0;i<CAPTION.length();i++) {
            int[] rows=glyph(CAPTION.charAt(i));
            for(int y=0;y<rows.length;y++) for(int x=0;x<5;x++) {
                if((rows[y] & (16>>x))!=0)
                    stars.add(new Star((i*6+x-(CAPTION.length()*3-1))*dx-6.1,13.88+y*dx,-1,i,false));
            }
        }
        for(int y=0;y<CREDIT.length;y++) for(int x=0;x<CREDIT[y].length();x++) {
            if(CREDIT[y].charAt(x)=='#') stars.add(new Star(16.05+x*.38+(x>=13?.68:0),
                    13.3+y*.38,-2,12+x/13,false));
        }
        // Rotate only the two parts of the credit by 180 degrees, without mirroring glyphs.
        int end=stars.size();
        for(int i=firstLetter;i<end;i++) {
            Star s=stars.get(i);
            stars.add(new Star(s.position.multiply(-1,1,-1),s.arm,s.index,s.bright));
        }
        return List.copyOf(stars);
    }

    private static void knot(List<Star> stars,int arm,double angle,double x,double y,int index) {
        stars.add(new Star(x*cos(angle)-y*sin(angle),x*sin(angle)+y*cos(angle),
                arm,index,index%15==0 || index==42));
    }
    private static int[] glyph(char c) {
        return switch(c) {
            case 'G' -> new int[]{14,17,16,23,17,17,14};
            case 'P' -> new int[]{30,17,17,30,16,16,16};
            case 'T' -> new int[]{31,4,4,4,4,4,4};
            case '6' -> new int[]{14,16,16,30,17,17,14};
            case '.' -> new int[]{0,0,0,0,0,0,4};
            case '3' -> new int[]{30,1,1,14,1,1,30};
            case '-' -> new int[]{0,0,0,14,0,0,0};
            case 'A' -> new int[]{14,17,17,31,17,17,17};
            case 's' -> new int[]{0,0,15,16,14,1,30};
            case 't' -> new int[]{8,8,30,8,8,9,6};
            case 'r' -> new int[]{0,0,22,25,16,16,16};
            case 'a' -> new int[]{0,0,14,1,15,17,15};
            default -> throw new IllegalArgumentException("Unmapped star glyph "+c);
        };
    }

    static void draw(Radiance g,double tick,double opacity,org.joml.Matrix4f projection) {
        if(g.look.y<.15 || tick<0 || tick>=LastJudgment.DURATION) return;
        double fade=opacity*min(1,(LastJudgment.DURATION-tick)/14);
        double px=abs(projection.m00()),py=abs(projection.m11());
        for(Star s:STARS) {
            Vec3 p=s.position;
            double d=p.dot(g.look);
            if(d<=0 || abs(p.dot(g.left))*px>d+3 || abs(p.dot(g.up))*py>d+3) continue;
            boolean text=s.arm<0;
            double appear=min(1,max(0,(tick-(text?12+s.index*.62:s.index*.21))/7));
            if(appear<=0) continue;
            double wave=sin(tick*.15-s.index*.24+s.arm*1.047);
            double power=fade*appear*(.89+.11*wave);
            int ink=text?0xffce78:s.arm%2==0?0x58eaff:0xb195ff;
            double radius=SIZE*(s.arm==-2?.37:text?.53:.49);
            g.disc(p,radius,ink,power);
            if(s.bright) g.star(p,SIZE*(.74+.14*wave),ink,power*.95);
            else g.disc(p,radius*.60,0xf6faff,power*.82);
        }
    }
}
