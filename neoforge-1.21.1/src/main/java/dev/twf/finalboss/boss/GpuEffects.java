package dev.twf.finalboss.boss;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import com.mojang.logging.LogUtils;
import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.client.RenderCompat;
import java.io.IOException;
import java.nio.FloatBuffer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;

import static org.lwjgl.opengl.GL33C.*;

/** Client render thread only. NeoForge owns the programs. We own two VAOs and their instance buffers. */
@EventBusSubscriber(modid=TwfFinalBoss.ID,value=Dist.CLIENT)
public final class GpuEffects {
    private static ShaderInstance lightShader, crystalShader;
    private static GpuEffects instance;

    @SubscribeEvent
    public static void shaders(RegisterShadersEvent event) {
        lightShader=crystalShader=null;
        if(RenderCompat.portable() || !KnightVisuals.GPU.get() || !GL.getCapabilities().OpenGL33) return;
        register(event,"knight_light",s->lightShader=s,"Start","End","EdgeA","EdgeB");
        register(event,"knight_crystal",s->crystalShader=s,"Origin","Velocity");
    }

    private static void register(RegisterShadersEvent e,String name,
                                 java.util.function.Consumer<ShaderInstance> accept,String... attributes) {
        // ShaderInstance binds the attribute names in order. Our own VAO supplies the data.
        // Avoid global element registration, including on resource reload.
        var layout=VertexFormat.builder();
        for(int i=0;i<attributes.length;i++) layout.add(attributes[i],new VertexFormatElement(i,0,
                VertexFormatElement.Type.FLOAT,VertexFormatElement.Usage.GENERIC,4));
        try {
            var program=new ShaderInstance(e.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(TwfFinalBoss.ID,name),layout.build());
            if(glGetProgrami(program.getId(),GL_LINK_STATUS)==GL_FALSE) {
                String message=glGetProgramInfoLog(program.getId());
                program.close();
                throw new IOException(message);
            }
            e.registerShader(program,accept);
        } catch(IOException | RuntimeException ex) {
            LogUtils.getLogger().warn("Using mesh rendering for {} after shader load failure",name,ex);
        }
    }

    static GpuEffects begin() {
        if(lightShader==null && crystalShader==null || RenderCompat.portable() || !KnightVisuals.GPU.get()) return null;
        if(instance==null) instance=new GpuEffects();
        instance.lights.clear().limit(LIGHTS*STRIDE);
        instance.rings.clear();
        instance.embers.clear();
        instance.volley=null;
        return instance;
    }

    static boolean ready() { return lightShader!=null && crystalShader!=null; }

    static void release() {
        if(!RenderSystem.isOnRenderThread()) {
            RenderSystem.recordRenderCall(GpuEffects::release);
            return;
        }
        if(instance!=null) {
            instance.dynamic.delete();
            instance.crystals.delete();
            instance=null;
        }
    }

