package dev.twf.finalboss.boss;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Shared by the drill selector and the server's practice sessions. */
final class RangeBook {
    private RangeBook() {}

    static final String[] PAGES = {"试枪", "围塔", "天启", "远程", "回响", "协作", "破云", "终钟"};

    record Drill(int id, int page, String name, String tip) {
        int skill() { return page == 5 ? id - 400 : id; }

        Cast open(ApocalypseKnight boss,int phase,int turn) {
            int move=skill();
            if(KnightRush.skill(move)) return new KnightRush(boss,move);
            return switch(page) {
                case 6,7 -> new AerialCast(boss,move);
                case 5 -> new CoopCast(boss,move,turn);
                case 4 -> new EchoCast(boss,phase,move-200);
                case 3 -> new RangedCast(boss,move);
                default -> new PatternCast(boss,move);
            };
        }
    }

    private static final Drill DUMMY = new Drill(0, -1, "定桩练习", "自由攻击骑士，测试连招和伤害");

    static final List<Drill> ALL = List.of(
            new Drill(1, 0, "金枪铁幕", "横移进入四格宽的缺口，等枪墙穿过"),
            new Drill(4, 0, "终钟坠击", "被锁定后撤出三格，闪避成功令骑士破甲"),
            new Drill(5, 0, "拔枪横扫", "绕背或退到四格外，收枪后有 1.2 秒反击"),
            new Drill(2, 0, "踏夜奔袭", "看准蹄焰起跳，或横移进入缺口"),
            new Drill(6, 0, "铁壁反刺", "侧移骗出反刺，趁收枪反击 1.5 秒"),
            new Drill(3, 0, "回旋刃盾", "横移躲开直线，盾变绿后回程无伤"),
            new Drill(19, 0, KnightRush.title(19), "锁定后横移躲冲锋，绕过枪锋，侧闪避开最后的光波"),

            new Drill(101, 1, "十字铁幕", "主塔每向两排，先错步再转九十度"),
            new Drill(104, 1, "裂钟坠击", "被锁定后斜撤三格外破甲，避开十字光波"),
            new Drill(7, 1, "暮色钉枪", "贴边引走三枪，别折返踩到连线"),
            new Drill(11, 1, "血誓军旗", "打旗两次，或对旗、骑士累计 6 点火焰"),
            new Drill(8, 1, "黑日巡天", "每次日蚀前累计走满 2 格，可折返"),
            new Drill(9, 1, "断缰", "绕柱挂缰或对骑士打出 8 点爆炸，失败横移"),
            new Drill(12, 1, "空心钟震", "先退三格外，内震后贴近，外震结束可反击 2 秒"),
            new Drill(10, 1, "北风号角", "向北逆风走或潜行，远离边缘尖刺"),

            new Drill(18, 2, "天启·四骑同征", "侧移避冲锋，三冲后退四格，沿星刃间隙转身"),
            new Drill(107, 2, "三角雷牢", "把三个落点引成直线，或打碎扣环"),
            new Drill(108, 2, "双蚀交替", "日蚀先走 1 格，后两次各走 2 格，月蚀蹲或举盾"),
            new Drill(13, 2, "灾星回礼", "等星核飞到身前，挥击反弹"),
            new Drill(17, 2, "王令肃静", "金线连身后站定，可原地输出，结束后反击 1.6 秒"),
            new Drill(14, 2, "黄昏钟盘", "远离轴心，顺时针绕圈，停转后反击 5 秒"),
            new Drill(16, 2, "荆棘冠冕", "击碎花苞，立刻从缺口穿出去"),
            new Drill(15, 2, "旧路索命", "直跑甩开追马，脚印变红后横移避开回冲"),

            new Drill(301, 3, "弦月连斩", "侧移进相邻月刃间的空隙"),
            new Drill(302, 3, "黑羽连弩", "箭簇亮起后变向，躲开分头瞄准的齐射"),
            new Drill(303, 3, "棱镜折光", "镜晶放光后离开折线，第二拍再换位"),
            new Drill(304, 3, "铁蹄跳弹", "跳过震波，末跳走裂缝中路，落地后反击 5 秒"),
            new Drill(305, 3, "星冕轮舞", "沿花瓣缝隙绕行，见金弹反向，落地后反击 5 秒"),
            new Drill(306, 3, "丧钟霰弹", "先躲金色弹片，紫光亮起后横移避开第二圈"),

            echo(EchoPattern.NAGA, "躲开折返"),
            echo(EchoPattern.LICH, "横移躲星"),
            echo(EchoPattern.MINO, "先退再进"),
            echo(EchoPattern.HYDRA, "穿过焰隙"),
            echo(EchoPattern.PHANTOM, "穿过斧隙"),
            echo(EchoPattern.GHAST, "避开火雨"),
            echo(EchoPattern.YETI, "远离冰锥"),
            echo(EchoPattern.QUEEN, "穿冰墙缝"),

            new Drill(401, 5, "双塔开闸", "甲跳金浪或打出 8 点爆炸，乙敲亮锁。紫浪蹲"),
            new Drill(406, 5, "镜盾反刺", "甲诱刺侧移，乙打绿镜心再打白十字"),
            new Drill(409, 5, "双塔断缰", "甲绕柱或打骑士 8 点爆炸，乙穿浪隙打绿扣"),
            new Drill(411, 5, "血誓换魂", "甲打 6 点火焰或隔半秒普攻两次，乙击核两次"),
            new Drill(508, 5, "双蚀接力", "日蚀甲走 4 格乙击日核，月蚀乙走 2 格甲击月核"),
            new Drill(418, 5, "四塔同锁", "乙敲三锁。枪雨时甲举盾或击核，乙先蹲后敲钟"),

            air(601, 6, "斜飞穿过冲锋线两侧的青色空隙"),
            air(606, 6, "双矢追踪三轮，弹头转红后急转，或绕塔引它撞墙"),
            air(602, 6, "斜飞换层，同时避开光翼和交叉弹流"),
            air(607, 6, "对准倾斜星环的中心，随环移动连续穿过三次"),
            air(603, 6, "星矛从四面合围，连续三次斜穿青门"),
            air(608, 6, "先飞离雷羽标记，等雷阵锁定后变向避开放电"),
            air(609, 6, "从两道弯鞭交剪处斜飞出去，再换高度"),
            air(604, 6, "穿过旋转星带飞出金球，再沿原路折返"),
            air(610, 6, "锁定后斜飞避开俯冲，拉开枪距，再换高度躲光波"),

            air(701, 7, "穿过残骑的螺旋弹流，再躲真身俯冲"),
            air(706, 7, "四矢高低包抄，转红后变向换层，也可绕塔躲避"),
            air(702, 7, "向青色菱形斜飞，钟刃换轴后再转向"),
            air(707, 7, "每轮紧跟环心连续穿过两环，第一环过后别停"),
            air(703, 7, "双层星雨反向合围，穿过青门再折返"),
            air(708, 7, "四轮雷羽依次锁定，边飞边引雷，放电前急转"),
            air(709, 7, "双鞭换轴三次，留意慢半拍的回钩"),
            air(704, 7, "沿青环斜飞进球心，变色后穿过星带飞出"),
            air(710, 7, "斜穿青门避开双层星幕，继续外飞躲开四轮爆炸"),
            air(711, 7, "连续五次急转升降，判决时留在青色小球内"),
            air(712, 7, "侧飞避开俯冲，绕到枪锋背后，光波出手时再变向")
    );

    private static Drill air(int id, int page, String tip) {
        return new Drill(id, page, AerialCast.title(id), tip);
    }

    private static Drill echo(EchoPattern pattern, String move) {
        return new Drill(200 + pattern.ordinal(), 4, pattern.name,
                pattern.king + "·" + move + "。主手留空，瞄准骑士右键");
    }

    private static final Map<Integer, Drill> BY_ID = ALL.stream()
            .collect(Collectors.toUnmodifiableMap(Drill::id, drill -> drill));
    private static final List<List<Drill>> BY_PAGE = IntStream.range(0, PAGES.length)
            .mapToObj(index -> ALL.stream().filter(drill -> drill.page() == index).toList())
            .toList();

    static Drill get(int id) {
        return id == 0 ? DUMMY : BY_ID.get(id);
    }

    static List<Drill> page(int index) {
        return index >= 0 && index < BY_PAGE.size() ? BY_PAGE.get(index) : List.of();
    }
}
