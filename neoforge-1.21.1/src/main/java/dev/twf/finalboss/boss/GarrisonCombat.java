package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import static dev.twf.finalboss.boss.GarrisonKind.*;
import static java.lang.Math.*;

/** Server authority for the numbered beats in the castle field guide. */
@EventBusSubscriber(modid=TwfFinalBoss.ID)
final class GarrisonCombat {
    private static final ResourceKey<DamageType> PULSE=ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath("twffinalboss","resonance"));
    private final GarrisonMob m;
    private final List<GarrisonPin> pins=new ArrayList<>();
    private final List<GarrisonBolt> bolts=new ArrayList<>();
    private final Set<UUID> webHits=new HashSet<>();
    private GarrisonMob friend;
    private Vec3 start,walk,center;
    private boolean solved;
    private long silkReady;
    GarrisonCombat(GarrisonMob mob){m=mob;}
    private ServerLevel level(){return (ServerLevel)m.level();}
    private static Vec3 flat(Vec3 v){return new Vec3(v.x,0,v.z);}
    private static double distance(Vec3 a,Vec3 b){return flat(a.subtract(b)).length();}
    private static double gap(Vec3 p,Vec3 a,Vec3 b){
        var d=b.subtract(a);
        return p.distanceTo(a.add(d.scale(max(0,min(1,p.subtract(a).dot(d)/max(.00001,d.lengthSqr()))))));
    }
    boolean clear(Vec3 a,Vec3 b){
        return level().clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,m)).getType()==HitResult.Type.MISS;
    }
    private boolean floor(Vec3 p){
        BlockPos at=BlockPos.containing(p.add(0,.05,0));
        return level().hasChunkAt(at)&&level().getBlockState(at.below()).isCollisionShapeFullBlock(level(),at.below())
                &&level().getFluidState(at).isEmpty()&&level().noCollision(m,new AABB(p.x-.31,p.y+.02,p.z-.31,p.x+.31,p.y+1.83,p.z+.31));
    }
    private Vec3 land(ServerPlayer p){
        if(p.onGround()||p.getY()<=m.getY()+.1)return p.position();
        return new Vec3(p.getX(),m.getY(),p.getZ());
    }
    private boolean leap(Vec3 end){
        if(abs(end.y-m.getY())>1.05||!floor(end))return false;
        for(int i=0;i<8;i++){
            double a=i*PI/4;
            if(!floor(end.add(cos(a)*1.42,0,sin(a)*1.42)))return false;
        }
        for(int i=1;i<=16;i++){
            Vec3 pt=jump(m.position(),end,i/16.);
            if(!level().noCollision(m,m.getBoundingBox().move(pt.subtract(m.position())).deflate(.015)))return false;
            BlockPos ground=BlockPos.containing(m.position().lerp(end,i/16.).add(0,-.25,0));
            if(level().getBlockState(ground).isAir()&&level().getBlockState(ground.below()).isAir())return false;
        }
        return true;
    }
    private static Vec3 jump(Vec3 a,Vec3 b,double t){return a.lerp(b,t).add(0,3.6*t*(1-t),0);}
    private boolean exit(Vec3 center) {
        for(int i=0;i<12;i++){
            Vec3 d=new Vec3(cos(i*PI/6),0,sin(i*PI/6));
            boolean ok=true;
            for(int j=1;j<=7;j++)if(!floor(center.add(d.scale(j*.5)))){ok=false;break;}
            if(ok)return true;
        }
        return false;
    }
    private boolean makeTriangle(ServerPlayer target){
        Vec3 home=Vec3.atBottomCenterOf(m.home());
        Vec3 d=flat(target.position().subtract(home)).normalize();
        if(d.lengthSqr()<.5)d=new Vec3(1,0,0);
        for(Vec3 v:List.of(home,home.subtract(d),land(target).subtract(d.scale(1.75)),land(target))){
            if(distance(v,target.position())>4.7||!floor(v))continue;
            double base=atan2(d.z,d.x);
            for(int j=0;j<6;j++){
                Vec3[] points=new Vec3[3];boolean ok=true;
                for(int i=0;i<3;i++){
                    double a=base+j*PI/9+i*PI*2/3;
                    points[i]=v.add(cos(a)*4,0,sin(a)*4);
                    if(!floor(points[i])||!clear(v.add(0,.8,0),points[i].add(0,.8,0))){ok=false;break;}
                }
                if(!ok)continue;
                for(int i=0;i<3;i++)
                    if(!clear(points[i].add(0,.8,0),points[(i+1)%3].add(0,.8,0)))ok=false;
                if(!ok)continue;
                center=v;
                for(int i=0;i<3;i++)m.anchor(i,points[i]);
                return true;
            }
        }
        return false;
    }
    private List<GarrisonMob> nearby(){
        return level().getEntitiesOfClass(GarrisonMob.class,m.getBoundingBox().inflate(16,4,16),
                other->other!=m&&other.isAlive()&&!other.suspended()&&Objects.equals(m.castle(),other.castle()));
    }
    private GarrisonMob threadTarget(){
        if(level().getGameTime()<silkReady)return null;
        return nearby().stream().filter(a->!a.kind().elite()&&a.kind()!=MOTH&&!a.coated()&&m.distanceToSqr(a)<=36
                &&(m.castle()==null||m.site()==a.site())&&m.hasLineOfSight(a))
                .min(Comparator.comparingDouble(a->m.distanceToSqr(a))).orElse(null);
    }
    private boolean conflict(ServerPlayer target,int length){
        for(var other:nearby()){
            if(other.getTarget()!=target||other.action()<1||other.action()>2)continue;
            if(m.kind()==HOUND&&other.kind()==HOUND&&other.age()<30)return true;
            if(abs(other.duration()-other.age()-length)<16)return true;
        }
        return false;
    }
    boolean tryStart(ServerPlayer target,int round){
        double range=distance(m.position(),target.position());
        if(abs(target.getY()-m.getY())>2)return false;
        int state=1;
        switch(m.kind()){
            case GUARD -> {if(range>3.5)return false;}
            case HOUND -> {
                if(range>6)return false;
                if(range<2||!leap(land(target))){
                    if(range>1.5)return false;
                    state=2;
                }
            }
            case RAVEN -> {
                if(range>15)return false;
                if(range<4){
                    Vec3 back=flat(m.position().subtract(target.position())).normalize();
                    Vec3 perch=m.position().add(back.scale(2.6));
                    if(floor(perch)&&floor(m.position().add(back))&&clear(m.getEyePosition(),perch.add(0,1,0)))
                        m.getNavigation().moveTo(perch.x,perch.y,perch.z,1);
                    return true;
                }
            }
            case MOTH -> {friend=threadTarget();if(friend==null){state=2;if(range>8)return false;}}
            case BEETLE -> {if(range>3)return false;}
            case SPIDER -> {if(range>10)return false;if(round%2!=0)state=2;}
            case BELL -> {if(range>5)return false;if(round%2!=0)state=2;}
            case GOLEM -> {if(range>7)return false;if(round%2!=0&&range<=5.5)state=2;}
            case JAILER -> {if(range>9)return false;if(round%2!=0)state=2;}
            case BEAST -> {if(range>8)return false;if(round%2!=0&&range<=6)state=2;}
            case FORGE -> {
                if(range>7)return false;
                if(round%2!=0||!exit(land(target))){if(range>4)return false;state=2;}
            }
        }
        if(!m.kind().elite()&&conflict(target,state==1?m.kind().main:m.kind().secondary))return true;
        start(target,state);
        return true;
    }
    void start(ServerPlayer p,int state){
        start=m.position();solved=false;webHits.clear();bolts.removeIf(GarrisonBolt::isRemoved);
        m.phase(state,state==1?m.kind().main:m.kind().secondary);
        if(m.kind()==SPIDER&&state==1&&!makeTriangle(p))m.phase(2,SPIDER.secondary);
        m.mark(land(p));
        if(m.kind().seal()!=0) {
            solved=true;
            m.anchor(0,start);
            if(m.kind()==JAILER&&state==1)blinkPath();
        }
        if(m.kind()==MOTH&&state==1&&friend!=null)m.mark(friend.position());
        face();
        switch(m.kind()){
            case GUARD -> m.sound(SoundEvents.ARMOR_EQUIP_CHAIN.value(),1);
            case HOUND -> m.sound(SoundEvents.WOLF_GROWL,.9f);
            case RAVEN -> m.sound(SoundEvents.PARROT_FLY,.8f);
            case MOTH -> m.sound(SoundEvents.AMETHYST_BLOCK_CHIME,1.4f);
            case BEETLE -> m.sound(SoundEvents.IRON_GOLEM_REPAIR,.7f);
            case SPIDER -> m.sound(SoundEvents.SPIDER_AMBIENT,.75f);
            case BELL -> m.sound(SoundEvents.BELL_RESONATE,1.3f);
            case FORGE -> m.sound(SoundEvents.ANVIL_USE,.7f);
            case GOLEM -> m.sound(SoundEvents.CHAIN_PLACE,.54f);
            case JAILER -> m.sound(SoundEvents.TRIDENT_RIPTIDE_2.value(),.82f);
            case BEAST -> m.sound(SoundEvents.RAVAGER_ROAR,1.36f);
        }
    }
    private void face(){
        Vec3 d=m.mark().subtract(m.position());
        float yaw=(float)toDegrees(atan2(-d.x,d.z));
        m.setYRot(yaw);m.setYBodyRot(yaw);m.setYHeadRot(yaw);
    }
    private List<ServerPlayer> victims(){
        List<ServerPlayer> players=new ArrayList<>();
        if(m.getTarget() instanceof ServerPlayer primary&&m.accepts(primary))players.add(primary);
        for(var p:level().players())if(p!=m.getTarget()&&m.accepts(p))players.add(p);
        return players;
    }
    private boolean hit(ServerPlayer p,int damage,boolean blockable){
        if(blockable)return p.hurt(m.damageSources().mobAttack(m),damage);
        Vec3 prior=p.getDeltaMovement();
        boolean hit=p.hurt(new DamageSource(level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(PULSE),m),damage);
        if(hit)p.setDeltaMovement(prior);
        return hit;
    }
    private boolean exposed(ServerPlayer p,Vec3 at,double radius){
        return distance(at,p.position())<=radius&&abs(p.getY()-at.y)<2
                &&clear(at.add(0,.65,0),p.position().add(0,.8,0));
    }
    private void recover(boolean broken,int ticks){
        clearPins();m.phase(broken?3:4,ticks);
        if(broken)m.sound(SoundEvents.AMETHYST_CLUSTER_BREAK,.75f);
    }
    private void fire(ServerPlayer p){
        var bolt=KnightRegistry.BOLT.get().create(level());
        if(bolt!=null){
            bolt.launch(m,p);
            if(level().addFreshEntity(bolt))bolts.add(bolt);
        }
        m.sound(SoundEvents.CROSSBOW_SHOOT,m.kind()==RAVEN?1.35f:.8f);
    }
    void step(ServerPlayer p){
        int t=m.age();
        boolean main=m.action()==1;
        if(m.kind()==RAVEN&&t<=14&&!m.hasLineOfSight(p)){recover(false,12);return;}
        int lock=switch(m.kind()){
            case GUARD -> 8;
            case HOUND -> 10;
            case RAVEN -> 14;
            case MOTH -> 10;
            case SPIDER -> main?0:12;
            case BELL -> 0;
            case FORGE -> main?14:12;
            case GOLEM -> main?24:10;
            case JAILER -> main?14:12;
            case BEAST -> main?14:10;
            default -> 0;
        };
        if(t<=lock)m.mark(land(p));
        if(m.kind()==JAILER&&main&&t<=lock)blinkPath();
        face();
        if(t==lock&&lock>0)m.sound(m.kind()==RAVEN?SoundEvents.CROSSBOW_LOADING_END.value():
                m.kind()==HOUND?SoundEvents.WOLF_AMBIENT:SoundEvents.SHIELD_BLOCK,m.kind()==RAVEN?1.6f:1);
        switch(m.kind()){
            case GUARD -> {
                if(t==22){
                    Vec3 dir=flat(m.mark().subtract(m.position())).normalize();
                    for(var q:victims()){
                        var rel=flat(q.position().subtract(m.position()));
                        double f=rel.dot(dir);
                        if(f>=0&&f<=3.5&&rel.subtract(dir.scale(f)).length()<=.45&&m.hasLineOfSight(q))hit(q,12,true);
                    }
                    m.sound(SoundEvents.PLAYER_ATTACK_SWEEP,.82f);recover(false,24);
                }
            }
            case HOUND -> hound(t,p,main);
            case RAVEN -> {if(t==28){fire(p);recover(false,40);}}
            case MOTH -> {
                if(!main){if(t==22){fire(p);recover(false,38);}}
                else silk(t);
            }
            case BEETLE -> {
                if(t==18)m.sound(SoundEvents.BELL_BLOCK,1.4f);
                if(t==26){
                    for(var q:victims())if(exposed(q,m.position(),3.5)&&q.getY()<=m.getY()+.45)hit(q,12,false);
                    m.sound(SoundEvents.ANVIL_LAND,.65f);recover(true,32);
                }
            }
            case SPIDER -> {
                if(!main){if(t==26){fire(p);recover(false,26);}}
                else web(t);
            }
            case BELL -> chime(t,p,main);
            case FORGE -> hammer(t,p,main);
            case GOLEM -> golem(t,main);
            case JAILER -> jailer(t,main);
            case BEAST -> beast(t,main);
        }
    }
    private void hound(int t,ServerPlayer p,boolean main){
        if(!main){
            if(t==16){if(exposed(p,m.position(),1.5))hit(p,6,true);recover(false,24);}
            return;
        }
        if(t==22){
            start=m.position();
            if(!leap(m.mark())){recover(false,18);return;}
            m.sound(SoundEvents.WOLF_GROWL,1.45f);
        }
        if(t>=22&&t<=30){
            Vec3 next=jump(start,m.mark(),(t-22)/8.);
            if(!floor(m.mark())||!level().noCollision(m,m.getBoundingBox().move(next.subtract(m.position())).deflate(.02))){
                recover(false,18);return;
            }
            m.setDeltaMovement(Vec3.ZERO);m.setPos(next);m.fallDistance=0;
            if(t==30){
                boolean bitten=false;
                for(var q:victims())if(exposed(q,m.mark(),1.3))bitten|=hit(q,10,true);
                m.sound(SoundEvents.WOLF_STEP,.65f);recover(!bitten,bitten?18:30);
            }
        }
    }
    void cut(){
        friend=null;silkReady=level().getGameTime()+100;
        m.sound(SoundEvents.TRIPWIRE_DETACH,1.25f);recover(true,40);
    }
    private void silk(int t){
        if(friend==null||!friend.isAlive()||friend.suspended()||friend.coated()||m.distanceToSqr(friend)>36){
            cut();return;
        }
        m.mark(friend.position());
        Vec3 a=m.position().add(0,.95,0),b=m.mark().add(0,.95,0);
        if(!clear(a,b)){cut();return;}
        if(t>=8)for(var q:victims()){
            var now=q.position().add(0,.95,0);
            if(gap(now,a,b)<.46||gap(now.lerp(new Vec3(q.xo,q.yo+.95,q.zo),.5),a,b)<.46){cut();return;}
        }
        if(t==40){
            friend.coat();friend=null;silkReady=level().getGameTime()+100;
            m.sound(SoundEvents.AMETHYST_BLOCK_CHIME,1.85f);recover(false,40);
        }
    }
    private void web(int t){
        if(t==16){
            for(int i=0;i<3;i++){
                var pin=KnightRegistry.PIN.get().create(level());
                if(pin==null)continue;
                pin.place(m,i);
                if(level().addFreshEntity(pin))pins.add(pin);
            }
            m.sound(SoundEvents.AMETHYST_BLOCK_HIT,.75f);
        }
        if(t==56){clearPins();m.sound(SoundEvents.TRIDENT_THROW.value(),1.25f);}
        if(t>=56&&t<=72){
            for(var p:victims()){
                if(webHits.contains(p.getUUID())||p.getY()>center.y+1.6||p.getY()<center.y-1.5)continue;
                Vec3 pos=p.position().multiply(1,0,1).add(0,center.y,0);
                for(int i=0;i<3;i++){
                    int j=(i+1)%3;
                    if((m.brokenMask()&((1<<i)|(1<<j)))!=0)continue;
                    double f=(t-56)/16.;
                    Vec3 a=m.anchor(i).lerp(center,f),b=m.anchor(j).lerp(center,f);
                    if(gap(pos,a,b)<=.4&&clear(a.add(0,.9,0),p.position().add(0,.9,0))){
                        hit(p,16,false);webHits.add(p.getUUID());break;
                    }
                }
            }
            if(t==72)recover(m.brokenMask()!=0,m.brokenMask()!=0?48:24);
        }
    }
    private void chime(int t,ServerPlayer p,boolean main){
        if(t!=(main?26:30)&&t!=56)return;
        m.sound(SoundEvents.BELL_BLOCK,t==56?.58f:1.65f);
        for(var q:victims()){
            if(!exposed(q,m.position(),5))continue;
            if(!main){
                if((distance(m.position(),q.position())<=2.5)==(t==30))hit(q,10,false);
            }else if(t==26){
                boolean blocked=q.isDamageSourceBlocked(m.damageSources().mobAttack(m));
                if(!q.isShiftKeyDown())hit(q,12,true);
                if(q==p)solved=q.isShiftKeyDown()||blocked;
            }else{
                if(q.getY()<=m.getY()+.45)hit(q,12,false);
            }
        }
        if(t==56){
            boolean perfect=main&&solved&&exposed(p,m.position(),5)&&p.getY()>m.getY()+.45;
            recover(perfect,!main?32:perfect?50:24);
        }
    }
    private void hammer(int t,ServerPlayer p,boolean main){
        if(!main){
            if(t==32){
                var d=flat(m.mark().subtract(m.position())).normalize();
                for(var q:victims())if(exposed(q,m.position(),4)&&flat(q.position().subtract(m.position())).normalize().dot(d)>.64278)
                    hit(q,14,true);
                m.sound(SoundEvents.PLAYER_ATTACK_SWEEP,.58f);recover(false,30);
            }
            return;
        }
        if(t==14&&!exit(m.mark())){recover(false,24);return;}
        if(t==38){
            solved=distance(m.mark(),p.position())>2.5;
            for(var q:victims())if(exposed(q,m.mark(),2.5)&&m.hasLineOfSight(q))hit(q,20,false);
            m.sound(SoundEvents.ANVIL_LAND,.6f);
        }
        if(t==42){walk=p.position();m.sound(SoundEvents.BLAZE_SHOOT,.85f);}
        if(t>=42&&walk!=null){
            double n=distance(walk,p.position());
            if(n<1)m.progress((float)min(2,m.progress()+n));
            walk=p.position();m.mark(walk);
            if(t==70){
                boolean moved=m.progress()>=1.999f;
                if(!moved&&m.hasLineOfSight(p))hit(p,10,false);
                recover(solved&&moved,solved&&moved?60:24);
            }
        }
    }
    // Attacks share the quantized endpoints and the exact ticks rendered by the client.
    private boolean strip(ServerPlayer p,Vec3 a,Vec3 b,double width){
        var dir=flat(b.subtract(a));
        var d=flat(p.position().subtract(a));
        double along=d.dot(dir.normalize());
        return along>=0&&along<=dir.length()&&d.subtract(dir.normalize().scale(along)).length()<=width
                &&abs(p.getY()-a.y)<2&&clear(a.add(0,.72,0),p.position().add(0,.8,0));
    }
    private void golem(int t,boolean main){
        if(!main){
            if(t!=28)return;
            var a=m.position();
            var end=a.add(flat(m.mark().subtract(a)).normalize().scale(5.5));
            for(var q:victims())if(strip(q,a,end,.85))hit(q,14,true);
            m.sound(SoundEvents.CHAIN_BREAK,.6f);recover(false,25);return;
        }
        if(t>=8&&t<=22){
            if(t==8)m.sound(SoundEvents.BEACON_ACTIVATE,1.48f);
            for(var q:victims())if(exposed(q,m.position(),7)&&distance(q.position(),m.position())>1.8){
                var pull=flat(m.position().subtract(q.position())).normalize().scale(q.isShiftKeyDown()?.025:.105);
                q.push(pull.x,0,pull.z);q.hurtMarked=true;
            }
        }
        if(t==38){
            m.sound(SoundEvents.IRON_GOLEM_ATTACK,.6f);
            for(var q:victims())if(exposed(q,m.mark(),2.35)&&m.hasLineOfSight(q)&&hit(q,20,false))solved=false;
        }
        if(t==50){
            m.sound(SoundEvents.CHAIN_BREAK,.86f);
            for(var q:victims())if(exposed(q,m.position(),6)&&distance(q.position(),m.position())>=3
                    &&q.getY()<=m.getY()+.45&&hit(q,12,false))solved=false;
            recover(solved,solved?52:28);
        }
    }
    // Stop at the last supported footprint. Never blink through a field, a wall or a stairwell.
    private boolean blinkClear(Vec3 pt){
        var box=m.getBoundingBox().move(pt.subtract(m.position())).deflate(.012);
        if(!level().getWorldBorder().isWithinBounds(box)||!level().noCollision(m,box))return false;
        for(double x:new double[]{-.54,.54})for(double z:new double[]{-.54,.54}){
            var pos=BlockPos.containing(pt.add(x,-.15,z));
            if(!level().hasChunkAt(pos)||!level().getBlockState(pos).isCollisionShapeFullBlock(level(),pos))return false;
        }
        return true;
    }
    private void blinkPath(){
        var a=m.anchor(0);
        var dir=flat(m.mark().subtract(a));
        double reach=min(11,dir.length()+1.65);
        Vec3 end=a;
        for(double s=.25;s<=reach;s+=.25){
            var pos=a.add(dir.normalize().scale(s));
            if(!blinkClear(pos))break;
            end=pos;
        }
        m.anchor(1,end);
    }
    private void jailer(int t,boolean main){
        if(!main){
            if(t!=38)return;
            for(var q:victims()){
                var d=flat(q.position().subtract(m.mark()));
                if(max(abs(d.x),abs(d.z))<=4.5&&min(abs(d.x),abs(d.z))<=.6
                        &&q.getY()<=m.mark().y+.45&&exposed(q,m.mark(),4.6)&&m.hasLineOfSight(q))hit(q,16,false);
            }
            m.sound(SoundEvents.TRIDENT_THUNDER.value(),1.58f);recover(false,26);return;
        }
        Vec3 a=m.anchor(0),b=m.anchor(1);
        if(t==22){
            int steps=max(1,(int)ceil(a.distanceTo(b)*4));
            for(int i=0;i<=steps;i++)if(!blinkClear(a.lerp(b,i/(double)steps))){recover(true,36);return;}
            m.sound(SoundEvents.ENDERMAN_TELEPORT,1.3f);m.setDeltaMovement(Vec3.ZERO);
            m.teleportTo(b.x,b.y,b.z);m.fallDistance=0;face();
        }
        if(t==30){
            m.sound(SoundEvents.TRIDENT_THROW.value(),.76f);
            for(var q:victims())if(strip(q,a,b,.85)&&hit(q,16,false))solved=false;
        }
        if(t==44){
            m.sound(SoundEvents.TRIDENT_THUNDER.value(),1.4f);
            for(var q:victims())if(exposed(q,m.mark(),1.65)&&m.hasLineOfSight(q)&&hit(q,10,false))solved=false;
            recover(solved,solved?46:24);
        }
    }
    // Keep vanilla poison timing, cures and immunities. Raising the amplifier
    // instead would change pulse timing and interact with the mist's direct hits.
    private static final class MistPoison extends MobEffectInstance {
        private boolean fromMist=true;
        private boolean pulsing;
        MistPoison(){super(MobEffects.POISON,40);}
        @Override public boolean update(MobEffectInstance next){
            int oldLevel=getAmplifier(),oldTicks=getDuration();
            boolean changed=super.update(next);
            if(oldLevel!=getAmplifier()||oldTicks!=getDuration())fromMist=next instanceof MistPoison;
            return changed;
        }
        @Override public boolean tick(LivingEntity victim,Runnable onChanged){
            pulsing=fromMist;
            try { return super.tick(victim,onChanged); }
            finally { pulsing=false; }
        }
    }
    // 1.21 applies the pulse in PoisonMobEffect, not the instance. Only change
    // the native poison hit synchronously dispatched by this specific instance.
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void mistDamage(LivingIncomingDamageEvent event) {
        if(!event.getSource().is(NeoForgeMod.POISON_DAMAGE)) return;
        var victim=event.getEntity();
        if(victim.getEffect(MobEffects.POISON) instanceof MistPoison mist && mist.pulsing)
            event.setAmount(Math.clamp(victim.getHealth()-1f,0f,2f));
    }
    private void beast(int t,boolean main){
        if(!main){
            if(t!=30)return;
            var a=m.position();
            var end=a.add(flat(m.mark().subtract(a)).normalize().scale(6));
            for(var q:victims())if(q.getY()<=m.getY()+.45&&strip(q,a,end,1))hit(q,16,false);
            m.sound(SoundEvents.ROOTED_DIRT_BREAK,.7f);recover(false,25);return;
        }
        if(t!=26&&t!=46&&t!=64)return;
        m.sound(t==46?SoundEvents.RAVAGER_ATTACK:SoundEvents.FIRE_EXTINGUISH,t==26?.6f:1.2f);
        for(var q:victims()){
            if(t==46&&q.getY()<=m.getY()+.45&&exposed(q,m.position(),4.5)){
                if(hit(q,12,false)){
                    if(m.progress()==0){m.anchor(0,q.position());m.progress(1);m.heal(6);}
                    solved=false;
                }
            }else if(exposed(q,m.mark(),2.75)&&m.hasLineOfSight(q)&&hit(q,6,false)){
                q.addEffect(new MistPoison(),m);
                solved=false;
            }
        }
        if(t==64)recover(solved,solved?54:30);
    }
    private void clearPins(){pins.forEach(GarrisonPin::discard);pins.clear();}
    void cleanup(){
        clearPins();bolts.forEach(GarrisonBolt::discard);bolts.clear();friend=null;walk=null;webHits.clear();
    }
}
