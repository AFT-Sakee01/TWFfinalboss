package dev.twf.finalboss.boss;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Steering for the local demonstration target. It only reads the same cues
 * sent to a spectator. The server still locks and scores the real player. */
final class DemoDodge {
    private static final Vec3 UP=new Vec3(0,1,0);
    private Vec3 centre,gate,escape,diagonal;
    private AABB field;
    private int radius,move,age,gateAge,ending=-100,leg=-1;
    private Fx.Frame cues=new Fx.Frame(java.util.List.of());
    private Vec3 last=Vec3.ZERO;

    void receive(Fx.Frame frame) {
        if(frame.scene()!=null && !frame.scene().sites().isEmpty()) {
            centre=frame.scene().sites().get(0);
            radius=frame.scene().radius();
        }
        cues=frame;
        for(var s:frame.shapes()) {
            if(s.kind()==Fx.Kind.LAST_STAND) ending=(int)s.width();
            if(s.kind()==Fx.Kind.LAST_FIELD) field=new AABB(s.a(),s.b());
        }
    }
    private static Vec3 flat(Vec3 v) { return v.multiply(1,0,1); }
    private static Vec3 limit(Vec3 v,double cap) {
        return v.lengthSqr()>cap*cap?v.normalize().scale(cap):v;
    }
    private static double lane(double x,double[] gaps) {
        double best=0,d=Double.MAX_VALUE;
        for(double gap:gaps) if(abs(x-gap)<d) { best=gap; d=abs(x-gap); }
        return best;
    }
    private Vec3 ground(Player p,ApocalypseKnight k) {
        Vec3 pos=p.position(), off=flat(pos.subtract(centre));
        double r=min(16,radius-2), cruise=r*.69;
        Vec3 outward=off.lengthSqr()<.01?new Vec3(0,0,1):off.normalize();
        Vec3 tangent=outward.cross(UP);
        Vec3 stride=tangent.scale(.29).add(outward.scale(Mth.clamp((cruise-off.length())*.14,-.27,.27)));
        if(move==17) return Vec3.ZERO;
        if(move==1 || move==2 || move==101) {
            boolean cross=move==101, side=cross && age>=PatternGeometry.CROSS_PASS;
            int t=cross?age%PatternGeometry.CROSS_PASS:age;
            double[] gaps=PatternGeometry.gaps(radius);
            double axis=side?off.z:off.x, along=side?-off.x:off.z;
            if(cross && radius>=20 && t>PatternGeometry.CROSS_LAUNCH+
                    (int)((along+radius)*SpearFlight.CROSS/(2*radius)))
                gaps=PatternGeometry.trailingGaps(radius,gaps);
            double x=Mth.clamp(lane(axis,gaps)-axis,-.34,.34);
            double z=Mth.clamp((5-along)*.06,-.2,.2);
            return side?new Vec3(-z,0,x):new Vec3(x,0,z);
        }
        if(move==4 || move==104 || move==19 || move==18 || move==7 || move==107) {
            if(escape==null || move==19 && age==26) {
                Vec3 incoming=flat(pos.subtract(k.position())).normalize();
                Vec3 side=incoming.lengthSqr()<.01?tangent:incoming.cross(UP);
                if(side.dot(off)>.1) side=side.reverse();
                escape=side.scale(.38);
            }
            stride=escape;
        } else if(move==5 || move==6 || move==12) {
            Vec3 away=flat(pos.subtract(k.position()));
            if(away.length()<6) stride=away.lengthSqr()<.01?tangent.scale(.35):away.normalize().scale(.35);
        } else if(move==3) stride=new Vec3(0,0,off.z>0?-.33:.33);
        else if(move==14 || move==305) stride=tangent.scale(-.35).subtract(outward.scale(.06*(off.length()-6)));
        else if(move==0 && k.rest()>0) {
            Vec3 d=flat(k.position().subtract(pos));
            stride=d.length()>3?d.normalize().scale(.28):d.length()<2?d.normalize().scale(-.2):Vec3.ZERO;
        }
        // Steer before reaching a battlement. Check the actual blocks even on modified roofs.
        Vec3 best=Vec3.ZERO;
        double score=-1e6;
        for(int i=0;i<12;i++) {
            Vec3 v=stride.yRot((float)(i*PI/6));
            Vec3 edge=off.add(v.scale(5));
            if(max(abs(edge.x),abs(edge.z))>r && edge.lengthSqr()>off.lengthSqr()) continue;
            var box=p.getBoundingBox().move(v.scale(2));
            if(!p.level().noCollision(p,box) || p.level().noCollision(p,box.move(0,-.55,0))) continue;
            double cost=v.dot(stride)*8+v.dot(last)-max(0,edge.length()-r)*.3;
            for(var s:cues.shapes()) {
                if(s.kind()==Fx.Kind.RUNNER && PatternGeometry.segment(pos.add(v.scale(4)),s.a(),s.b())<1.55) cost-=4;
                if((s.kind()==Fx.Kind.SIGIL || s.kind()==Fx.Kind.ORB) &&
                        flat(s.a().subtract(pos.add(v.scale(4)))).lengthSqr()<5) cost-=3;
            }
            if(cost>score) {score=cost; best=v;}
        }
        return best;
    }

