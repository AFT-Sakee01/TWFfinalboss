package dev.twf.finalboss.boss;

import com.mojang.math.Axis;
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;
import static dev.twf.finalboss.boss.PatternGeometry.trajectory;

/** The server sends launch and impact coordinates. Everything between them is visual, including the steeds. */
final class SpiritTrail {
    private record Flight(Fx.Path path,long start,CastleBarrage.Plan sweep) {}
    private record Outside(Fx.Scene scene,Flight flight) {}
    private static final Deque<Outside> exterior=new ArrayDeque<>();
    private record Ember(Vec3 p,Vec3 v,int color,long start,int life) {}
    private static final Deque<Flight> flights=new ArrayDeque<>();
    private static final Deque<Ember> embers=new ArrayDeque<>();
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final int CYAN=0x60eaff,VIOLET=0xa269ff;
    private static final RiderWake wake=new RiderWake();
    private static long birth;
    private static Fx.Scene stage;
    private static long received;
    private static float fade;
    private static int power;
    private static Vec3 lastTip;
    private static int lastOwner;

    // Only the four floating labels generated at the centre of the sealed gazebo.
    private static Vec3 activeRoof() {
        Vec3 roof=KnightRequiem.roof();
        if(roof==null && stage!=null && (stage.occupied() & Fx.Scene.CASTLE_ROOF)!=0 && !stage.sites().isEmpty())
            roof=stage.sites().get(0);
        return roof;
    }
    static boolean gazeboLabel(Display.TextDisplay display) {
        Vec3 roof=activeRoof();
        if(roof==null || display.renderState()==null || display.textRenderState()==null
                || display.renderState().billboardConstraints()!=Display.BillboardConstraints.VERTICAL
                || !display.level().dimension().location().toString().equals("twilightforest:twilight_forest")) return false;
        Vec3 v=display.position().subtract(roof);
        if(v.horizontalDistanceSqr()>.01) return false;
        return switch(display.textRenderState().text().getString()) {
            case "Final Castle WIP." -> Math.abs(v.y-2.3)<.02;
            case "Join our Discord server to" -> Math.abs(v.y-1.3)<.02;
            case "follow development of the mod:" -> Math.abs(v.y-1)<.02;
            case "discord.experiment115.com" -> Math.abs(v.y-.7)<.02;
            default -> false;
        };
    }
    static boolean gazeboLabel(net.minecraft.world.entity.decoration.ArmorStand e) {
        Vec3 roof=activeRoof();
        if(roof==null || !e.isMarker() || !e.isInvisible() || !e.isNoGravity() || !e.isCustomNameVisible()) return false;
        Vec3 v=e.position().subtract(roof);
        if(v.horizontalDistanceSqr()>.01) return false;
        return Math.abs(v.y-.7)<.02 || Math.abs(v.y-1)<.02 || Math.abs(v.y-1.3)<.02 || Math.abs(v.y-2.3)<.02;
    }
    static void clear() {
        KnightAudio.clear();
        stage=null;fade=0;power=0;lastTip=null;
        flights.clear();exterior.clear();embers.clear();wake.clear();AstralSky.clear();
    }
    static void exterior(Fx.Exterior packet,long tick) {
        Fx.Scene context=packet.frame().scene();
        if(context==null) return;
        if(context.radius()==0) {
            exterior.removeIf(v->v.scene.owner()==context.owner());
            return;
        }
        if(context.sites().isEmpty()) return;
        for(var path:packet.frame().paths()) {
            var plan=path.kind()==Fx.Cue.VOLLEY?null:CastleBarrage.plan(context,path);
            if(exterior.size()>=64) exterior.removeFirst();
            exterior.addLast(new Outside(context,new Flight(path,tick-packet.age(),plan)));
        }
    }

