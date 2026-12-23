package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;

/** Full phase order and a short looping selection share the original casts. No viewer is ever a combat target. */
final class ShowProgram {
    private static final int[][] CARDS={
        {1,4,5,2,6,3,301,302,401,406,19},
        {101,104,7,11,8,9,12,10,303,304,409,411,200,201,202,203},
        {18,107,108,13,17,14,16,15,305,306,508,418,204,205,206,207},
        {601,606,602,607,603,608,609,604,610},
        {701,706,702,710,707,703,708,709,711,704,712}
    };
    private static final int[] BARRAGE={305,302,306,301,303,304,1,101,2};
    static int barrageSize() { return BARRAGE.length; }
    static int size(int phase) { return phase>=1 && phase<=CARDS.length?CARDS[phase-1].length:0; }
    private final ApocalypseKnight k;
    private final Actor lead,relay;
    private final Actor[] actors;
    private final List<ServerPlayer> roster;
    int phase, index, hits;
    private boolean barrage,single;
    private int phaseIndex, flightTime;
    float loss;

    // These stand-ins supply the position, stance and UUID expected by the ordinary casts.
    // They have no login, player-list entry, map slot, inventory of a viewer, or saved data.
    private final class Actor extends FakePlayer {
        final int number;
        final RandomSource route;
        StrawMan body;
        int site, lockedUntil, hitUntil;
        Vec3 velocity=Vec3.ZERO, destination, door;
        double cruise;
        int nextTurn;

        Actor(ApocalypseKnight knight,int number,String name) {
            super(knight.world(),new GameProfile(UUID.randomUUID(),name));
            this.number=number;
            route=RandomSource.create(getUUID().getLeastSignificantBits());
            setPos(home());
            setOnGround(true);
            beginRun();
        }
        private Vec3 home() {
            double span=Math.min(9,k.radius()*.58);
            return k.center().add((number%2==0?-1:1)*span,0,(number<=2?-1:1)*span*.72);
        }
        // Distinct lanes across the camera from the first frame, before any targets are picked.
        private void beginRun() {
            double z=(number<=2?-1:1)*(number%2==1?.88:.34)*k.radius();
            destination=k.center().add((number%2==0?1:-1)*k.radius()*.75,0,z);
            cruise=.292+route.nextDouble()*.09;
            nextTurn=k.tickCount+40+route.nextInt(22);
        }
        @Override public void playNotifySound(SoundEvent event,SoundSource category,float volume,float pitch) {
            for(var listener:k.team()) listener.playNotifySound(event,category,volume,pitch);
        }
        void place(int slot,Vec3 feet) {
            site=slot;
            setPos(feet);
            setOnGround(true);
            velocity=Vec3.ZERO;
            destination=null;
            poseBody();
        }
        void reset() {
            Fx.take(this);
            lockedUntil=0;
            door=null;
            setShiftKeyDown(false);
            if(site!=0 || phase<4 && !onGround()) place(0,home());
            if(body!=null) {
                body.guard(false);
                body.marked(false);
            }
            destination=null;
        }
        void poseBody() {
            if(body==null || !body.isAlive()) {
                body=KnightRegistry.STRAW.get().create(k.world());
                if(body==null) return;
                body.bind(k,number);
                body.setPos(position());
                if(!k.world().addFreshEntity(body)) { body=null; return; }
            }
            Vec3 look=k.position().subtract(position());
            setYRot((float)Math.toDegrees(Math.atan2(-look.x,look.z)));
            body.setPos(position());
            body.setYRot(getYRot());
            body.setYBodyRot(getYRot());
            body.setYHeadRot(getYRot());
            body.marked(k.tickCount<lockedUntil);
        }

