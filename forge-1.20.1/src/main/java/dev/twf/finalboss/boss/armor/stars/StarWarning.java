package dev.twf.finalboss.boss.armor.stars;

import net.minecraft.world.phys.Vec3;

/** Reduce arbitrarily many simultaneous samples to one private cue, once per server tick. */
final class StarWarning {
    interface Sink { void send(Vec3 point,Vec3 velocity,int eta,int life); }
    private Vec3 origin,velocity;
    private double first;
    private long lastSent;
    private boolean showing;

    void offer(Vec3 point,Vec3 v,double eta,Vec3 eye,Vec3 look,float yawDegrees) {
        if(!(eta>0 && eta<=StarWatch.HORIZON) || origin!=null && eta>=first) return;
        // The server only knows body rotation. Use the default frustum for ordering.
        // The HUD then rejects points inside the actual camera projection.
        Vec3 direction=point.subtract(eye);
        double z=direction.dot(look);
        if(z>0) {
            double yaw=Math.toRadians(yawDegrees);
            double x=direction.x*Math.cos(yaw)+direction.z*Math.sin(yaw);
            if(Math.abs(x)<=1.245*z && direction.lengthSqr()-z*z-x*x<=.491*z*z) return;
        }
        origin=point;
        velocity=v;
        first=eta;
    }

    void flush(long now,boolean enabled,Sink sink) {
        if(!enabled || origin==null) {
            if(showing) sink.send(Vec3.ZERO,Vec3.ZERO,0,0);
            showing=false;
        } else if(!showing || now-lastSent>=2 || first<=1) {
            int ticks=(int)Math.ceil(first);
            sink.send(origin,velocity,ticks,Math.min(3,ticks+1));
            lastSent=now;
            showing=true;
        }
        origin=null;
    }
}
