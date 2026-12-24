package dev.twf.finalboss.boss;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.twf.finalboss.TwfFinalBoss;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=TwfFinalBoss.ID)
public final class TowerEvents {
    private static final int LAST_SKILL=712;
    private static final String BRIEFING="集结期间可用 /twfboss leave 离场。";
    private static final String RUINED="这座堡垒已成废墟。请前往另一座最终城堡的主塔挑战天启骑士。";
    private static final String REPAIRING="堡垒正在重建，请等主塔修复后再来挑战。";
    // Server-thread membership survives a change of position. Do not search nearby chunks
    // for the boss after a pearl, portal or command has already moved its owner.
    private static final Map<ServerPlayer,ApocalypseKnight> ACTIVE=new IdentityHashMap<>();
    static ApocalypseKnight current(ServerPlayer p) { return ACTIVE.get(p); }
    static void attach(ServerPlayer p,ApocalypseKnight boss) { ACTIVE.put(p,boss); }
    static void detach(ServerPlayer p,ApocalypseKnight boss) { ACTIVE.remove(p,boss); }

    // LivingDamageEvent runs after armour, enchantments and absorption. Leave the DPS range uncapped.
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void limitKnightDamage(LivingDamageEvent e) {
        if(e.getEntity() instanceof ApocalypseKnight knight && knight.range==null
                && !e.getSource().is(DamageTypes.GENERIC_KILL)) e.setAmount(knight.limited(e.getAmount()));
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void launched(EntityJoinLevelEvent e) {
        if (e.loadedFromDisk() || !(e.getLevel() instanceof ServerLevel) || ACTIVE.isEmpty()
                || !(e.getEntity() instanceof Projectile arrow) || !(arrow.getOwner() instanceof ServerPlayer p)) return;
        var knight=ACTIVE.get(p);
        if (knight!=null) knight.judgement.launch(p,arrow);
    }
    @SubscribeEvent(priority=EventPriority.LOW)
    public static void teleport(EntityTeleportEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !e.isCancelable()) return;
        var knight=ACTIVE.get(p);
        if (knight!=null && knight.judgement.teleport(p,e.getTarget())) e.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.LOW)
    public static void dimension(EntityTravelToDimensionEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        var knight=ACTIVE.get(p);
        if (knight!=null && knight.judgement.escape(p)) {
            e.setCanceled(true);
            p.setPortalCooldown();
        }
    }

