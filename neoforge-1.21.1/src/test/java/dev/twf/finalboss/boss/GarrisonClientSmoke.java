package dev.twf.finalboss.boss;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import static dev.twf.finalboss.boss.GarrisonKind.*;

/**
 * Staged photographs in KnightBattleSmoke's disposable flat world. Real registered entities
 * and client renderers, without AI: the integrated server holds each pose at a known tick.
 */
final class GarrisonClientSmoke {
    static final boolean ENABLED=Boolean.getBoolean("twffinalboss.garrisonCheck");
    private static final int Y=72;
    private record Model(GarrisonKind kind,double x,double z,float yaw,int action,int age) {
        Model(GarrisonKind kind,double x,double z,float yaw) { this(kind,x,z,yaw,0,0); }
    }
    private record Shot(String file,double range,double eye,double target,Model... models) {}
    private static final Shot[] SHOTS={
        new Shot("01-guards",5.8,2.13,.84,
                new Model(HOUND,-2.02,0,-43),new Model(GUARD,0,-.27f,-19),new Model(BEETLE,2.01,.22,34)),
        new Shot("02-wings",5.65,2.11,.96,
                new Model(RAVEN,-1.51,0,-24),new Model(MOTH,1.52,0,15)),
        new Shot("03-elites",8.6,2.7,1.1,
                new Model(SPIDER,-3.05,.12,-24),new Model(BELL,0,-.39,-12),new Model(FORGE,2.91,.04,23)),
        new Shot("04-guard",4.83,2.8,.62,new Model(GUARD,-1.22,-.81,-52,1,17)),
        new Shot("05-hound",5.3,3.12,.46,new Model(HOUND,-1.67,-.71,-61,1,18)),
        new Shot("06-raven",4.18,2.21,1.05,new Model(RAVEN,-.56,0,-42,1,21)),
        new Shot("07-moth",5.32,2.36,.95,new Model(MOTH,-1.57,-.55,-29,1,34),
                new Model(GUARD,1.52,.43,16)),
        new Shot("08-beetle",7.35,5.65,-.50,new Model(BEETLE,0,0,36,1,21)),
        new Shot("09-spider",9.15,6.56,-.67,new Model(SPIDER,0,-.94,-14,1,37)),
        new Shot("10-strings",7.21,5.29,.73,new Model(SPIDER,0,-.94,-14,1,60)),
        new Shot("11-bell",10.85,5.60,.1,new Model(BELL,0,.05,18,1,21)),
        new Shot("12-forge",7.56,4.69,.8,new Model(FORGE,-1.93,-1.12,-42,1,26)),
        new Shot("13-furnace",5.87,2.98,1.0,new Model(FORGE,-1.08,-.61,-64,1,59)),
        new Shot("14-upturned",3.3,2.11,.53,new Model(BEETLE,0,0,-29,3,16)),
        new Shot("15-openings",8.85,3.21,.97,
                new Model(SPIDER,-3.18,0,-23,3,19),new Model(BELL,0,-.65,15,3,20),
                new Model(FORGE,3.05,0,24,3,23)),
        new Shot("16-wardens",10.04,3.1,1.32,
                new Model(GOLEM,-3.41,.03,-23),new Model(JAILER,.14,-.08,-11),new Model(BEAST,3.51,.05,43)),
        new Shot("17-sealed",12.76,4.05,1.16,
                new Model(GOLEM,-4.34,0,-12,-1,0),new Model(JAILER,0,-.3,-7,-1,0),new Model(BEAST,4.34,0,12,-1,0)),
        new Shot("18-golem",6.85,3.04,1.34,new Model(GOLEM,0,0,18,-1,0)),
        new Shot("19-jailer",5.87,2.62,1.29,new Model(JAILER,0,0,-17,-1,0)),
        new Shot("20-beast",6.59,2.97,1.0,new Model(BEAST,0,0,39,-1,0)),
        new Shot("21-gravity",13.83,8.53,-.65,new Model(GOLEM,0,0,-33,1,17)),
        new Shot("22-gauntlets",8.66,4.47,1.07,new Model(GOLEM,-1.83,-.88,-61,1,32)),
        new Shot("23-lockburst",12.73,7.93,-.5,new Model(GOLEM,0,0,-22,1,46)),
        new Shot("24-hook",7.58,3.79,1.01,new Model(GOLEM,-2.04,-.92,-64,2,24)),
        new Shot("25-blink",7.89,4.26,.96,new Model(JAILER,3,-1.4,65,1,26)),
        new Shot("26-thunder",5.58,3.42,1.05,new Model(JAILER,1.36,-.82,65,1,36)),
        new Shot("27-grid",10.48,6.08,-.25,new Model(JAILER,-1.72,-1.91,-41,2,34)),
        new Shot("28-spores",11.16,5.9,.10,new Model(BEAST,-1.84,-.54,-72,1,35)),
        new Shot("29-siphon",10.91,5.92,.05,new Model(BEAST,-1.56,-.57,-73,1,50)),
        new Shot("30-brambles",8.01,4.01,.84,new Model(BEAST,-2.52,-1.05,-65,2,27)),
        new Shot("31-vulnerable",9.86,3.04,1.24,
                new Model(GOLEM,-3.36,0,-22,3,23),new Model(JAILER,.07,-.3,12,3,16),new Model(BEAST,3.33,0,40,3,26)),
        new Shot("32-oath",17.8,6.45,3.12),
        new Shot("33-betrayal",15.25,6.93,3.57),
        new Shot("34-fallen",6.3,2.18,1.08),
        new Shot("35-crown",0,1.62,1.62)
    };
    private final Path output;
    private ApocalypseKnight rider;
    boolean studioActor(net.minecraft.world.entity.Entity entity) { return rider!=null && rider==entity; }
    private final UUID player;
    private final List<GarrisonMob> actors=new ArrayList<>(); // server thread only
    private volatile int request,ready=-1;
    private volatile RuntimeException failure;
    private volatile Vec3 center;
    private int rendered,stable;

