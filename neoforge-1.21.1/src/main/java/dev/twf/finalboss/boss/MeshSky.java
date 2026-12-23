package dev.twf.finalboss.boss;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.Random;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

import static java.lang.Math.*;

/** One ordered batch using Minecraft's position/color program. Terrain is drawn after this pass. */
final class MeshSky {
    private static final MultiBufferSource.BufferSource BUFFER=MultiBufferSource.immediate(new ByteBufferBuilder(131072));
    private static final Matrix4f[] STARS=new Matrix4f[512];
    static {
        // Uniform in azimuth and sin(altitude). Keep positions stable across reloads.
        var random=new Random(824179);
        for (int i=0;i<STARS.length;i++)
            STARS[i]=new Matrix4f().rotationY((float)(2*PI*random.nextDouble()))
                    .rotateX((float)asin(.03+.97*random.nextDouble()));
    }
    private static final class Layer extends RenderType {
        private Layer() { super("twf_sky",DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.QUADS,
                131072,false,false,()->{},()->{}); }
        static final RenderType SKY=create("twf_sky",DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.QUADS,
                131072,false,false,CompositeState.builder().setShaderState(POSITION_COLOR_SHADER)
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setCullState(NO_CULL)
                .setWriteMaskState(COLOR_WRITE).createCompositeState(false));
    }

    private final VertexConsumer out;
    private final float fade;
    private MeshSky(float fade) {
        out=BUFFER.getBuffer(Layer.SKY);
        this.fade=fade;
    }

    static void draw(Matrix4f view,float time,float fade,float[] weights,EchoNetwork.Frame storm,float tick,float strength) {
        var sky=new MeshSky(fade);
        int hue=FastColor.ARGB32.lerp(weights[0],0x9372ff,0xff902b);
        hue=FastColor.ARGB32.lerp(weights[1],hue,0x52eaff);
        hue=FastColor.ARGB32.lerp(weights[2],hue,0xc28dff);
        hue=FastColor.ARGB32.lerp(weights[3],hue,0xef65ff);
        if (storm!=null) hue=FastColor.ARGB32.lerp(strength,hue,storm.front().tint(storm.pattern()));
        sky.background(view,time,hue);
        if (storm!=null && strength>0) sky.fracture(view,storm,tick,strength,hue);
        // Keep the same three compass bearings, apparent sizes and slow drift as astral_sky.
        for (int i=-1;i<=1;i++) {
            float az=(float)(-.572+i*2*PI/3);
            float alt=(float)((i==0?.307:.411)+.013*sin(time*.087+i));
            float radius=i==0?.153f:.116f;
            Matrix4f body=new Matrix4f(view).rotateY(-az).rotateX(alt).translate(0,0,-1)
                    .scale(radius/1.15f,radius,1);
            sky.body(body,time,hue,weights[1],weights[2]);
        }
        BUFFER.endBatch(Layer.SKY);
    }

    private int ink(int rgb,double opacity) {
        return (rgb&0xffffff) | (Mth.clamp((int)(opacity*fade*255),0,255)<<24);
    }
    private void vertex(Matrix4f m,double x,double y,double z,int color) {
        out.addVertex(m,(float)x,(float)y,(float)z).setColor(color);
    }
    private void background(Matrix4f view,float time,int hue) {
        int high=ink(0x07061e,.98), horizon=ink(FastColor.ARGB32.lerp(.14f,0x211340,hue),.94);
        for (int i=0;i<4;i++) {
            int x=i<2?1:-1, z=i==1||i==2?1:-1;
            vertex(view,x,-1,z,horizon); vertex(view,-z,-1,x,horizon);
            vertex(view,-z,1,x,high); vertex(view,x,1,z,high);
        }
        for (int y=-1;y<=1;y+=2) {
            int color=y>0?high:horizon;
            vertex(view,-1,y,-1,color); vertex(view,1,y,-1,color);
            vertex(view,1,y,1,color); vertex(view,-1,y,1,color);
        }
        Matrix4f star=new Matrix4f();
        for (int i=0;i<STARS.length;i++) {
            star.set(view).mul(STARS[i]);
            int color=ink(i%7==0?0xffeac4:0xbac5ff,.65+.3*sin(i*3.71+time));
            double w=i%13==0?.005:.0024;
            vertex(star,-w,0,-1,color); vertex(star,0,1.45*w,-1,color);
            vertex(star,w,0,-1,color); vertex(star,0,-1.45*w,-1,color);
        }
        double prev=0;
        for (int i=0;i<=96;i++) {
            double a=i*PI/48;
            double y=.265+.143*sin(3*a+1.22+time*.084)+.057*cos(7*a+time*.17);
            if (i>0) {
                band(view,a-PI/48,a,prev,y,-.023,0,ink(hue,0),ink(hue,.39));
                band(view,a-PI/48,a,prev,y,0,.24,ink(hue,.39),ink(hue,0));
            }
            prev=y;
        }
    }