        private boolean valid(Vec3 p) {
            if(phase>=4) return k.arena.flight.contains(p);
            double margin=site==0?.88:.63;
            Vec3 center=k.site(site);
            if(Math.max(Math.abs(p.x-center.x),Math.abs(p.z-center.z))>k.arena.radius(site)-margin)
                return false;
            if(site==0 && k.arena.natural) {
                // Corner towers and merlons are holes in the actual roof footprint.
                return k.arena.onDeck(p.add(margin,0,margin)) && k.arena.onDeck(p.add(margin,0,-margin))
                        && k.arena.onDeck(p.add(-margin,0,margin)) && k.arena.onDeck(p.add(-margin,0,-margin));
            }
            return true;
        }
        private boolean clearStep(Vec3 delta) {
            Vec3 next=position().add(delta);
            if(!valid(next)) return false;
            // Include both ends of the step, even when crossing a narrow fence or a stair.
            double d=.84;
            AABB swept=new AABB(getX()-d,getY()+.015,getZ()-d,getX()+d,getY()+2.13,getZ()+d)
                    .expandTowards(delta);
            return !k.world().getBlockCollisions(this,swept).iterator().hasNext();
        }
        private void chooseDestination() {
            Vec3 center=k.site(site);
            double radius=k.arena.radius(site)-.93;
            double best=-1;
            destination=center;
            for(int i=0;i<8;i++) {
                double x=route.nextDouble()*2-1, z=route.nextDouble()*2-1;
                if(i%3==1) x=Math.copySign(.96,x);
                if(i%3==2) z=Math.copySign(.96,z);
                Vec3 p=center.add(x*radius,0,z*radius);
                if(!valid(p)) continue;
                double spread=radius;
                for(var other:actors) if(other!=this && other.site==site)
                    spread=Math.min(spread,p.distanceTo(other.destination==null?other.position():other.destination));
                double score=spread+.59*Math.min(radius*1.5,position().distanceTo(p))+radius*route.nextDouble();
                if(score>best) {
                    best=score;
                    destination=p;
                }
            }
            cruise=.24+route.nextDouble()*.148;
            nextTurn=k.tickCount+39+route.nextInt(66);
        }
        void run(Vec3 assignment) {
            Vec3 goal=assignment;
            if(goal==null) {
                if(destination==null || k.tickCount>=nextTurn || distanceToSqr(destination)<.7)
                    chooseDestination();
                goal=destination;
            } else destination=null;
            Vec3 offset=goal.subtract(position());
            double distance=offset.length();
            double cap=phase>=4 && k.arena.natural?.56:.39;
            double speed=Math.min(assignment==null?cruise:cap,Math.sqrt(.102*distance));
            Vec3 wish=offset.normalize().scale(Math.min(speed,distance));
            if(assignment==null) {
                for(var other:actors) if(other!=this && other.site==site) {
                    Vec3 gap=position().subtract(other.position());
                    double range=gap.horizontalDistance();
                    if(range<3.5) {
                        Vec3 away=gap.normalize();
                        wish=wish.add(away.scale(.29*(3.5-range)))
                                .add(-away.z*.087,0,away.x*.087);
                    }
                }
            }
            Vec3 change=wish.subtract(velocity);
            velocity=velocity.add(limit(change,.067));
            velocity=limit(velocity,cap);
            if(velocity.lengthSqr()>.00001 && !clearStep(velocity)) {
                // Slide along the free axis. Pick another line instead of circling a blocked tile.
                Vec3 x=new Vec3(velocity.x,0,0),y=new Vec3(0,velocity.y,0),z=new Vec3(0,0,velocity.z);
                Vec3 lift=new Vec3(0,.34,0);
                velocity=phase>=4 && clearStep(lift)?lift:Math.abs(y.y)>.02 && clearStep(y)?y:Math.abs(x.x)>.02 && clearStep(x)?x:
                        Math.abs(z.z)>.02 && clearStep(z)?z:Vec3.ZERO;
                destination=null;
            }
            if(velocity.lengthSqr()>.00001) setPos(position().add(velocity));
            setOnGround(phase<4);
            poseBody();
        }
        void clear() {
            if(body!=null) body.discard();
            body=null;
            Fx.take(this);
        }
    }

    private static Vec3 limit(Vec3 v,double length) {
        return v.lengthSqr()>length*length?v.normalize().scale(length):v;
    }

