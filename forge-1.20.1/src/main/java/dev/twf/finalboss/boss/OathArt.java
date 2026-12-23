package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** A chain winds round each spectral mount. Adjacent links rotate on alternating axes. */
final class OathArt {
    static void draw(KnightClient.Mesh mesh,Radiance glow,Vec3 pos,Vec3 goal,int rgb,double clock,double alpha){
        int id=(int)clock>>8;
        double t=clock-id*256, age=t-OathCast.snap(id);
        if(t>OathCast.IMPACT+1)return;
        var dir=goal.subtract(pos).normalize();
        var side=new Vec3(-dir.z,0,dir.x);
        boolean halt=t<4+id*8||t>=28+id*8&&t<74;
        SpiritTrail.horse(mesh,glow,pos,dir,(float)(halt?t*.43:t*1.48),rgb,alpha*(halt?.79:.64),halt);
        if(age<17){
            double release=max(0,age/17.);
            for(int j=0;j<22;j++){
                double a=j*PI/11;
                var p=pos.add(0,1.38-.32*sin(a*2),0).add(dir.scale(1.56*cos(a))).add(side.scale(.92*sin(a)));
                var axis=dir.scale(-sin(a)).add(side.scale(.7*cos(a))).normalize();
                var cross=j%2==0?new Vec3(0,1,0):new Vec3(-axis.z,0,axis.x);
                p=p.add(dir.scale(2*release*cos(a))).add(side.scale(2*release*sin(a)))
                        .add(0,release*(2+sin(j*37)*1.6)-2.3*release*release,0);
                var prev=p.add(axis.scale(.26));
                for(int k=1;k<=8;k++){
                    var q=p.add(axis.scale(.26*cos(k*PI/4))).add(cross.scale(.126*sin(k*PI/4)));
                    mesh.beam(prev,q,.056,((int)(alpha*228*(1-release))<<24)|(age<0?rgb:0xfff5ce));
                    prev=q;
                }
                if(age>0)glow.star(p,.21,rgb,alpha*(1-release));
            }
        }
        if(age>=0){
            glow.ring(pos.add(0,.12,0),1.46,.18,rgb,alpha);
            for(int s:new int[]{-1,1}) {
                var head=pos.add(0,1.45,0).add(side.scale(s*.51));
                glow.beam(head,head.subtract(dir.scale(halt?1.5:3.5)).add(0,.4,0),.21,rgb,alpha*.62);
            }
        }
    }
}