    GarrisonClientSmoke(Minecraft mc) throws IOException {
        output=Files.createDirectories(mc.gameDirectory.toPath().resolve("garrison"));
        player=mc.player.getUUID();
        mc.options.hideGui=true;
        mc.options.setCameraType(CameraType.FIRST_PERSON);
    }

    private void block(ServerLevel level,int x,int y,int z,Block block) {
        level.setBlock(BlockPos.containing(center).offset(x,y,z),block.defaultBlockState(),2);
    }
    private void courtyard(ServerLevel level) {
        level.setDayTime(12420);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,level.getServer());
        for(int x=-15;x<=15;x++) for(int z=-12;z<=14;z++) {
            int r=Math.max(Math.abs(x),Math.abs(z));
            Block floor=r==9 || r==12 ? Blocks.POLISHED_BLACKSTONE_BRICKS :
                    r==8 || r==11 ? Blocks.POLISHED_DEEPSLATE :
                    (x+z)%5==0 ? Blocks.DEEPSLATE_TILES : Blocks.DEEPSLATE_BRICKS;
            block(level,x,-1,z,floor);
            if (r==8 && (x*z)%4==0) block(level,x,-1,z,Blocks.WAXED_WEATHERED_CUT_COPPER);
        }
        // The back wall is symmetrical so a misplaced camera is immediately apparent.
        for(int x=-15;x<=15;x++) {
            int d=Math.abs(x)%6;
            for(int y=0;y<=8;y++) {
                if(d==3 || y==0 || y>=7 || d==2 && y>=5) {
                    block(level,x,y,-10,y==0||y==7?Blocks.POLISHED_BLACKSTONE_BRICKS:Blocks.STONE_BRICKS);
                } else if(y<=2 || d==2) block(level,x,y,-10,Blocks.TINTED_GLASS);
            }
            if(d==3) {
                for(int y=0;y<=9;y++) block(level,x,y,-9,
                        y==1||y==6 ? Blocks.CHISELED_STONE_BRICKS : Blocks.POLISHED_BASALT);
                block(level,x,2,-8,Blocks.POLISHED_BLACKSTONE_BRICKS);
                block(level,x,3,-8,Blocks.SOUL_LANTERN);
                block(level,x,4,-9,Blocks.AMETHYST_BLOCK);
            }
        }
        for(int s:new int[]{-1,1}) for(int z=-9;z<=12;z++) {
            block(level,s*13,0,z,Blocks.POLISHED_BLACKSTONE_BRICKS);
            if(z%4==0) {
                for(int y=1;y<=4;y++) block(level,s*13,y,z,Blocks.DEEPSLATE_BRICKS);
                block(level,s*13,5,z,Blocks.SEA_LANTERN);
            }
        }
    }

    void serverTick(MinecraftServer server) {
        if(failure!=null || !KnightBattleSmoke.ownWorld(server)) return;
        int index=request;
        if(index>=SHOTS.length) return;
        try {
            var p=server.getPlayerList().getPlayer(player);
            if(p==null || !p.isCreative()) throw new IllegalStateException("Missing creative test observer");
            var level=p.serverLevel();
            Shot shot=SHOTS[index];
            if(ready!=index) {
                if(center==null) {
                    center=new Vec3(p.getBlockX()+.5,Y,p.getBlockZ()+.5);
                    courtyard(level);
                }
                for(var actor:actors) actor.discard();
                actors.clear();
                if(rider!=null){rider.discard();rider=null;}
                boolean crown=shot.file.equals("35-crown");
                if(crown){
                    p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD,
                            new net.minecraft.world.item.ItemStack(KnightRegistry.CROWN.get()));
                }else if(shot.models.length==0){
                    rider=KnightRegistry.KNIGHT.get().create(level);

                    rider.prepare(new TowerArena(level,center,10,false),0);
                    boolean fallen=shot.file.equals("34-fallen");
                    rider.travel(fallen?center:center.add(0,3.15,0),-22,!fallen,fallen);
                    if(fallen)rider.unseat();
                    if(!level.addFreshEntity(rider))throw new IllegalStateException("Missing oath actor");
                }
                p.getAbilities().flying=true;
                p.onUpdateAbilities();
                p.setDeltaMovement(Vec3.ZERO);
                float pitch=(float)Math.toDegrees(Math.atan2(shot.eye-shot.target,shot.range));
                p.connection.teleport(center.x,Y+shot.eye-p.getEyeHeight(),center.z+shot.range,crown?0:180,crown?0:pitch);
                for(var spec:shot.models) {
                    var m=spec.kind.type().create(level);
                    if(m==null) throw new IllegalStateException("Could not create "+spec.kind);
                    m.setNoAi(true);
                    m.setSilent(true);
                    m.setPersistenceRequired();
                    m.moveTo(center.x+spec.x,Y,center.z+spec.z,spec.yaw,0);
                    m.setYBodyRot(spec.yaw);
                    m.setYHeadRot(spec.yaw);
                    if(spec.action==-1) {
                        m.sealed(true);
                        m.projected(shot.file.equals("19-jailer"));
                    }
                    if(spec.action>0) {
                        m.phase(spec.action==2?2:1,spec.action==2?spec.kind.secondary:spec.kind.main);
                        Vec3 target=m.position().add(Vec3.directionFromRotation(0,spec.yaw).scale(3.3));
                        if(spec.kind==GOLEM) target=m.position().add(Vec3.directionFromRotation(0,spec.yaw).scale(3.7));
                        if(spec.kind==JAILER) {
                            Vec3 end=m.position();
                            m.anchor(0,end.add(-6,0,2.8));
                            m.anchor(1,end);
                            target=spec.action==2?center:end.add(-2.01,0,.938);
                        }
                        if(spec.kind==BEAST) {
                            target=m.position().add(Vec3.directionFromRotation(0,spec.yaw).scale(3.8));
                            if(spec.age>=46) {
                                m.anchor(0,center.add(1.8,0,.55));
                                m.progress(1);
                            }
                        }
                        if(spec.kind==MOTH) target=center.add(1.52,0,.43);
                        if(spec.kind==FORGE) {
                            target=center.add(1.22,0,.31);
                            if(spec.age>=42) m.progress(1);
                        }
                        m.mark(target);
                        if(spec.kind==SPIDER) {
                            m.anchor(0,center.add(0,0,4));
                            m.anchor(1,center.add(-3.464,0,-2));
                            m.anchor(2,center.add(3.464,0,-2));
                            if(spec.action==3) m.brokenMask(1);
                        }
                    }
                    if(!level.addFreshEntity(m)) throw new IllegalStateException("Failed to spawn "+spec.kind);
                    actors.add(m);
                }
                ready=index;
            }
            if(rider!=null&&!shot.file.equals("34-fallen")){
                int t=shot.file.equals("32-oath")?56:81;
                for(int i=0;i<3;i++)OathCast.horse(Fx.of(p),i,t,center.add(i==2?12:-12,2,i==0?-12:12),
                        OathCast.halt(center,9,i),center.add(0,3.15,0));
            }
            for(int i=0;i<actors.size();i++) {
                var spec=shot.models[i];
                if(spec.action>0) actors.get(i).phase(spec.action,
                        spec.action==3?48:spec.action==2?spec.kind.secondary:spec.kind.main,spec.age);
            }
        } catch(RuntimeException ex) { failure=ex; }
    }
    boolean tick(Minecraft mc) {
        if(failure!=null) throw failure;
        if(request==SHOTS.length) {
            LogUtils.getLogger().info("Garrison client smoke passed: {} real world captures at {}",request,output);
            return true;
        }
        if(ready!=request || center==null) return false;
        var shot=SHOTS[request];
        if(mc.player.getEyePosition().distanceTo(center.add(0,shot.eye,shot.range))>.16) return false;
        var mobs=mc.level.getEntitiesOfClass(GarrisonMob.class,mc.player.getBoundingBox().inflate(24));
        if(mobs.size()!=shot.models.length) return false;
        if(shot.file.equals("35-crown")){
            if(!mc.player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).is(KnightRegistry.CROWN.get()))return false;
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            mc.player.setYRot(0);
            mc.player.setXRot(0);
            mc.player.yBodyRot=0;
            stable++;
            return false;
        }
        if(shot.models.length==0){
            var knights=mc.level.getEntitiesOfClass(ApocalypseKnight.class,mc.player.getBoundingBox().inflate(24));
            if(knights.size()!=1)return false;
            var k=knights.get(0);
            if(shot.file.equals("34-fallen")&&k.fallAge(k.tickCount)<20)return false;
        }
        for(var spec:shot.models) {
            var subject=mobs.stream().filter(m->m.kind()==spec.kind).findFirst().orElse(null);
            if(subject==null || subject.action()!=Math.max(0,spec.action) || subject.sealed()!=(spec.action==-1)
                    || subject.projected()!=shot.file.equals("19-jailer") || subject.suspended()) return false;
        }
        mc.player.setYRot(180);
        mc.player.setXRot((float)Math.toDegrees(Math.atan2(shot.eye-shot.target,shot.range)));
        stable++;
        return false;
    }
    void frame(Minecraft mc) throws IOException {
        if(request>=SHOTS.length || ready!=request || mc.screen!=null || mc.getOverlay()!=null
                || stable<(request==0?44:SHOTS[request].file.equals("35-crown")?18:6) || ++rendered<3) return;
        Path file=output.resolve(SHOTS[request].file+".png");
        try(var pic=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            pic.writeToFile(file.toFile());
        }
        LogUtils.getLogger().info("Garrison staged frame {}",file);
        rendered=stable=0;
        request++;
    }
}