    static void receive(Fx.Frame frame,long tick) {
        var update=frame.scene();
        if (update!=null) {
            if (stage!=null && stage.owner()!=update.owner()) clear();
            if (update.radius()==0) {
                stage=null; lastTip=null; wake.clear();
                // Death can close the arena on the next tick. Finish the already landed strike.
                flights.removeIf(f->f.path.kind()!=Fx.Cue.VERDICT);
            }
            else { stage=update; received=tick; }
        }
        KnightAudio.frame(frame,tick);
        for (var path:frame.paths()) {
            if (path.kind()==Fx.Cue.HORSE && path.duration()==1)
                flights.removeIf(old->old.path.kind()==Fx.Cue.HORSE && old.path.duration()==1);
            boolean sweep=path.kind()==Fx.Cue.SWEEP || path.kind()==Fx.Cue.THUNDER_SWEEP;
            if(sweep && (stage==null || stage.sites().isEmpty())) continue;
            if (flights.size()>=96) flights.removeFirst();
            flights.addLast(new Flight(path,tick,sweep?CastleBarrage.plan(stage,path):null));
            if(sweep || path.kind()==Fx.Cue.VERDICT) continue;
            if (path.kind()==Fx.Cue.IMPACT) scatter(path.to(),path.color(),tick,26,.33);
            else if (path.kind()!=Fx.Cue.CRASH && path.duration()>2) scatter(path.from(),path.color(),tick,5,.13);
        }
        for (var shape:frame.shapes())
            if(shape.kind()==Fx.Kind.BURST) scatter(shape.a(),shape.color(),tick,23,.31);
    }
    static void tick(long now) {
        if(stage!=null && now-received>38) { stage=null; lastTip=null; }
        KnightAudio.tick(stage,now);
        var level=Minecraft.getInstance().level;
        if(stage!=null && level!=null && KnightVisuals.CASTLE.get()
                && level.getEntity(stage.owner()) instanceof ApocalypseKnight k) wake.tick(k,now);
        else wake.clear();
        boolean echo=EchoClient.active();
        fade=Mth.clamp(fade+(stage!=null || echo || KnightRequiem.sky(now)?.095f:-.08f),0,1);
        if(echo) power=4;
        else if(KnightRequiem.sky(now)) power=Celestial.STARS;
        else if(stage!=null) power=stage.power();
        if(fade<=0) AstralSky.clear();
        embers.removeIf(p->now-p.start>p.life);
        flights.removeIf(p->expired(p,now));
        exterior.removeIf(v->expired(v.flight,now));
    }
    private static boolean expired(Flight p,long now) {
        return now-p.start>p.path.duration()+switch(p.path.kind()) {
            case SHELL -> 21;
            case VOLLEY -> SpearFlight.END-SpearFlight.CROSS;
            case HORSE,RETURN -> 16;
            case CRASH,VERDICT -> 0;
            default -> 10;
        };
    }
    static void sky(net.neoforged.neoforge.client.event.RenderLevelStageEvent e,float time) {
        if(fade>0 && KnightVisuals.SKY.get()) AstralSky.draw(e,time,power,fade);
    }
    static boolean alive() { return stage!=null||!exterior.isEmpty()||!flights.isEmpty()||!embers.isEmpty()||EchoClient.storm()!=null; }
    private static void scatter(Vec3 p,int rgb,long tick,int count,double speed) {
        int cap=KnightVisuals.SPARKS.get();
        if (cap<=0) return;
        double spin=++birth*1.414;
        for(int j=0;j<count;j++) {
            double a=spin+j*2.39996,v=speed*(.4+.6*abs(cos(spin+j*5.7)));
            var move=new Vec3(cos(a)*v,(.28+abs(sin(j*2.1)))*speed,sin(a)*v);
            while(embers.size()>=cap) embers.removeFirst();
            embers.addLast(new Ember(p,move,rgb,tick,10+(j*7%14)));
        }
    }
    static void draw(KnightClient.Mesh m,Radiance g,long now,float partial) {
        float time=now+partial;
        var storm=EchoClient.storm();
        if(storm!=null) ForestStorm.draw(g,storm,EchoClient.clock(partial),partial);
        if(stage!=null) {
            scene(m,g,time);
            var range=RangeClient.stats;
            if(range!=null && range.entity()==stage.owner())
                RangeArt.draw(m,g,stage,time,range.state()==RangeStats.IDLE || range.state()==RangeStats.DONE);
            var level=Minecraft.getInstance().level;
            if(level!=null && level.getEntity(stage.owner()) instanceof ApocalypseKnight k) {
                knight(g,k,partial);
                if(KnightVisuals.CASTLE.get()) {
                    wake.draw(g,stage,k,now,partial);
                    CastleArts.draw(m,g,stage,k,partial);
                }
            }
        }
        boolean castle=stage!=null && !stage.sites().isEmpty() && KnightVisuals.CASTLE.get();
        for(var outside:exterior) {
            Flight f=outside.flight;
            spears(m,g,outside.scene,f,now-f.start+partial,time);
        }
        for (var f:flights) {
            double age=now-f.start+partial;
            if(f.path.kind()==Fx.Cue.VERDICT) {
                JudgementArt.draw(m,g,f.path,age);
                continue;
            }
            if(f.sweep!=null || f.path.kind()==Fx.Cue.VOLLEY) {
                if(stage!=null) spears(m,g,stage,f,age,time);
                continue;
            }
            if(castle) {
                CastleFlanks.draw(m,g,stage,f.path,age,time);
                CastleResonance.draw(m,g,stage,f.path,age,time);
                CastleArts.path(m,g,stage,f.path,age,time);
                CastleBatteries.path(m,g,stage,f.path,age,time);
            }
            flight(m,g,f.path,age,time);
        }
        for (var s:embers) {
            ember(g,s.p.subtract(g.eye),s.v,s.color,now-s.start+partial,s.life);
        }
    }

