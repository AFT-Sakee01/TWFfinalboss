package dev.twf.finalboss.boss;

import java.util.ArrayList;
import java.util.List;

/** Geometry in blocks east/south of a single player's lock. Telegraphs and collision share these shapes. */
enum EchoPattern {
    NAGA("naga", "娜迦", "流鳞折返", 16, true),
    LICH("lich", "巫妖", "三镜迷星", 18, false),
    MINO("minoshroom", "米诺菇", "赤斧裂地", 18, true),
    HYDRA("hydra", "九头蛇", "三焰焚林", 16, false),
    PHANTOM("knight_phantom", "幻影骑士", "六斧穿垣", 16, false),
    GHAST("ur_ghast", "暮色恶魂", "焰心泪雨", 18, true),
    YETI("alpha_yeti", "雪怪首领", "雪崩冰锥", 16, true),
    QUEEN("snow_queen", "冰雪女王", "冰冠寒息", 18, false);

    final String trophy, king, name;
    final int damage;
    final boolean tracks;

    EchoPattern(String slug, String king, String name, int damage, boolean tracks) {
        this.trophy = slug + "_trophy";
        this.king = king;
        this.name = name;
        this.damage = damage;
        this.tracks = tracks;
    }

    static final int END = 178;
    static int wave(int tick) { return tick < 120 ? 0 : 1; }
    static int impact(int wave) { return wave == 0 ? 100 : 160; }
    int lock(int wave) {
        if (!tracks || this == MINO && wave == 1) return 0;
        return wave == 0 ? 60 : 127;
    }

    sealed interface Shape {
        boolean contains(double x, double z);
    }

    /** Swept attacks cover the entire distance travelled during one server tick. */
    record Lane(double x, double z, double toX, double toZ, double r) implements Shape {
        @Override public boolean contains(double px, double pz) {
            double dx = toX - x, dz = toZ - z, len2 = dx * dx + dz * dz;
            double u = len2 == 0 ? 0 : Math.min(1, Math.max(0, ((px-x)*dx + (pz-z)*dz)/len2));
            return Math.hypot(px-x-u*dx, pz-z-u*dz) <= r + .3;
        }
    }

    record Ring(double inner, double outer) implements Shape {
        @Override public boolean contains(double x, double z) {
            double r = Math.hypot(x, z);
            return r >= inner - .3 && r <= outer + .3;
        }
    }

    // Three 24 degree cones. Their shared ignition point is eight blocks north.
    record Fan(int angle) implements Shape {
        @Override public boolean contains(double x, double z) {
            double a = Math.toRadians(angle);
            double d = x * Math.sin(a) + (z+8)*Math.cos(a);
            double offset = Math.abs(x*Math.cos(a) - (z+8)*Math.sin(a));
            return Math.hypot(x,z+8) <= 18.3 && d >= -.3 && offset <= d*Math.tan(Math.toRadians(12))+.31;
        }
    }

    static final int[] LANES = {-6, -3, 0, 2, 7, 9};
    static double bend(double distance) { return -1.6 * Math.sin(distance * Math.PI / 9); }
    private static Lane strip(boolean swap, double a, double b, double c, double d, double r) {
        return swap ? new Lane(b,a,d,c,r) : new Lane(a,b,c,d,r);
    }

    static final int TRAVEL=9;
    /** Negative age requests the entire pending path. 0..17 requests the live hitboxes only. */
    List<Shape> shapes(int wave, int age) {
        var list = new ArrayList<Shape>();
        if (age >= 18) return list;
        boolean turn = wave == 1, warn = age < 0;
        int step=age*2;
        double start = warn ? -9 : step - 9, end = warn ? 9 : start + 2;
        // Sample two adjacent path sections per tick. Do not shorten the lock or stationary hazards.
        if (age>=TRAVEL && (this==NAGA || this==LICH || this==PHANTOM || this==MINO && turn)) return list;
        switch (this) {
            case NAGA -> {
                // Combine the two sweeps, retaining the widest radius at each bend.
                double dir = turn ? -1 : 1;
                for (int i = 0; i < (warn ? 12 : 8); i++) {
                    int s = warn ? i : step + 1 - i;
                    if (s < 0 || s >= 12) continue;
                    double x = s * 1.5 - 9, next = x + 1.5;
                    list.add(new Lane(dir*x, bend(x), dir*next, bend(next), warn ? 1.15 : 1.15 - Math.max(0,i-1)*.06));
                }
            }
            case LICH -> list.add(strip(turn, start, 0, end, 0, 1));
            case MINO -> {
                if (!turn && age < 8) list.add(new Ring(0, 3.5));
                if (turn) list.add(new Ring(warn ? 3 : 3+step*.75, warn ? 17.6 : 5.60+step*.75));
            }
            case HYDRA -> {
                for (int d = -44; d <= 44; d += 44) list.add(new Fan(d-22*wave));
            }
            case PHANTOM -> {
                int dir = 1;
                for (int off : LANES) {
                    list.add(strip(turn, dir*start, off, dir*end, off, .64));
                    dir = -dir;
                }
            }
            case GHAST -> {
                if (age < 8) list.add(new Ring(0, 2.4));
                for (int i = 0; i < 8; i++) {
                    int elapsed = age - (2 + i%3);
                    if (i%4 == (turn ? 3 : 1) || !warn && (elapsed < 0 || elapsed >= 5)) continue;
                    double a = i * Math.PI/4, x = 4.5*Math.cos(a), z = 4.5*Math.sin(a);
                    list.add(new Lane(x,z,x,z,.98));
                }
            }
            case YETI -> {
                if (age < 4) for (int i=-2; i<=2; i++)
                    list.add(strip(turn, i*4.55, 0, i*4.55, 0, 2.2));
            }
            case QUEEN -> {
                if (step >= 15) break;
                double gap = turn ? 3.6 : -3.6;
                // Cover both 1.2-block strips, clipping the last tick to the original footprint.
                for (int j=warn ? 0 : step; j<(warn ? 15 : Math.min(15,step+2)); j++) {
                    double front = -8.4+1.2*j;
                    list.add(strip(turn, -9,front,gap-1.96,front,.6));
                    list.add(strip(turn, gap+1.96,front,9,front,.6));
                }
            }
        }
        return list;
    }
}