    private static final class Instances {
        int vao,buffer;
        void bind(int attributes,int first,int repetitions) {
            if(vao==0) {
                vao=glGenVertexArrays();
                buffer=glGenBuffers();
            }
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER,buffer);
            for(int i=0;i<attributes;i++) {
                glEnableVertexAttribArray(i);
                glVertexAttribPointer(i,4,GL_FLOAT,false,attributes*16,(first*attributes+i)*16L);
                glVertexAttribDivisor(i,repetitions);
            }
        }
        void delete() {
            if(vao!=0) {
                glDeleteVertexArrays(vao);
                glDeleteBuffers(buffer);
            }
        }
    }

    // One 64-byte descriptor per light, with mesh fallback on overflow. Coordinates are camera relative.
    private static final int STRIDE=16, LIGHTS=32768, RINGS=256, EMBERS=1024;
    static final int RING_STEPS=72;
    private final FloatBuffer lights=BufferUtils.createFloatBuffer((LIGHTS+RINGS+EMBERS)*STRIDE);
    private final FloatBuffer rings=FloatBuffer.allocate(RINGS*STRIDE);
    private final FloatBuffer embers=FloatBuffer.allocate(EMBERS*STRIDE);
    private final Instances dynamic=new Instances(), crystals=new Instances();
    private GpuEffects() {}

    private static void put(FloatBuffer data,Vec3 v,double w) {
        data.put((float)v.x).put((float)v.y).put((float)v.z).put((float)w);
    }

    // End.w >= 0 encodes the second alpha on a tapered strip. Negative values select analytic profiles.
    boolean stroke(Vec3 a,Vec3 b,Vec3 edgeA,Vec3 edgeB,int colorA,int colorB,int alphaA,int alphaB) {
        if(lightShader==null || !lights.hasRemaining()) return false;
        put(lights,a,alphaA); put(lights,b,alphaB);
        put(lights,edgeA,colorA&0xffffff); put(lights,edgeB,colorB&0xffffff);
        return true;
    }

    boolean beam(Vec3 a,Vec3 b,double width,int rgb,double power) {
        return profile(a,b,-1,width,rgb,power);
    }

    boolean disc(Vec3 p,double radius,int rgb,double power,boolean horizontal) {
        return profile(p,Vec3.ZERO,horizontal?-3:-2,radius,rgb,power);
    }

    private boolean profile(Vec3 a,Vec3 b,int mode,double size,int rgb,double power) {
        if(lightShader==null || !lights.hasRemaining()) return false;
        put(lights,a,power); put(lights,b,mode);
        lights.put((float)size).put(0).put(0).put(rgb&0xffffff);
        lights.position(lights.position()+4);
        return true;
    }

    boolean ring(Vec3 p,double radius,double width,int steps,int rgb,double power) {
        if(lightShader==null || !rings.hasRemaining()) return false;
        put(rings,p,power); rings.put(RING_STEPS).put(0).put(0).put(-4);
        rings.put((float)width).put((float)radius).put(steps).put(rgb&0xffffff);
        rings.position(rings.position()+4);
        return true;
    }

    boolean ember(Vec3 origin,Vec3 velocity,int rgb,double t,int life,double decay) {
        if(lightShader==null || !embers.hasRemaining()) return false;
        put(embers,origin,t); put(embers,velocity,-5);
        embers.put(life).put((float)decay).put(0).put(rgb&0xffffff);
        embers.position(embers.position()+4);
        return true;
    }

    // The launch table is immutable. Only a range of instances and frame uniforms change during combat.
    private record Volley(Vec3 offset,AABB field,int tick,double partial,double opacity) {}
    private final int[] starts=new int[LastSky.END+1];
    private Volley volley;

    boolean salvo(Vec3 offset,AABB field,int tick,double partial,double opacity) {
        if(crystalShader==null || volley!=null) return false;
        volley=new Volley(offset,field,tick,partial,opacity);
        return true;
    }

    private void uploadLaunches() {
        for(int i=0;i<LastSky.END;i++) starts[i+1]=starts[i]+LastSalvo.launched(i).length;
        var data=BufferUtils.createFloatBuffer(starts[LastSky.END]*8);
        for(int i=0;i<LastSky.END;i++) for(var ray:LastSalvo.launched(i)) {
            put(data,ray.origin(),ray.color());
            put(data,ray.axis().scale(ray.speed()),i);
        }
        crystals.bind(2,0,1);
        glBufferData(GL_ARRAY_BUFFER,data.flip(),GL_STATIC_DRAW);
    }

    private static void camera(ShaderInstance shader,Matrix4f transform,Radiance g) {
        shader.safeGetUniform("Transform").set(transform);
        shader.safeGetUniform("Left").set((float)g.left.x,(float)g.left.y,(float)g.left.z);
        shader.safeGetUniform("Up").set((float)g.up.x,(float)g.up.y,(float)g.up.z);
        shader.safeGetUniform("Look").set((float)g.look.x,(float)g.look.y,(float)g.look.z);
        shader.safeGetUniform("Glow").set((float)g.intensity,(float)g.spread);
    }

    void draw(Radiance g,Matrix4f pose,RenderType glow,RenderType hidden) {
        int single=lights.position()/STRIDE,ringCount=rings.position()/STRIDE,emberCount=embers.position()/STRIDE;
        if(volley==null && single+ringCount+emberCount==0) return;
        int vao=glGetInteger(GL_VERTEX_ARRAY_BINDING),buffer=glGetInteger(GL_ARRAY_BUFFER_BINDING);
        var previous=RenderSystem.getShader();
        Matrix4f transform=new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix()).mul(pose);
        try {
            if(volley!=null) {
                if(crystals.vao==0) uploadLaunches();
                var v=volley;
                int first=starts[LastSalvo.firstBirth(v.tick,v.field)],count=starts[v.tick+1]-first;
                crystals.bind(2,first,1);
                var s=crystalShader;
                camera(s,transform,g);
                s.safeGetUniform("Crown").set((float)v.offset.x,(float)v.offset.y,(float)v.offset.z,(float)v.opacity);
                s.safeGetUniform("Flight").set((float)v.tick,(float)v.partial,(float)LastSalvo.BASE,(float)LastSalvo.ACCEL);
                s.safeGetUniform("Lower").set((float)v.field.minX,(float)v.field.minY,(float)v.field.minZ);
                s.safeGetUniform("Upper").set((float)v.field.maxX,(float)v.field.maxY,(float)v.field.maxZ);
                // Solid facets write depth, the wake is additive, only the close warning uses GREATER.
                s.safeGetUniform("Pass").set(0);
                drawCrystals(s,RenderType.debugQuads(),GL_TRIANGLES,6,count,false);
                s.safeGetUniform("Pass").set(1);
                drawCrystals(s,glow,GL_TRIANGLE_STRIP,5*10,count,true);
                s.safeGetUniform("Pass").set(2);
                drawCrystals(s,hidden,GL_TRIANGLE_STRIP,4,count,true);
            }
            if(single+ringCount+emberCount>0) {
                // One stream upload. Reuse each ring descriptor for all its sections, and
                // each spark for both the moving head and the velocity-aligned trail.
                lights.limit(lights.capacity()).put(rings.flip()).put(embers.flip());
                dynamic.bind(4,0,1);
                glBufferData(GL_ARRAY_BUFFER,lights.flip(),GL_STREAM_DRAW);
                camera(lightShader,transform,g);
                glow.setupRenderState();
                try {
                    lightShader.apply();
                    RenderSystem.enableBlend();
                    RenderSystem.blendFunc(GL_SRC_ALPHA,GL_ONE);
                    if(single>0) glDrawArraysInstanced(GL_TRIANGLE_STRIP,0,6,single);
                    if(ringCount>0) {
                        dynamic.bind(4,single,RING_STEPS);
                        glDrawArraysInstanced(GL_TRIANGLE_STRIP,0,6,RING_STEPS*ringCount);
                    }
                    if(emberCount>0) {
                        dynamic.bind(4,single+ringCount,2);
                        glDrawArraysInstanced(GL_TRIANGLE_STRIP,0,6,2*emberCount);
                    }
                } finally {
                    lightShader.clear();
                    glow.clearRenderState();
                }
            }
        } finally {
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER,buffer);
            RenderSystem.setShader(()->previous);
        }
    }

    private static void drawCrystals(ShaderInstance s,RenderType type,int mode,int vertices,int count,boolean additive) {
        type.setupRenderState();
        try {
            s.apply();
            // ShaderInstance.apply may override the layer's blend mode.
            RenderSystem.enableBlend();
            if(additive) RenderSystem.blendFunc(GL_SRC_ALPHA,GL_ONE);
            else RenderSystem.blendFuncSeparate(GL_SRC_ALPHA,GL_ONE_MINUS_SRC_ALPHA,GL_ONE,GL_ONE_MINUS_SRC_ALPHA);
            glDrawArraysInstanced(mode,0,vertices,count);
        } finally {
            s.clear();
            type.clearRenderState();
        }
    }
}