    private Vec3 air(Player p,ApocalypseKnight k,boolean finale) {
        Vec3 pos=p.getBoundingBox().getCenter(),off=pos.subtract(centre);
        Vec3 outward=flat(off).normalize();
        if(outward.lengthSqr()<.01) outward=new Vec3(0,0,1);
        Vec3 tangent=outward.cross(UP);
        double radius=finale?52:16;
        double height=finale?28:14;
        Vec3 wish=tangent.scale(finale?1.22:.58)
                .add(outward.scale(Mth.clamp((radius-off.horizontalDistance())*.11,-.65,finale?1.3:.6)))
                .add(0,Mth.clamp((height+5*sin(p.tickCount*.054)-off.y)*.14,-.65,.84),0);
        boolean guided=false;
        if(gateAge>0) gateAge--;
        for(var s:cues.shapes()) if(s.kind()==Fx.Kind.SKY_GATE) {
            gate=s.b();
            gateAge=move==601 || move==701?9:5;
        }
        if(gateAge>0 && !finale) {
            wish=limit(gate.subtract(pos),.76);
            guided=true;
        } else if(move==602 || move==702) {
            int next=age<(move==602?64:66)?0:1;
            if(next!=leg) {
                leg=next;
                double sign=off.y>18?-1:1;
                diagonal=pos.add(next==0?0:off.x>0?-4.2:4.2,4.2*sign,next==1?0:off.z>0?-4.2:4.2);
            }
            wish=limit(diagonal.subtract(pos),.68);
            guided=true;
        } else if(move==610 || move==712) {
            if(escape==null) {
                Vec3 side=flat(pos.subtract(k.position())).normalize().cross(UP);
                escape=side.scale(.74).add(0,off.y>18?-.41:.41,0);
            }
            wish=age>26?escape.reverse():escape;
        } else if(move==608 || move==708) {
            int beat=age%(move==608?48:36);
            wish=beat<=(move==608?16:12)?tangent.scale(.67):UP.scale(off.y>21?-.58:.62);
        }
        if((finale && ending<0) || (off.y<6 && !guided))
            wish=wish.add(0,max(.65,.95-wish.y),0);
        Vec3 best=Vec3.ZERO;
        double high=-1e6;
        for(int i=0;i<11;i++) {
            Vec3 v=i==0?wish:i<7?wish.yRot((float)((i%2==0?1:-1)*((i+1)/2)*PI/4)):
                    i==7?wish.add(0,.66,0):i==8?wish.add(0,-.66,0):i==9?UP.scale(.75):UP.scale(-.65);
            v=limit(v,finale?1.48:.9);
            if(!p.level().noCollision(p,p.getBoundingBox().expandTowards(v.scale(1.6)))) continue;
            double rank=-v.distanceToSqr(wish)+v.dot(last)*.09;
            if(off.y<6 && v.y<0) rank-=5;
            for(var s:cues.shapes()) {
                switch(s.kind()) {
                    case HUNTER, PATROL_BLUE, PATROL_SEEKER -> {
                        if(s.a().distanceToSqr(pos)>18*18) continue;
                        Vec3 next=s.b().add(s.b().subtract(s.a()).scale(4));
                        if(AerialCast.crosses(pos,pos.add(v.scale(5)),s.a(),next,2)) rank-=5;
                    }
                    case SKY_PATH -> {
                        if(!guided && s.width()>0 && pos.add(v.scale(5)).distanceToSqr(s.a())<40*40
                                && AerialCast.crosses(pos.add(v.scale(5)),pos.add(v.scale(5)),s.a(),s.b(),2.9)) rank-=3;
                    }
                    default -> {}
                }
            }
            if(finale && field!=null && ending>=0) {
                var crown=centre.add(0,2,0);
                var relative=field.move(crown.reverse());
                Vec3 from=pos;
                for(int step=1;step<=4 && ending+step<LastSky.END;step++) {
                    Vec3 to=from.add(v), a=from.subtract(crown), b=to.subtract(crown);
                    int t=ending+step;
                    if(LastLoom.hit(a,b,t) || LastSalvo.hit(a,b,t,relative) || LastSky.hit(from,to,crown,t)) {
                        rank-=6-step*.55;
                        break;
                    }
                    from=to;
                }
            }
            if(rank>high) { high=rank; best=v; }
        }
        return best;
    }

    Vec3 step(Player p,ApocalypseKnight k,int phase) {
        if(centre==null || radius<2) return Vec3.ZERO;
        int current=k.motion();
        if(current!=move) {
            move=current;
            gateAge=0;
            escape=null;
            leg=-1;
        }
        age=(int)k.motionTime(k.tickCount);
        boolean flying=phase>=4;
        if(!flying && p.getY()<centre.y-1) return limit(centre.add(0,4,0).subtract(p.position()),.6);
        last=flying?air(p,k,phase==6):ground(p,k);
        return last;
    }
    boolean needsLift(Player p) { return centre!=null && p.getY()<centre.y-1; }
}