    ShowProgram(ApocalypseKnight knight,int phase) {
        k=knight;
        select(phase);
        lead=new Actor(knight,1,"一号草人");
        relay=new Actor(knight,2,"二号草人");
        actors=new Actor[]{lead,relay,new Actor(knight,3,"三号草人"),new Actor(knight,4,"四号草人")};
        roster=List.of(lead,relay,actors[2],actors[3]);
    }
    // Avoid a remove/spawn packet pair between the last and first frames of a phase.
    void seek(int nextPhase) {
        if(phase<4) flightTime=0;
        index=hits=0;
        loss=0;
        select(nextPhase);
        for(var a:actors) { a.reset(); a.hitUntil=0; }
    }
    // Playlist position drives the HUD. The original phase and card within it control HP and appearance.
    private void select(int requested) {
        barrage=requested==0;
        single=requested<0;
        if(!barrage && !single) {
            phase=requested;
            phaseIndex=index;
            return;
        }
        int drill=single?-requested:BARRAGE[index];
        for(int p=0;p<CARDS.length;p++) for(int i=0;i<CARDS[p].length;i++) {
            if(CARDS[p][i]!=drill) continue;
            phase=p+1;
            phaseIndex=i;
            return;
        }
        throw new IllegalStateException("Unknown show drill "+drill);
    }
    int playlist() { return single?RangeStats.TARGETS:barrage?0:phase; }
    int phaseIndex() { return phaseIndex; }
    int id() { return CARDS[phase-1][phaseIndex]; }
    private RangeBook.Drill card() { return RangeBook.get(id()); }
    private boolean coop() { return card().page()==5; }
    int preview() { return coop()?-card().skill():card().skill(); }
    // Single-drill practice keeps its individual ending. Only an ordered sequence
    // can bank straight into the next card, without advancing the HUD prematurely.
    int following() {
        if(single) return 0;
        if(barrage) return BARRAGE[(index+1)%BARRAGE.length];
        int[] row=CARDS[phase-1];
        return index+1<row.length?row[index+1]:CARDS[phase%CARDS.length][0];
    }
    List<ServerPlayer> targets() { return roster; }
    int site(ServerPlayer p) { return p instanceof Actor a?a.site:0; }
    void tower(ServerPlayer p,int slot) {
        if(p instanceof Actor a && roster.contains(p)) a.place(slot,k.site(slot));
    }
    void mark(ServerPlayer p,int ticks) {
        if(!(p instanceof Actor a) || !roster.contains(p)) return;
        a.lockedUntil=ticks<=0?0:Math.max(a.lockedUntil,k.tickCount+ticks);
        if(a.body!=null) a.body.marked(ticks>0);
    }
    // Low nibble shows active locks, high nibble flashes a hit for half a second.
    int targetFlags() {
        int flags=0;
        for(var a:actors) {
            int bit=1<<(a.number-1);
            if(k.tickCount<a.lockedUntil) flags|=bit;
            if(k.tickCount<a.hitUntil) flags|=bit<<4;
        }
        return flags;
    }
    void contact(ServerPlayer p,float damage) {
        if(!(p instanceof Actor a) || !roster.contains(p)) return;
        hits++; loss+=damage;
        a.hitUntil=k.tickCount+10;
        if(a.body!=null) {
            a.body.strike();
            k.fx().burst(a.body.position().add(0,1.26,0),0xffb344);
        }
    }
    void flyThrough(ServerPlayer p,Vec3 goal) {
        if(p instanceof Actor a) a.door=goal.add(0,-a.getBbHeight()*.5,0);
    }
    Cast open() {
        return card().open(k,phase,0);
    }
    void next() {
        if(single) {
            index++;
        } else if(barrage) {
            index=(index+1)%BARRAGE.length;
            select(0);
        } else {
            if(++index==size(phase)) {
                phase=phase%CARDS.length+1;
                index=0;
            }
            phaseIndex=index;
        }
        if(phase<4) flightTime=0;
        for(var a:actors) a.reset();
        k.rotation.phase=phase;
    }
    // Follow the bridge from the keep to the eastern towers, round the northern
    // spires and climb back over the western approach. Pulse casts hold formation.
    private static final Vec3[] CIRCUIT={
        new Vec3(0,10,0),new Vec3(30,8,0),new Vec3(52,-23,2),new Vec3(68,-17,0),
        new Vec3(86,8,-17),new Vec3(82,9,-47),new Vec3(50,14,-55),
        new Vec3(18,18,-52),new Vec3(-16,12,-45),new Vec3(-45,6,-38),
        new Vec3(-68,5,-16),new Vec3(-77,12,11),new Vec3(-47,14,17),new Vec3(-24,12,6)
    };
    private Vec3 formation(Actor a,double arc) {
        int segment=(flightTime/98)%CIRCUIT.length;
        Vec3 from=CIRCUIT[segment],to=CIRCUIT[(segment+1)%CIRCUIT.length];
        Vec3 heading=to.subtract(from).multiply(1,0,1).normalize();
        Vec3 goal=k.center().add(from.lerp(to,(flightTime%98)/98.))
                .add(8*Math.cos(arc),3.5*Math.sin(arc*1.5),8*Math.sin(arc));
        // Use the generated castle, including its varying spire heights. Look forward
        // before crossing a wall and never drop through the central roof.
        double low=goal.y;
        for(int i=-2;i<=10;i+=3) {
            Vec3 p=goal.add(heading.scale(i));
            for(int j=-2;j<=2;j+=2) {
                int x=(int)Math.floor(p.x+j*heading.z),z=(int)Math.floor(p.z-j*heading.x);
                low=Math.max(low,k.world().getHeight(Heightmap.Types.MOTION_BLOCKING,x,z)+5);
            }
        }
        return k.arena.flight.clamp(new Vec3(goal.x,low,goal.z),1);
    }
    // Unassigned runners keep traversing the roof during the lead and relay demonstrations.
    private Vec3 retreat;
    private Vec3 assignment(Actor a,ServerPlayer focus,int id,int t,int n) {
        Vec3 c=k.center();
        if(phase>=4) {
            if(a.door!=null && k.cast!=null) return a.door;
            double arc=k.tickCount*.016+a.number*Math.PI*.5;
            if(k.arena.natural) return formation(a,arc);
            // Fly a rising and falling orbit in quadrature. Retain each body's acceleration,
            // collision and velocity across casts, independently of the viewer's camera.
            double radius=14+3*Math.sin(arc*1.5);
            double height=10+6*Math.sin(k.tickCount*.029+a.number*Math.PI*.5);
            return k.arena.flight.clamp(c.add(Math.cos(arc)*radius,height,Math.sin(arc)*radius),1);
        }
        if(coop()) {
            if(a==lead) {
                if(id==409 && n>1) return c.add(2.42,0,1.76);
                if(id==411 && n>=19 && n<34) return c.add(-3.8,0,0);
                if(id==508) return n<1?c:c.add(-5,0,3);
                if(id==418 && n>=116) return c.add(2,0,-5.6);
                return c;
            }
            if(a.site==0) return null;
            Vec3 pad=k.site(a.site);
            if(a==relay) {
                if(n<=0) return pad;
                if(id==508) return pad.add(n<=90?-1.8:1.8,0,0);
                if(id==411 && n>=19 && n<34) return pad.add(0,0,2);
                if(id==418 && a.site<4) return pad.add(-1.15,0,-1.22);
                return pad.add(0,0,-1.21);
            }
            if(id==418) return pad.add(1.31,0,-1.21);
            return null;
        }
        if(id==17 && t>=PatternGeometry.EDICT_LOCK-4 && a.number%2==0) return a.position();
        if(a!=focus) return null;
        if((id==4 || id==104) && k.cast!=null) {
            int lock=PatternGeometry.plungeLock(id);
            if(t==lock) {
                Vec3 from=a.position();
                retreat=k.arena.nearestDeck(k.clamp(from.add(Math.copySign(5,c.x-from.x),0,Math.copySign(5,c.z-from.z)),1),.9);
            }
            if(t>=lock) return retreat;
        }
        if(id==5 || id==6 || id==12) {
            if(k.flying()) return c;
            Vec3 outward=a.position().subtract(k.position()).multiply(1,0,1).normalize();
            Vec3 goal=k.position().add(outward.lengthSqr()<.1?new Vec3(0,0,2.6):outward.scale(2.6));
            return k.arena.nearestDeck(k.clamp(goal,1),.9);
        }
        if(id==16 && t>0) return a.position();
        return null;
    }
    void tick() {
        var cast=k.cast;
        var focus=k.focus();
        int id=id(), t=cast==null?0:cast.t;
        int n=coop()?t-CoopRules.prep(card().skill()):0;
        if(phase>=4 && (cast==null || id!=604 && id!=704)) flightTime++;
        for(var a:actors) {
            a.setShiftKeyDown(id==418 && a==relay && n>=146 && n<=170
                    || id==401 && n>=43 && n<=78 || id==108 && t>=55 && a.number!=4);
            a.run(assignment(a,focus,id,t,n));
            if(a.body!=null) a.body.guard(id==6 && a==focus && t>4 && t<6+PatternGeometry.COUNTER_DELAY
                    || a==lead && (id==406 && n>=5 && n<45 || id==418 && n>=155 && n<=170));
        }
        if(cast==null) return;
        // Server-side counters exercise the same time windows and real assigned roles as co-op play.
        if(id==6 && t==9) cast.block(focus,focus.damageSources().playerAttack(focus));
        if(id==401 && (n==8 || n==19)) cast.impact(lead,13,lead.damageSources().explosion(lead,lead),4);
        if(id==401 && n==28) cast.strike(relay,12);
        if(id==411 && (n==7 || n==18)) cast.impact(lead,41,new net.minecraft.world.damagesource.DamageSource(
                lead.damageSources().inFire().typeHolder(),lead),3);
        if(id==508 && n==34) cast.strike(relay,60);
        if(id==508 && n==109) cast.strike(lead,61);
        if(id==406 && n==10) cast.block(lead,lead.damageSources().playerAttack(lead));
        if(id==406 && n==23) cast.strike(relay,20);
        if(id==406 && n==64) cast.strike(relay,21);
        if(id==409 && n==96) cast.strike(relay,30);
        if(id==411 && (n==25 || n==49)) cast.strike(relay,40);
        if(id==418) switch(n) {
            case 9 -> cast.strike(relay,51);
            case 49 -> cast.strike(actors[2],52);
            case 89 -> cast.strike(actors[3],53);
            case 155 -> cast.strike(lead,55);
            case 176 -> cast.strike(relay,56);
        }
    }
    void close() { for(var a:actors) a.clear(); }
}