    static void ember(Radiance g,Vec3 origin,Vec3 velocity,int color,double t,int life) {
        if(t>=life || g.gpu!=null && g.gpu.ember(origin,velocity,color,t,life,g.decay)) return;
        double drag=pow(.936,t), slide=(1-drag)/.064;
        Vec3 p=origin.add(velocity.scale(slide)).add(0,-.236*(t-slide),0);
        if (p.lengthSqr()<.8 || p.y<origin.y-.42) return;
        double heat=pow(1-t/life,g.decay);
        Vec3 step=velocity.scale(drag).add(0,-.236*(1-drag),0);
        g.beam(p,p.subtract(step.scale(1.5)),.076,color,heat);
        g.disc(p,.21,color,heat*.6);
    }
    private static void scene(KnightClient.Mesh m,Radiance g,float time) {
        if((stage.occupied()&Fx.Scene.AIRBORNE)!=0) return;
        for(int i=0;i<stage.sites().size();i++) {
            // The south relay is part of the same stone roof. Its actual
            // battlements outline the floor without a second floating square.
            if(i==0 || i==5 && (stage.occupied()&Fx.Scene.CASTLE_ROOF)!=0) continue;
            var p=stage.sites().get(i).subtract(g.eye).add(0,.065,0);
            boolean occupied=(stage.occupied() & 1<<i)!=0;
            if(i>0 && i<=4) m.cage(p,stage.radius(i)+.46,occupied?0xffe4a1ff:0xff9661e7);
            if(i>0&&!occupied) continue;
            double r=stage.radius(i)+.38;
            for(int d:new int[]{-1,1}) {
                Vec3 a=p.add(d*r,0,d*r),b=p.add(-d*r,0,d*r),c=p.add(d*r,0,-d*r);
                m.beam(a,b,.075,0xdc8662de);m.beam(a,c,.075,0xdc8662de);
                g.beam(a,b,.22,VIOLET,.36);g.beam(a,c,.22,VIOLET,.36);
                for(var point:new Vec3[]{a,b}) {
                    g.star(point.add(0,.38+.12*sin(time*.11),0),.28,CYAN,.8);
                    g.beam(point,point.add(0,.94,0),.12,VIOLET,.9);
                }
            }
        }
    }
    // Echo only expired spiral bullets. At 1.5 radii they have cleared even a square corner.
    static void outerStars(Radiance g,Vec3 center,int radius,double tick) {
        if(stage==null || !KnightVisuals.CASTLE.get()) return;
        double fade=Math.min(1,Math.max(0,(RangedCast.spiralEnd(radius)-tick)/10));
        for(int wave=0;wave<RangedCast.STAR_WAVES;wave++) {
            double t=tick-RangedCast.starLaunch(wave)-3*radius;
            if(t<=0 || t>=29) continue;
            // The entire live pattern is rendered in Conjuration. Only a quarter of the
            // harmless skyward continuations need long trails on a full-size roof.
            int stride=radius>18?4:2;
            for(int lane=wave%stride;lane<RangedCast.starLanes(radius);lane+=stride) {
                double angle=RangedCast.petalAngle(wave,lane,radius,3*radius);
                int tint=RangedCast.reverse(wave)?0xffc553:wave%2==0?CYAN:VIOLET;
                Vec3 star=ascending(center,angle,radius,t);
                double brightness=fade*CastleFlanks.visibility(g,star)*Math.min(1,t/5)*Math.min(1,(29-t)/8);
                if(brightness<.02) continue;
                Vec3 last=star;
                double light=brightness*CastleFlanks.clear(stage,star.add(g.eye),1.6);
                if(light<.01) continue;
                g.star(star,1.03+t*.032,tint,light*.87);
                g.disc(star,.47,0xefffff,.99*light);
                for(int j=1;j<=7;j++) {
                    Vec3 next=ascending(center,angle,radius,Math.max(0,t-1.12*j));
                    double opacity=light*(1-j/8.);
                    if (CastleFlanks.clear(stage,next.add(g.eye),1.6)<.95) break;
                    g.beam(last,next,.39,tint,.79*opacity);
                    g.beam(last,next,.081,0xeaffff,.86*opacity);
                    last=next;
                }
            }
        }
    }
    private static Vec3 ascending(Vec3 center,double angle,int radius,double tick) {
        double r=1.5*radius+RangedCast.STAR_SPEED*tick+tick*tick*.057;
        double turn=angle+.00095*tick*tick;
        return center.add(r*Math.cos(turn),1+tick*tick*.057,r*Math.sin(turn));
    }

