package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public final class OrbitDemoTests {
    private static final class Viewer extends FakePlayer {
        int hits;

        Viewer(GameTestHelper h,String name,Vec3 pos) {
            super(h.getLevel(),new GameProfile(UUID.randomUUID(),name));
            setPos(pos);
            setOnGround(true);
        }

        @Override public boolean isInvulnerableTo(DamageSource source) { return false; }
        @Override public boolean hurt(DamageSource source,float amount) { hits++; return true; }
    }

    private static void step(ApocalypseKnight boss,int ticks) {
        for(int i=0;i<ticks;i++) {
            boss.tickCount++;
            boss.tick();
            for(var p:boss.team()) Fx.take(p);
        }
    }

    @GameTest(template="arena",batch="knight_range")
    public static void orbitLoopAndModeSwitches(GameTestHelper h) {
        var center=h.absoluteVec(new Vec3(12.5,48,1.5));
        var host=new Viewer(h,"OrbitHost",center);
        var guest=new Viewer(h,"OrbitGuest",center);
        var boss=KnightRegistry.KNIGHT.get().create(h.getLevel());
        boss.prepare(new TowerArena(h.getLevel(),center,16,true),0);
        boss.range=new RangeSession(boss,host);
        boss.countdown=0;
        try {
            h.assertTrue(boss.join(host),"Host could not enter the range");
            var view=center.add(20,8,3);
            host.moveTo(view.x,view.y,view.z,132,-18);
            h.getLevel().getServer().getCommands().performPrefixedCommand(
                    host.createCommandSourceStack().withSuppressedOutput(),"twfboss orbit");
            h.assertTrue(boss.demo() && boss.range.orbit() && boss.join(guest),"Orbit command or admission failed");
            h.assertTrue(TowerEvents.range(guest,"demo",0)==0 && TowerEvents.range(guest,"orbit",0)==0,
                    "Guest was able to change the demo");

            int[] sequence={7,14,302,107,304,305,7};
            int index=0, bridges=0;
            for(int tick=0;tick<3000 && index<sequence.length;tick++) {
                int before=boss.motion();
                float yaw=boss.getYRot();
                Vec3 prev=boss.position();
                step(boss,1);
                double speed=boss.position().distanceTo(prev);
                h.assertTrue(speed<4.25,"Orbit teleport at "+tick+" speed "+speed);
                if(index>0) {
                    float turn=Math.abs(net.minecraft.util.Mth.wrapDegrees(boss.getYRot()-yaw));
                    h.assertTrue(boss.flying() && boss.recovery==0 && boss.aspect()!=0
                            && boss.getY()>center.y+3 && turn<24,"Broken flight at "+tick+" turn "+turn);
                    if(KnightTransit.active(boss.motion()) && before!=boss.motion()) {
                        int m=boss.motion();
                        h.assertTrue(KnightTransit.kind(m)==KnightTransit.BANK && KnightTransit.from(m)==sequence[index-1]
                                && KnightTransit.to(m)==sequence[index] && boss.cast==null,"Wrong bridge at "+index);
                        bridges++;
                    }
                    if(boss.cast!=null && boss.cast.t==1)
                        h.assertTrue(speed>.25 && KnightTransit.active(before),"Stopped at the beginning of move "+boss.cast.id);
                }
                h.assertTrue(boss.isAlive() && boss.demo() && !boss.judgement.active(host)
                        && host.position().equals(view) && host.getXRot()==-18 && host.getYRot()==132
                        && host.getDeltaMovement().lengthSqr()==0,"Orbit steered or lost its viewer");
                if(boss.cast==null || boss.cast.t!=1) continue;
                h.assertTrue(boss.cast.id==sequence[index],"Unexpected orbit cast at index "+index+": "+boss.cast.id);
                if(index==1) {
                    h.assertTrue(boss.getHealth()<boss.getMaxHealth(),"Automatic HP loss missing");
                    boss.setHealth(1); // The next cast must still follow the loop, without a phase transition.
                }
                if(index==6) h.assertTrue(boss.getHealth()==boss.getMaxHealth(),"Loop failed to restore HP");
                index++;
            }
            h.assertTrue(index==sequence.length && bridges==6 && guest.hits==0 && host.hits==0,
                    "Orbit stalled or hurt a viewer");
            h.assertTrue(TowerEvents.range(host,"menu",0)==1 && TowerEvents.range(host,"once",0)==1,
                    "Could not return to the dummy from the menu");
            step(boss,45);
            h.assertTrue(!boss.demo() && boss.cast==null && !boss.flying() && boss.spears.isEmpty()
                    && boss.range.stats(host,false).state()==RangeStats.IDLE,"Orbit leaked into the dummy");
            h.assertTrue(TowerEvents.range(host,"orbit",0)==1,"Could not restart orbit");
            step(boss,41);
            h.assertTrue(boss.cast!=null && boss.cast.id==7,"Orbit replay lost its first attack");
            h.assertTrue(TowerEvents.range(host,"demo",0)==1,"Could not resume the full demo");
            step(boss,KnightRite.COUNTDOWN+1);
            h.assertTrue(!boss.range.orbit() && boss.cast!=null && boss.cast.id==1
                    && boss.rotation.phase==1,"Orbit replaced the standard rotation");
            h.assertTrue(TowerEvents.leave(host)==1 && !TowerEvents.inFight(guest),"Viewer cleanup failed");
        } finally {
            boss.discard();
            Fx.take(host);
            Fx.take(guest);
        }
        h.succeed();
    }
}