    @SubscribeEvent(priority=EventPriority.LOW)
    public static void place(BlockEvent.EntityPlaceEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || ACTIVE.isEmpty() || p.isCreative() || p.isSpectator()) return;
        var touched=e instanceof BlockEvent.EntityMultiPlaceEvent many ? many.getReplacedBlockSnapshots()
                : java.util.List.of(e.getBlockSnapshot());
        var owner=ACTIVE.get(p);
        for(var snapshot:touched) {
            BlockPos pos=snapshot.getPos();
            if(snapshot.getCurrentBlock().getCollisionShape(p.level(),pos).isEmpty()) continue;
            // A helper outside the party cannot build a staircase for the fighters either.
            for(var knight:ACTIVE.values()) {
                if(knight.level()!=p.level() || !knight.judgement.protectedSpace(pos)) continue;
                e.setCanceled(true);
                if(owner==knight) knight.judgement.building(p,pos);
                break;
            }
        }
    }

    @SubscribeEvent public static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("twfboss")
                .then(Commands.literal("demo").executes(c->range(c.getSource().getPlayerOrException(),"demo",0)))
                .then(Commands.literal("show").executes(c->range(c.getSource().getPlayerOrException(),"show",1))
                        .then(Commands.argument("phase",IntegerArgumentType.integer(1,5))
                                .executes(c->range(c.getSource().getPlayerOrException(),"show",IntegerArgumentType.getInteger(c,"phase")))))
                .then(Commands.literal("targets")
                        .executes(c->range(c.getSource().getPlayerOrException(),"targets",302))
                        .then(Commands.argument("id",IntegerArgumentType.integer(1,LAST_SKILL))
                                .executes(c->range(c.getSource().getPlayerOrException(),"targets",IntegerArgumentType.getInteger(c,"id")))))
                .then(Commands.literal("finale").executes(c->range(c.getSource().getPlayerOrException(),"finale",0)))
                .then(Commands.literal("barrage").executes(c->range(c.getSource().getPlayerOrException(),"barrage",0)))
                .then(Commands.literal("orbit").executes(c->range(c.getSource().getPlayerOrException(),"orbit",0)))
                .then(Commands.literal("range").executes(c->range(c.getSource().getPlayerOrException(),"open",0))
                        .then(Commands.literal("demo").executes(c->range(c.getSource().getPlayerOrException(),"demo",0)))
                        .then(Commands.literal("menu").executes(c->range(c.getSource().getPlayerOrException(),"menu",0)))
                        .then(Commands.literal("join").executes(c->range(c.getSource().getPlayerOrException(),"join",0)))
                        .then(Commands.literal("leave").executes(c->range(c.getSource().getPlayerOrException(),"leave",0)))
                        .then(Commands.literal("dummy").executes(c->range(c.getSource().getPlayerOrException(),"once",0)))
                        .then(Commands.literal("reset").executes(c->range(c.getSource().getPlayerOrException(),"reset",0)))
                        .then(Commands.literal("once").then(Commands.argument("id",IntegerArgumentType.integer(1,LAST_SKILL))
                                .executes(c->range(c.getSource().getPlayerOrException(),"once",IntegerArgumentType.getInteger(c,"id")))))
                        .then(Commands.literal("loop").then(Commands.argument("id",IntegerArgumentType.integer(1,LAST_SKILL))
                                .executes(c->range(c.getSource().getPlayerOrException(),"loop",IntegerArgumentType.getInteger(c,"id"))))))
                .then(Commands.literal("start").requires(s->s.hasPermission(2))
                        .executes(c->start(c.getSource().getPlayerOrException(),null,0)))
                .then(Commands.literal("test").requires(s->s.hasPermission(2))
                        .then(Commands.argument("id",IntegerArgumentType.integer(1,LAST_SKILL))
                                .executes(c->start(c.getSource().getPlayerOrException(),null,IntegerArgumentType.getInteger(c,"id")))))
                .then(Commands.literal("stop").requires(s->s.hasPermission(2)).executes(c->{
                    var k=c.getSource().getEntity() instanceof ServerPlayer p?current(p):null;
                    if(k==null) k=nearest(c.getSource().getLevel(),c.getSource().getPosition(),100);
                    if (k==null) return 0;
                    k.discard();
                    return 1;
                }))
                .then(Commands.literal("join").executes(c->join(c.getSource().getPlayerOrException())))
                .then(Commands.literal("leave").executes(c->leave(c.getSource().getPlayerOrException())))
                .then(Commands.literal("reward").executes(c->Victory.menu(c.getSource().getPlayerOrException()))
                        .then(Commands.argument("number",IntegerArgumentType.integer(1,TwfFinalBoss.equipment().size()))
                                .executes(c->Victory.claim(c.getSource().getPlayerOrException(),IntegerArgumentType.getInteger(c,"number"))))));
    }
    private static ApocalypseKnight nearest(ServerLevel level,Vec3 pos,double distance) {
        // An airborne knight can be hundreds of blocks away from its original rally point.
        var active=ACTIVE.values().stream().filter(k->k.level()==level && k.isAlive() && !k.isRemoved()
                && (k.center().distanceTo(pos)<=distance || k.airBattle() && k.arena.flight.contains(pos)))
                .min(Comparator.comparingDouble(k->k.center().distanceToSqr(pos)));
        if(active.isPresent()) return active.get();
        return level.getEntitiesOfClass(ApocalypseKnight.class,new AABB(pos,pos).inflate(distance+55),
                k->k.isAlive() && k.arena!=null && k.center().distanceTo(pos)<=distance)
                .stream().min(Comparator.comparingDouble(k->k.center().distanceToSqr(pos))).orElse(null);
    }
    static boolean inFight(ServerPlayer p) { return ACTIVE.containsKey(p); }
    private static int fail(ServerPlayer p,String msg) { p.sendSystemMessage(Component.literal("§e"+msg)); return 0; }
    static boolean castleClosed(ServerLevel level,BlockPos pos) {
        return CastleRuin.spent(level,pos) || CastleRuin.repairing(level,pos);
    }
    private static boolean blocked(ServerPlayer p,BlockPos pos) {
        if(!castleClosed(p.serverLevel(),pos)) return false;
        fail(p,CastleRuin.spent(p.serverLevel(),pos)?RUINED:REPAIRING);
        return true;
    }
    private static int join(ServerPlayer p) {
        if(blocked(p,p.blockPosition())) return 0;
        var k=nearest(p.serverLevel(),p.position(),56);
        if (k==null || !k.arena.managed || k.countdown<=0 || inFight(p) || !p.onGround() || !k.join(p))
            return fail(p,"请在集结结束前站到主塔附近的地面再加入。");
        k.say(p.getScoreboardName()+" 已入场。");
        p.sendSystemMessage(Component.literal("§d"+BRIEFING));
        return 1;
    }
    static int leave(ServerPlayer p) {
        var k=ACTIVE.get(p);
        if (k==null || k.judgement.escape(p)) return 0;
        withdraw(p,k);
        return 1;
    }
    private static void withdraw(ServerPlayer p,ApocalypseKnight k) {
        k.leave(p);
        if (k.team().isEmpty()) k.discard();
    }
    static int range(ServerPlayer p,String action,int id) {
        boolean orbit=action.equals("orbit"), show=action.equals("show"), barrage=action.equals("barrage");
        boolean targets=action.equals("targets");
        if(targets && (id<=0 || RangeBook.get(id)==null)) return fail(p,"该招式不存在。");
        var current=current(p);
        if(current!=null) {
            if(current.range==null) return fail(p,"实战中不能进入靶场。");
            var session=current.range;
            return switch(action) {
                case "open","menu" -> { session.menu(p); yield 1; }
                case "leave" -> leave(p);
                case "show" -> session.show(p,id);
                case "barrage" -> session.barrage(p);
                case "targets" -> session.targets(p,id);
                case "finale" -> session.startFinale(p);
                case "demo","orbit" -> session.startDemo(p,orbit);
                case "reset" -> { session.reset(p); yield 1; }
                case "once","loop" -> session.play(p,id,action.equals("loop"));
                default -> fail(p,"已经在靶场中。");
            };
        }
        boolean demo=targets || barrage || show || orbit || action.equals("demo") || action.equals("finale");
        if(!demo && !action.equals("open") && !action.equals("join")) return fail(p,"先用 /twfboss range 开启靶场。");
        if(blocked(p,p.blockPosition())) return 0;
        if((!p.onGround() && !(demo && p.isCreative() && p.getAbilities().flying)) || !p.isAlive() || p.isSpectator())
            return fail(p,"请先站稳再进入靶场。");
        var level=p.serverLevel();
        if(action.equals("join")) {
            var k=nearest(level,p.position(),64);
            if(k==null || k.range==null) return fail(p,"附近没有靶场。");
            if(!k.range.accepts()) return fail(p,"请等房主结束练习或切回定桩。");
            if(k.team().size()>=6 || !k.join(p)) return fail(p,"靶场已满。");
            k.say(p.getScoreboardName()+" 加入靶场。");
            return 1;
        }
        if(!p.hasPermissions(2) && !level.getServer().isSingleplayerOwner(p.getGameProfile()))
            return fail(p,"请让管理员开启靶场，再用 /twfboss range join 加入。");
        if(nearest(level,p.position(),120)!=null) return fail(p,"附近已有战斗或靶场。加入靶场可用 /twfboss range join。");
        var roof=TowerArena.castleAt(level,p.blockPosition());
        int radius=KnightConfig.RADIUS.get();
        var arena=roof==null?TowerArena.build(level,p.blockPosition().above(2),radius):TowerArena.onCastle(level,roof,KnightConfig.CASTLE_RADIUS.get());
        if(arena==null) return fail(p,"缺少安全台面，请换到开阔地面再试。");
        var k=KnightRegistry.KNIGHT.get().create(level);
        if(k==null) { arena.clean(); return 0; }
        k.prepare(arena,0);
        k.range=new RangeSession(k,p);
        k.countdown=0;
        if(targets) k.range.targets(p,id);
        else if(barrage) k.range.barrage(p);
        else if(show) k.range.show(p,id);
        else if(action.equals("finale")) k.range.startFinale(p);
        else if(demo) k.range.startDemo(p,orbit);
        if(!level.addFreshEntity(k)) { arena.clean(); return 0; }
        if(!k.join(p)) { k.discard(); return 0; }
        return 1;
    }
    static int start(ServerPlayer p,BlockPos gazebo,int id) {
        var drill=RangeBook.get(id);
        if (drill==null || drill.page()==5)
            return fail(p,"可用招式 1～19、101、104、107、108、200～207、301～306、601～604、606～610、701～704、706～712。");
        ServerLevel level=p.serverLevel();
        // After the masonry vanishes, castleAt can miss the roof. Never fall
        // through to a temporary command arena on top of the same ruins.
        if(blocked(p,p.blockPosition()) || gazebo!=null && blocked(p,gazebo)) return 0;
        if (p.isSpectator() || !p.isAlive() || !p.onGround()) return fail(p,"请站到地面再开启战斗。");
        if (inFight(p)) return fail(p,"已在战斗中。");
        if (nearest(level,p.position(),95)!=null) return join(p);
        if(gazebo==null) gazebo=TowerArena.castleAt(level,p.blockPosition());
        int radius=KnightConfig.RADIUS.get();
        TowerArena arena=gazebo==null ? TowerArena.build(level,p.blockPosition().above(2),radius)
                : TowerArena.onCastle(level,gazebo,KnightConfig.CASTLE_RADIUS.get());
        if (arena==null) return fail(p,gazebo==null?"战台上方空间不足，未开始战斗。":"塔顶受阻，请检查主塔力场、四角塔顶和南侧露台。");
        ApocalypseKnight k=KnightRegistry.KNIGHT.get().create(level);
        if (k==null) { arena.clean(); return 0; }
        k.prepare(arena,id);
        k.assemble(id==0?200:KnightRite.COUNTDOWN);
        if (!level.addFreshEntity(k)) { arena.clean(); return fail(p,"骑士生成失败。"); }
        if (!k.join(p)) { k.discard(); return 0; }
        for (var other:level.players()) if (other.distanceToSqr(k)<56*56) {
            other.sendSystemMessage(Component.literal(other==p ? "§d战台已开启  §f"+BRIEFING :
                    "§d天启骑士正在集结  §f输入 /twfboss join 加入附近战斗"));
        }
        return 1;
    }
    @SubscribeEvent public static void activate(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || e.getHand()!=InteractionHand.MAIN_HAND ||
                !p.isShiftKeyDown() || !e.getItemStack().is(ItemTags.SWORDS)) return;
        if (!SleepingField.compatible(e.getLevel().getBlockState(e.getPos()))) return;
        BlockPos base=TowerArena.gazebo(p.serverLevel(),e.getPos());
        if (base==null) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.CONSUME);
        start(p,base,0);
    }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            TowerFlight.restore(p);
            TowerArena.returnHome(p);
        }
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            var k=ACTIVE.get(p);
            if (k!=null) {
                var arena=k.arena;
                withdraw(p,k);
                if(arena!=null) arena.rememberRuinExit(p);
            }
        }
    }
    @SubscribeEvent public static void stopping(ServerStoppingEvent e) {
        for (var level:e.getServer().getAllLevels()) {
            for (var k:level.getEntities(KnightRegistry.KNIGHT.get(),knight->true)) k.discard();
        }
        ACTIVE.clear();
    }
}