    private static void knight(Radiance g,ApocalypseKnight k,float partial) {
        Vec3 foot=k.getPosition(partial).subtract(g.eye);
        float time=k.tickCount+partial;
        int tint=switch(k.aspect()){case 1->0xffb251;case 2->CYAN;default->0xb387ff;};
        if (lastOwner!=k.getId()) {lastOwner=k.getId(); lastTip=null;}
        float yaw=Mth.rotLerp(partial,k.yRotO,k.getYRot());
        var rig=WeaponPose.rig(k,time);
        Vec3 tip=rig.world(rig.point(),foot,yaw);
        boolean turning=KnightTransit.active(k.motion()) && KnightTransit.kind(k.motion())==KnightTransit.SHIFT;
        if(!k.broken()) {
            g.star(tip,.18+.32*rig.flight(),tint,.96);
            if(k.motion()==14 && stage!=null && !stage.sites().isEmpty())
                ClockBlade.feed(g,tip,stage.sites().get(0).subtract(g.eye),k.motionTime(time));
            if (k.motion()==5 && k.motionTime(time)>=PatternGeometry.SWEEP_START) {
                Vec3 prev=tip;
                for(int i=1;i<=20;i++) {
                    double d=i*.24;
                    float sample=k.motionTime(time)-(float)d;
                    if(sample<PatternGeometry.SWEEP_START) break;
                    Vec3 next=WeaponPose.point(foot,yaw,time-(float)d,false,5,sample);
                    g.beam(prev,next,.46,tint,1.25*(1-i/21.));
                    g.beam(prev,next,.11,0xfffcff,1.1*(1-i/21.));
                    g.beam(foot.add(0,2.2,0).lerp(prev,.71),prev,.52,tint,.084);
                    prev=next;
                }
            }
            var absolute=tip.add(g.eye);
            if (!turning && lastTip!=null && lastTip.distanceToSqr(absolute)<16) g.beam(lastTip.subtract(g.eye),tip,.22,tint,.85);
            lastTip=absolute;
        } else lastTip=null;
        // The short flank flames rotate with the saddle as the horse rears,
        // rolls and folds. The longer wake stays in world space behind it.
        g.disc(rig.world(new Vec3(0,2.47,0),foot,yaw),1.24,tint,.20);
        g.disc(rig.world(new Vec3(.89,1.95,0),foot,yaw),.79,CYAN,.38);
        for (int j:new int[]{-1,1}) {
            var p=rig.world(new Vec3(-.9,1.51,.38*j),foot,yaw);
            for(int i=1;i<=11;i++) {
                double f=i/11.;
                var q=rig.world(new Vec3(-.9-1.65*(1+rig.flight())*f,1.51+f*.34+.16*f*cos(j*f*8-time*.24),
                        j*(.38+.20*sin(f*5-time*.13))),foot,yaw);
                g.beam(p,q,.21*(1-f),j==1?VIOLET:CYAN,.54*(1-f));p=q;
            }
        }
        if (!k.flying()) g.pool(foot.add(0,.08,0),1.65,CYAN,.28);
    }

    // Match the projected shadow to its own sun or moon, including simultaneous satellite decks.
    static Vec3 emitter(Vec3 midpoint,boolean lunar) {
        Fx.Cue type=lunar?Fx.Cue.LUNAR:Fx.Cue.SOLAR;
        Vec3 result=null;
        double best=24*24;
        for (var f:flights) if(f.path.kind()==type) {
            double d=f.path.to().distanceToSqr(midpoint);
            if(d<best) { result=f.path.to(); best=d; }
        }
        return result;
    }

