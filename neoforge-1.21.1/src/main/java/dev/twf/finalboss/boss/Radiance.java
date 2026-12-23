package dev.twf.finalboss.boss;

import com.mojang.blaze3d.vertex.*;
import dev.twf.finalboss.client.RenderCompat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.Camera;
import org.joml.Matrix4f;

import static java.lang.Math.*;

/** Full-bright additive falloff in the particle target. Never changes world lighting or writes depth. */
final class Radiance {
    private static final MultiBufferSource.BufferSource BUFFER=MultiBufferSource.immediate(new ByteBufferBuilder(524288));
    private static final MultiBufferSource.BufferSource OCCLUDED=MultiBufferSource.immediate(new ByteBufferBuilder(32768));
    private static final QuadBatches PORTABLE=new QuadBatches(Light.TYPE);
    private static final QuadBatches OVERLAY=new QuadBatches(Light.OVERLAY);
    private static final Vec3 X=new Vec3(1,0,0),Z=new Vec3(0,0,1);
    private static final class Light extends RenderType {
        private Light() { super("twf_corona",DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.QUADS,
                524288,false,false,()->{},()->{}); }
        static final RenderType TYPE=layer("twf_corona",LEQUAL_DEPTH_TEST,PARTICLES_TARGET);
        static final RenderType BEHIND=layer("twf_veiled_crystal",GREATER_DEPTH_TEST,PARTICLES_TARGET);
        static final RenderType OVERLAY=layer("twf_remix_signals",LEQUAL_DEPTH_TEST,MAIN_TARGET);
        private static RenderType layer(String name,DepthTestStateShard depth,OutputStateShard target) {
            return create(name,DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.QUADS,
                    524288,false,false,CompositeState.builder().setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(LIGHTNING_TRANSPARENCY).setDepthTestState(depth)
                    .setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE).setOutputState(target)
                    .createCompositeState(false));
        }
    }
    private final QuadBatches batches;
    private final VertexConsumer out;
    private final Matrix4f projection;
    final Vec3 left,up,eye,look;
    final double intensity,spread,decay;
    final GpuEffects gpu;
    Radiance(Camera camera,PoseStack pose) {
        left=new Vec3(camera.getLeftVector());
        up=new Vec3(camera.getUpVector());
        look=new Vec3(camera.getLookVector());
        eye=camera.getPosition();
        projection=new Matrix4f(pose.last().pose());
        batches=RenderCompat.drawingOverlay()?OVERLAY:PORTABLE;
        out=RenderCompat.portable()?null:BUFFER.getBuffer(Light.TYPE);
        intensity=KnightVisuals.INTENSITY.get();
        spread=KnightVisuals.RADIUS.get();
        decay=KnightVisuals.DECAY.get();
        gpu=GpuEffects.begin();
    }
    void finish() {
        if(gpu!=null) gpu.draw(this,projection,Light.TYPE,Light.BEHIND);
        if(out==null) batches.finish();
        else BUFFER.endBatch(Light.TYPE);
        OCCLUDED.endBatch(Light.BEHIND);
    }
    // Draw the approaching crystal's core only where terrain hides it.
    // The range and closing-angle limits keep distant rooms and outgoing fire dark.
    void veiled(Vec3 head,Vec3 flight,double radius,int rgb,double power,double reach) {
        if(RenderCompat.drawingOverlay()) return; // Remix depth is unavailable after composition.
        double d2=head.lengthSqr();
        if(d2>reach*reach || d2<.25 || head.dot(look)<.18) return;
        double distance=sqrt(d2);
        double closing=-head.dot(flight)/(distance*max(1.e-6,flight.length()));
        double fade=min(1,4*(1-distance/reach))*min(1,(closing-.66)*4);
        int a=alpha(.76*power*fade);
        if(a<2) return;
        double r=min(distance*.092,radius);
        Vec3 u=left.scale(r), v=up.scale(r*1.32);
        VertexConsumer hidden=OCCLUDED.getBuffer(Light.BEHIND);
        for(int sign:new int[]{-1,1}) {
            Vec3 x=u.scale(sign), y=v.scale(sign);
            vertex(hidden,head,rgb,a);
            vertex(hidden,head.add(x),rgb,0);
            vertex(hidden,head.add(y),rgb,0);
            vertex(hidden,head.subtract(x),rgb,0);
        }
    }
    private void vertex(Vec3 a,int rgb,int alpha) {
        vertex(out==null?batches.next():out,a,rgb,alpha);
    }
    private void vertex(VertexConsumer out,Vec3 a,int rgb,int alpha) {
        out.addVertex(projection,(float)a.x,(float)a.y,(float)a.z).setColor(rgb>>16&255,rgb>>8&255,rgb&255,alpha);
    }
    private int alpha(double v) { return min(255,max(0,(int)(v*255))); }
    // A bright central line with two soft wings. The normal follows the camera even on vertical beams.
    void beam(Vec3 a,Vec3 b,double width,int rgb,double power) {
        if (power<.002 || width<=0 || (a.dot(look)<0 && b.dot(look)<0)) return;
        if (gpu!=null && gpu.beam(a,b,width,rgb,power)) return;
        Vec3 d=b.subtract(a);
        if (d.lengthSqr()<1e-7) return;
        Vec3 side=d.cross(a);
        side=side.lengthSqr()<1e-7?left:side.normalize();
        double limit=max(.01,min(a.length(),b.length())*.12);
        double size=min(width,limit);
        ribbon(a,b,side.scale(size*.35),rgb,power);
        if (intensity>0 && spread>0)
            ribbon(a,b,side.scale(min(limit,size*1.32*spread)),rgb,power*.4*intensity);
    }
    void ribbon(Vec3 a,Vec3 b,Vec3 side,int rgb,double power) {
        int v=alpha(power);
        if(v<1) return;
        if(gpu!=null && gpu.stroke(a,b,side,side,rgb,rgb,v,v)) return;
        vertex(a,rgb,v); vertex(b,rgb,v); vertex(b.add(side),rgb,0); vertex(a.add(side),rgb,0);
        vertex(a,rgb,v); vertex(b,rgb,v); vertex(b.subtract(side),rgb,0); vertex(a.subtract(side),rgb,0);
    }
    /** Consecutive sections share an edge, so an arcing trail tapers without breaks. */
    void stroke(Vec3 a,Vec3 b,Vec3 edgeA,Vec3 edgeB,int colorA,int colorB,double lightA,double lightB) {
        if ((a.dot(look)<0 && b.dot(look)<0) || max(lightA,lightB)<.004) return;
        int u=alpha(lightA),v=alpha(lightB);
        if(gpu!=null && gpu.stroke(a,b,edgeA,edgeB,colorA,colorB,u,v)) return;
        vertex(a,colorA,u); vertex(b,colorB,v); vertex(b.add(edgeB),colorB,0); vertex(a.add(edgeA),colorA,0);
        vertex(a,colorA,u); vertex(b,colorB,v); vertex(b.subtract(edgeB),colorB,0); vertex(a.subtract(edgeA),colorA,0);
    }
    void disc(Vec3 p,double radius,int rgb,double power) {
        disc(p,radius,rgb,power,left,up);
    }
    void pool(Vec3 p,double radius,int rgb,double power) {
        disc(p,radius,rgb,power,X,Z);
    }
    private void disc(Vec3 p,double radius,int rgb,double power,Vec3 x,Vec3 y) {
        if (power<=0 || radius<=0 || p.dot(look)<.12) return;
        if (gpu!=null && gpu.disc(p,radius,rgb,power,x==X)) return;
        double distance=p.length();
        if (distance<.44) return;
        double r=min(radius,distance*.25);
        double fade=power*min(1,(distance-.44)*1.3);
        gradient(p,r*.36,rgb,fade,x,y);
        if (intensity>0 && spread>0) {
            gradient(p,r*spread,rgb,fade*.42*intensity,x,y);
            gradient(p,r*.66*spread,rgb,fade*.24*intensity,x,y);
        }
    }
    private void gradient(Vec3 p,double r,int rgb,double power,Vec3 x,Vec3 y) {
        int value=alpha(power);
        if(value<1) return;
        Vec3 u=x.scale(r),v=y.scale(r);
        for (int n=0;n<4;n++) {
            Vec3 a=n<2?u:u.reverse(),b=n==0||n==3?v:v.reverse();
            vertex(p,rgb,value);vertex(p.add(a),rgb,0);
            vertex(p.add(a.add(b).scale(.70710678)),rgb,0);vertex(p.add(b),rgb,0);
        }
    }
    void star(Vec3 p,double r,int rgb,double power) {
        if (p.dot(look)<.33) return;
        r=min(r,p.length()*.10);
        disc(p,r*2.6,rgb,.48*power);
        disc(p,r*.66,0xeaffff,.91*power);
        Vec3 a=left.scale(r),b=up.scale(r*.72);
        ribbon(p.subtract(a),p.add(a),b.scale(.08),rgb,.63*power);
        ribbon(p.subtract(b),p.add(b),a.scale(.045),0xeaffff,.73*power);
    }
    void ring(Vec3 p,double radius,double width,int rgb,double power) {
        if (radius<.025 || width<=0 || power<.002) return;
        int steps=max(20,min(GpuEffects.RING_STEPS,(int)(radius*10)));
        if(gpu!=null && gpu.ring(p,radius,width,steps,rgb,power)) return;
        Vec3 last=p.add(radius,0,0);
        for (int i=1;i<=steps;i++) {
            double a=2*PI*i/steps;
            Vec3 next=p.add(radius*cos(a),0,radius*sin(a));
            beam(last,next,width,rgb,power);
            last=next;
        }
    }
}