    private void fracture(Matrix4f view,EchoNetwork.Frame storm,float tick,float strength,int hue) {
        int wave=EchoPattern.wave((int)tick);
        double start=wave==0?0:120;
        double cycle=(tick-start)/(EchoPattern.impact(wave)-start);
        double hit=exp(-abs(cycle-1)*8);
        double crest=.34+.53*(1-Mth.smoothstep(min(1,cycle/.52)));
        double power=strength*Mth.smoothstep(Mth.clamp((cycle-.11)/.2,0,1));
        if (power<=0) return;
        double width=.008+.03*min(1,cycle)+.025*hit;
        double bearing=toRadians(storm.front().yaw())-.49*storm.pattern().ordinal();
        int edge=ink(FastColor.ARGB32.lerp(.42f,hue,0xffffff),power);
        int inner=ink(0x060319,power), glow=ink(hue,power*(.43+.45*hit)), clear=ink(hue,0);
        double prev=0;
        for (int i=0;i<=128;i++) {
            double a=i*PI/64, q=a-bearing;
            double h=min(.97,crest+.075*sin(3*q+cycle*2)+.026*sin(13*q+tick*.025)+.018*sin(31*q));
            double y=h/sqrt(1-h*h);
            if (i>0) {
                double b=a-PI/64;
                band(view,b,a,prev,y,-width-.17,-width,clear,glow);
                band(view,b,a,prev,y,-width,width,inner,inner);
                band(view,b,a,prev,y,width,width+.17,glow,clear);
                band(view,b,a,prev,y,-width-.008,-width,edge,edge);
                band(view,b,a,prev,y,width,width+.008,edge,edge);
                if (storm.front().finalPhase()) band(view,b,a,prev,y,.17,.18,glow,edge);
            }
            prev=y;
        }
    }

    private void band(Matrix4f m,double a,double b,double y0,double y1,double lo,double hi,int bottom,int top) {
        double x0=sin(a),z0=-cos(a),x1=sin(b),z1=-cos(b);
        vertex(m,x0,y0+lo,z0,bottom); vertex(m,x1,y1+lo,z1,bottom);
        vertex(m,x1,y1+hi,z1,top); vertex(m,x0,y0+hi,z0,top);
    }

    private void body(Matrix4f m,float time,int hue,float moon,float stars) {
        int dark=ink(0x08051c,1), rim=ink(FastColor.ARGB32.lerp(.63f,hue,0xffffff),1);
        for (int i=0;i<64;i++) {
            double a=i*PI/32,b=a+PI/32;
            arc(m,a,b,0,0,.98,dark,ink(0x211443,1));
            arc(m,a,b,.98,.98,1.02,rim,rim);
            arc(m,a,b,1.02,1.02,1.55,ink(hue,.78),ink(hue,0));
            if (i%16<12) arc(m,a+.043*time,b+.043*time,1.29,1.29,1.31,rim,rim);
            if (moon>.001f) {
                double u=1-.46*max(0,cos(a-3.86)),v=1-.46*max(0,cos(b-3.86));
                arc(m,a,b,u,v,1,ink(hue,moon),ink(0xedffff,moon));
            }
        }
        if (stars>.001f) for (int i=0;i<8;i++) {
            double a=i*PI/4+time*.093, r=i%2==0?.96:.55;
            int tip=ink(hue,stars), center=ink(0xfff5ff,stars);
            vertex(m,0,0,0,center); vertex(m,.23*cos(a-.6),.23*sin(a-.6),0,center);
            vertex(m,r*cos(a),r*sin(a),0,tip); vertex(m,.23*cos(a+.6),.23*sin(a+.6),0,center);
        }
    }
    private void arc(Matrix4f m,double a,double b,double ra,double rb,double r,int inner,int outer) {
        double x0=cos(a), y0=sin(a), x1=cos(b), y1=sin(b);
        vertex(m,ra*x0,ra*y0,0,inner); vertex(m,rb*x1,rb*y1,0,inner);
        vertex(m,r*x1,r*y1,0,outer); vertex(m,r*x0,r*y0,0,outer);
    }
}