    private static void spears(KnightClient.Mesh m,Radiance g,Fx.Scene scene,Flight f,double age,float time) {
        if(f.sweep!=null) {
            if(age<f.path.duration()) CastleRain.draw(g,f.sweep,age);
            return;
        }
        Fx.Path path=f.path;
        int launch=SpearFlight.release(path);
        double t=SpearFlight.clock(SpearFlight.crossing(path),age-launch);
        if(t>=SpearFlight.END) return;
        CastleFlanks.volley(m,g,scene,path,t,time);
        double advance=SpearFlight.advance(scene.radius(),t);
        Vec3 offset=SpearFlight.front(path).scale(advance).add(0,SpearFlight.LIFT,0).subtract(g.eye);
        Vec3 a=path.from().add(offset), b=path.to().add(offset);
        if(t<0) {
            var row=new Fx.Shape(Fx.Kind.SPEARS,a,b,path.color(),.06+.94*age/launch);
            Conjuration.draw(m,g,row,a,b,time,1);
        } else Conjuration.flyingVolley(m,g,a,b,path.color(),time,advance,SpearFlight.fade(t));
    }

    private static void flight(KnightClient.Mesh m,Radiance g,Fx.Path shot,double age,float time) {
        var kind=shot.kind();
        int color=shot.color(),ttl=shot.duration();
        double u=min(1,age/ttl), fade=pow(max(0,1-max(0,age-ttl)/8),g.decay);
        if (kind==Fx.Cue.SHELL && age>=ttl) {
            if (age>=ttl+20) return;
            fade=1;
        }
        if(fade<.005 && kind!=Fx.Cue.HORSE && kind!=Fx.Cue.RETURN) return;
        Vec3 a=shot.from().subtract(g.eye),b=shot.to().subtract(g.eye);
        if (min(a.lengthSqr(),b.lengthSqr())>180*180) return;
        switch(kind) {
            case RETURN -> {
                KineticWake.trail(g,Fx.Cue.DRAW,a,b,color,age,ttl,fade);
                GroundImpact.draw(m,g,a,b,color,age-1,12);
                return;
            }
            case CRASH -> {
                GroundImpact.draw(m,g,a,b,color,age,ttl);
                return;
            }
            case HOOF -> {
                if(stage==null || age>=ttl) return;
                int launch=PatternGeometry.wallLaunch(true)-PatternGeometry.WALL_FORM;
                double advance=PatternGeometry.wallTravel(stage.radius(),ttl-launch,age-launch);
                Vec3 offset=new Vec3(0,.079,advance);
                double charge=-(age<launch?.06+.94*age/launch:1.2+advance);
                var row=new Fx.Shape(Fx.Kind.SPEARS,a,b,color,charge);
                Conjuration.draw(m,g,row,a.add(offset),b.add(offset),time,1);
                return;
            }
            case STAMP,HORSE -> {
                boolean hold=kind==Fx.Cue.STAMP;
                if (hold && age>=ttl || ttl==1&&age>=2) return;
                var pos=hold?a:a.lerp(b,u);
                var front=b.subtract(a).multiply(1,0,1).normalize();
                if(front.lengthSqr()<.1) front=new Vec3(1,0,0);
                if (!hold && ttl>1) KineticWake.hooves(m,g,a,b,front,color,age,ttl);
                double intensity=hold?min(1,u*3):ttl==1?1:fade;
                horse(m,g,pos,front,hold?time*.53f:time*1.48f,color,intensity,hold);
                return;
            }
            case IMPACT -> {
                g.star(b,1.55+u*.86,color,fade*(1-.85*u));
                g.ring(b.add(0,.08,0),.18+u*2.68,.25,color,(1-u)*.94);
                return;
            }
            case SHOCK,HOLLOW -> {
                boolean outer=kind==Fx.Cue.HOLLOW;
                double r=max(.01,outer?3+(a.distanceTo(b)-3)*u:a.distanceTo(b)*u);
                if (outer) {
                    g.ring(a.add(0,.135,0),3,.22,color,fade*.88);
                    for(int j=0;j<32;j++) {
                        double theta=j*PI/16+time*.038;
                        Vec3 start=a.add(cos(theta)*3,.14,sin(theta)*3);
                        g.beam(start,a.add(cos(theta)*r,.31,sin(theta)*r),.21,color,fade*.39);
                    }
                }
                g.ring(a.add(0,.16,0),r,.64,color,fade*.84);
                g.ring(a.add(0,.24,0),r*.95,.12,0xffefff,fade);
                for(int j=0;j<16;j++) {
                    double theta=j*PI/8+u*.55;
                    Vec3 pt=a.add(cos(theta)*r,.06,sin(theta)*r);
                    g.beam(pt,pt.add(0,(j%2==0?.8:.43)*(1-u),0),.21,color,fade);
                }
                return;
            }
            case RIFT,SOLAR,LUNAR -> {
                double rise=min(1,age/min(8,ttl*.3));
                if (age<12) {
                    Vec3 tip=a.lerp(b,rise);
                    g.beam(a,tip,.52,color,1.-age/12.); g.star(tip,.94,color,1.-age/12.);
                }
                if(rise>=.9) celestial(g,b,kind,time,fade*min(1,(age-ttl)*-.18+.16),color);
                return;
            }
            case LINK -> {
                Vec3 tip=a.lerp(b,min(1,u*4)),prev=a;
                Vec3 normal=b.subtract(a).cross(UP).normalize();
                for(int i=1;i<=14;i++) {
                    double v=i/14.;
                    var p=a.lerp(tip,v).add(normal.scale(sin(PI*v)*sin(time*1.9+i*41)*.185));
                    g.beam(prev,p,.24,color,fade*.78);
                    prev=p;
                }
                g.beam(a,tip,.079,0xeaffff,fade);
                g.star(tip,.47,color,fade);
                return;
            }
            default -> {}
        }
        if (age<6 && kind!=Fx.Cue.PLUNGE) g.star(a,.98,color,(6-age)*.2);
        Vec3 head=trajectory(kind,a,b,u);
        KineticWake.trail(g,kind,a,b,color,age,ttl,fade);
        if (kind==Fx.Cue.PLUNGE) return;
        if (kind==Fx.Cue.DART || kind==Fx.Cue.HEAVY_DART) {
            if (age<ttl) KineticWake.dart(m,g,head,b.subtract(a).normalize(),kind==Fx.Cue.HEAVY_DART,color);
            return;
        }
        if (kind==Fx.Cue.BOUNCE && age<ttl || kind==Fx.Cue.SHELL) {
            boolean shell=kind==Fx.Cue.SHELL;
            double radius=shell?.34:.29;
            double charge=shell && age>=ttl ? (age-ttl)/20. : 0;
            m.box(head.x,head.y,head.z,radius,radius,radius,0xfa000000|color);
            g.disc(head,.87+charge*.51,color,.64);
            for(int side:new int[]{-1,1}) {
                Vec3 orbit=head.add(0,side*(.14+.064*sin(time*.57)),0);
                double r=radius*(1.62+.15*cos(time*.6));
                g.ring(orbit,r,.13,shell?0xffde86:VIOLET,.97);
                double rot=time*.53*side;
                g.star(orbit.add(r*cos(rot),0,r*sin(rot)),.27,0xfffaff,.96);
            }
            if (age<ttl && u>.48) {
                // The moving shadow follows the shell. Its rim reaches the damage radius on contact.
                Vec3 shadow=new Vec3(head.x,b.y-(shell?.40:.30),head.z);
                double f=(u-.48)/.52;
                g.pool(shadow,(shell?2:1.8)*f,color,.4*f);
                g.ring(shadow,(shell?2:1.8)*f,.19,color,.85*f);
            }
        }
        if (kind==Fx.Cue.PIN && age<ttl) {
            double t0=max(0,u-.012),t1=min(1,u+.012);
            Vec3 axis=trajectory(kind,a,b,t1).subtract(trajectory(kind,a,b,t0)).normalize();
            Conjuration.pin(m,g,head,axis,color,time,fade);
            Vec3 at=b.add(0,.08,0);
            g.beam(head,at,.14,color,.72*u);
            for(int i=0;i<6;i++) {
                double q=i*PI/3+u*3;
                Vec3 rim=at.add(1.5*cos(q),0,1.5*sin(q));
                g.beam(rim,rim.lerp(head,.14),.113,color,u*.94);
                g.star(rim,.22,color,u);
            }
        }
        if (kind==Fx.Cue.SHIELD && age<ttl) {
            var orb=new Fx.Shape(Fx.Kind.ORB,head,null,color,.89);
            Conjuration.draw(m,g,orb,head,null,time,fade);
        }
        if (age<ttl) {
            g.star(head,kind==Fx.Cue.DRAW?.34:.57,color,fade);
            if (kind==Fx.Cue.WAVE) {
                var n=b.subtract(a).cross(UP).normalize();
                var dir=b.subtract(a).normalize();
                for(int s:new int[]{-1,1}) {
                    Vec3 point=head;
                    for(int i=1;i<=8;i++) {
                        var tip=head.add(n.scale(s*i*.28)).subtract(dir.scale(i*i*.014)).add(0,.004*i*i,0);
                        g.beam(point,tip,.32,color,1.15-i*.10);point=tip;
                    }
                }
            }
        } else if(kind!=Fx.Cue.DRAW) {
            g.disc(b,1.1,color,.57*fade);
            g.star(b,.56,color,fade);
        }
    }
    private static void celestial(Radiance g,Vec3 c,Fx.Cue kind,float t,double fade,int col) {
        if(fade<=0) return;
        boolean rift=kind==Fx.Cue.RIFT,moon=kind==Fx.Cue.LUNAR;
        double radius=rift?1.16:1.86;
        Vec3 left=rift?g.left:moon?new Vec3(0,0,1):new Vec3(1,0,0);
        Vec3 up=rift?g.up:UP;
        for(int i=0;i<48;i++) {
            double theta=i*PI/24+(moon?.47:t*.027);
            var dir=left.scale(cos(theta)).add(up.scale(sin(theta)));
            var p=c.add(dir.scale(radius));
            var q=c.add(left.scale(radius*cos(theta+PI/24))).add(up.scale(radius*sin(theta+PI/24)));
            double weight=moon?max(0,sin(i*PI/32)):.3;
            if(moon && i>32) continue;
            g.beam(p,q,weight+.05,col,fade);
            if (i%3==0 && !moon) {
                var end=p.add(dir.scale((i%6==0?.66:.32)+.09*sin(t*.38+i)));
                g.beam(p,end,.17,col,fade);g.star(end,.19,col,fade*.9);
            }
        }
        if(rift) {
            g.disc(c,radius*1.5,col,fade*.38);
            g.star(c,.64,0xce8cff,fade);
        }
    }

    static void horse(KnightClient.Mesh m,Radiance g,Vec3 p,Vec3 front,float t,int rgb,double alpha,boolean hold) {
        alpha*=min(1,max(0,(p.length()-.62)*.66));
        if (alpha<=.01) return;
        Vec3 flank=front.cross(UP);
        double stride=sin(t*.42);
        m.p.pushPose();
        m.p.translate(p.x,p.y+.11+.076*stride,p.z);
        m.p.mulPose(Axis.YP.rotation((float)-atan2(front.z,front.x)));
        float scale=(float)(hold?.94+.12*alpha:1.09);
        m.p.scale(scale,scale,scale);
        m.ghost=(float)alpha;
        Warhorse.draw(m,t,true,false);
        m.ghost=0;
        m.p.popPose();
        g.pool(p.add(0,.09,0),1.75,rgb,.68*alpha);
        g.disc(p.add(0,1.34,0),1.86,CYAN,.34*alpha);
        g.disc(p.add(front.scale(1.6)).add(0,2.22,0),.92,CYAN,.52*alpha);
        for (int i=0;i<7;i++) {
            int side=i%2==0?1:-1;
            Vec3 root=p.add(front.scale(.22-i*.16)).add(flank.scale(.38*side)).add(0,1.17+.15*i,0),prev=root;
            for(int j=1;j<=12;j++) {
                double u=j/12.;
                Vec3 v=root.subtract(front.scale(u*(hold?1.84:4+i*.39)))
                        .add(flank.scale(.23*u*sin(j*.75+i+t*.23))).add(0,u*(.4*sin(j*.53+i+t*.32)-.45),0);
                g.beam(prev,v,(.36-.26*u),i%3==0?CYAN:VIOLET,alpha*(1-u));
                prev=v;
            }
        }
        for(int i=0;i<10;i++) {
            double u=((t*.07+i*.1)%1);
            var s=p.add(flank.scale(cos(i*37)*.75)).subtract(front.scale(u*3.4)).add(0,.15+u*.6*abs(sin(i*.51)),0);
            g.star(s,.16,CYAN,alpha*(1-u));
        }
    }
}
