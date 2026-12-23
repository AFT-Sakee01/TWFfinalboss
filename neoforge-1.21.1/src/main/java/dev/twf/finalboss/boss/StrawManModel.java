package dev.twf.finalboss.boss;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import static dev.twf.finalboss.boss.ForgeMesh.*;
import static java.lang.Math.*;

/** A two-sided practice target. The stake pivots in a fixed wooden shoe. Local +X is forward. */
final class StrawManModel {
    private static final int WOOD=0xff81502f, BARK=0xff462c2a, ROPE=0xffce8e42, SACK=0xffd89c53,
            STRAW=0xffefb944, SUN=0xffffe18c,
            LINEN=0xfff7ecc5, SEAM=0xff143e4e, PATCH=0xff4a9992,
            IRON=0xff393744, STEEL=0xff777486, CYAN=0xff88f5ff;
    private static final int[] SIDES={-1,1};
    private static final int[] TRIM={0xffff5349,0xff34e8ff,0xff96ef43,0xffcc8aff};
    static int trim(int index) { return TRIM[index]; }
    private static final int[] COAT={0xffaa2437,0xff107ba6,0xff477223,0xff783cad};
    private static final int[] DIGITS={0b010_110_010_010_111,0b111_001_111_100_111,
            0b111_001_111_001_111,0b101_101_111_001_001};
    private static final double[] RINGS={.292,.219,.151,.081,0};

    static final class Renderer extends EntityRenderer<StrawMan> {
        Renderer(EntityRendererProvider.Context ctx) {
            super(ctx);
            shadowRadius=.38f;
        }
        @Override public ResourceLocation getTextureLocation(StrawMan target) { return RemixMaterial.TARGET.texture; }
        @Override public void render(StrawMan target,float yaw,float partial,PoseStack p,
                                     MultiBufferSource buffers,int light) {
            p.pushPose();
            var mesh=RemixMaterial.TARGET.mesh(p,buffers,RenderType.debugQuads());
            float hit=Mth.clamp(target.hitPulse(partial),0,1);
            int id=target.number()-1;
            double t=target.tickCount+partial+id*1.73;
            badge(mesh,target,t,id,hit);
            double dx=target.getX()-target.xOld, dz=target.getZ()-target.zOld;
            double speed=dx*dx+dz*dz>1?0:min(1,hypot(dx,dz)*2.64);
            if(speed>0) {
                // A slight skip and weight transfer over the moving stake. Suppress teleport stretches.
                p.translate(0,.041*speed*abs(sin(t*.562)),0);
                p.mulPose(Axis.XP.rotation((float)(.24*dz+.033*speed*sin(t*.562))));
                p.mulPose(Axis.ZP.rotation((float)(-.24*dx)));
            }
            p.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial,target.yRotO,target.getYRot())-90));
            draw(mesh,t,hit,target.guarding(),id);
            p.popPose();
            super.render(target,yaw,partial,p,buffers,light);
        }
    }

    /** Billboard in world space. It keeps the number upright even when the target turns its back. */
    private static void badge(KnightClient.Mesh m,StrawMan target,double t,int id,float hit) {
        var camera=net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera();
        Vec3 right=new Vec3(camera.getLeftVector()).reverse();
        Vec3 up=new Vec3(camera.getUpVector()), toward=new Vec3(camera.getLookVector()).reverse();
        double distance=camera.getPosition().distanceTo(target.position());
        if(distance<1 || distance>92) return;
        double size=min(2.65,max(1,distance*.067));
        int color=hit>.72f?0xfffffaac:TRIM[id];
        Vec3 center=v(0,2.31+.255*size,0);
        Vec3 x=right.scale(.23*size), y=up.scale(.212*size);
        Vec3 bottom=center.subtract(y),tip=bottom.subtract(y.scale(.45));
        m.quad(center.subtract(x).add(y),center.add(x).add(y),bottom.add(x),bottom.subtract(x),0xff161930);
        m.quad(bottom.subtract(x),bottom.add(x),tip,tip,color);
        for(int sign:SIDES) {
            Vec3 edge=center.add(x.scale(sign));
            m.quad(edge.add(y),edge.add(y).add(x.scale(.14*sign)),
                    edge.subtract(y).add(x.scale(.14*sign)),edge.subtract(y),color);
        }
        Vec3 top=center.add(y);
        m.quad(top.subtract(x),top.add(x),top.add(x).add(y.scale(.16)),top.subtract(x).add(y.scale(.16)),color);
        Vec3 pixel=right.scale(.064*size), rise=up.scale(.064*size);
        Vec3 start=center.add(toward.scale(.015)).subtract(pixel.scale(1.5)).add(rise.scale(2.5));
        for(int i=0;i<15;i++) if((DIGITS[id]&(1<<(14-i)))!=0) {
            Vec3 p=start.add(pixel.scale(i%3)).subtract(rise.scale(i/3));
            m.quad(p,p.add(pixel),p.add(pixel).subtract(rise),p.subtract(rise),0xfffff5da);
        }
        Vec3 chest=v(0,1.12,0).add(toward.scale(.55));
        if(hit>.13f) {
            // A brief jagged flash stays visible from the back of the target as well as the front.
            double age=1-hit, reach=.73+age*.94;
            int outer=((int)(hit*232)<<24)|0xff7525;
            int core=((int)(hit*252)<<24)|0xfffabe;
            for(int i=0;i<10;i++) {
                double a=i*PI/5+id*.33;
                Vec3 dir=right.scale(cos(a)).add(up.scale(sin(a)));
                Vec3 side=right.scale(-sin(a)).add(up.scale(cos(a)));
                double len=(i%2==0?1.42:.93)*reach;
                Vec3 foot=chest.add(dir.scale(len*(.16+age*.92)));
                Vec3 mid=foot.add(dir.scale(.18*hit));
                Vec3 edge=side.scale(.122*hit);
                m.quad(foot,mid.add(edge),chest.add(dir.scale(len)),mid.subtract(edge),outer);
                edge=edge.scale(.46);
                m.quad(foot,mid.add(edge),chest.add(dir.scale(.94*len)),mid.subtract(edge),core);
            }
        }
        if(!target.marked()) return;

        // Short broken arcs contract around the locked chest, never a marker on the floor.
        double radius=.796+.067*cos(t*.55);
        for(int q=0;q<4;q++) {
            double angle=q*PI/2+.043*t;
            Vec3 dir=right.scale(cos(angle)).add(up.scale(sin(angle)));
            Vec3 tangent=right.scale(-sin(angle)).add(up.scale(cos(angle)));
            Vec3 edge=chest.add(dir.scale(radius));
            Vec3 point=edge.subtract(dir.scale(.214));
            m.quad(point,edge.add(tangent.scale(.13)),edge.add(dir.scale(.105)),
                    edge.subtract(tangent.scale(.13)),0xffffe9a7);
            for(int j=-3;j<3;j++) {
                double a=angle+j*.176,b=a+.176;
                Vec3 one=right.scale(cos(a)).add(up.scale(sin(a)));
                Vec3 two=right.scale(cos(b)).add(up.scale(sin(b)));
                double r=radius+.102;
                m.quad(chest.add(one.scale(r)),chest.add(two.scale(r)),
                        chest.add(two.scale(r+.066)),chest.add(one.scale(r+.066)),0xffff512a);
                m.quad(chest.add(one.scale(r+.066)),chest.add(two.scale(r+.066)),
                        chest.add(two.scale(r+.118)),chest.add(one.scale(r+.118)),0x7dff9a29);
            }
        }
    }

    // In the driving demo the local player is the target. Render the same rig
    // on that hitbox so changing drivers never creates a second attack target.
    static void pilot(net.neoforged.neoforge.client.event.RenderPlayerEvent.Pre e,float hit) {
        var p=e.getPoseStack();
        var actor=e.getEntity();
        double t=actor.tickCount+e.getPartialTick();
        Vec3 delta=actor.position().subtract(actor.xOld,actor.yOld,actor.zOld);
        double speed=min(1,delta.horizontalDistance()*2.64);
        p.pushPose();
        p.translate(0,.045*speed*abs(sin(t*.562)),0);
        p.mulPose(Axis.XP.rotation((float)(.21*Mth.clamp(delta.z,-1,1))));
        p.mulPose(Axis.ZP.rotation((float)(-.21*Mth.clamp(delta.x,-1,1))));
        p.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(e.getPartialTick(),actor.yRotO,actor.getYRot())-90));
        draw(RemixMaterial.TARGET.mesh(p,e.getMultiBufferSource(),RenderType.debugQuads()),t,hit,actor.isShiftKeyDown(),0);
        p.popPose();
    }
    private static void draw(KnightClient.Mesh m,double t,float hit,boolean guard,int id) {
        // The base stays put even on a heavy hit. A second, delayed wobble travels up to the hat.
        m.box(0,.048,0,.68,.095,.159,BARK);
        m.box(0,.055,0,.16,.109,.663,WOOD);
        m.box(0,.133,0,.252,.184,.252,WOOD);
        m.box(0,.192,0,.274,.052,.274,IRON);
        for(int s:SIDES) {
            m.box(s*.27,.1,0,.047,.026,.053,STEEL);
            m.box(0,.115,s*.257,.051,.027,.047,STEEL);
        }
        double recoil=hit*cos((1-hit)*9.2), lag=hit*sin((1-hit)*9.2);
        var p=m.p;
        p.pushPose();
        p.translate(0,.203,0);
        p.mulPose(Axis.ZP.rotation((float)((guard?.083:.213)*recoil+.012*sin(t*.09))));
        p.mulPose(Axis.XP.rotation((float)(.093*lag)));
        p.translate(0,-.203,0);
        m.box(0,.806,0,.144,1.29,.142,WOOD);
        m.box(.073,.401,-.029,.006,.277,.014,BARK);
        for(int i=0;i<3;i++) m.box(0,.29+i*.04,0,.172,.028,.166,i==1?ROPE:SACK);
        m.flash=(guard?.07f:.52f)*hit*hit;
        m.box(0,1.265,0,.102,.111,1.53,BARK);
        loft(m,COAT[id],new double[]{0,.748,0,.167,.244},new double[]{0,1.15,0,.219,.294},
                new double[]{0,1.325,0,.168,.316},new double[]{0,1.439,0,.109,.143});
        m.box(0,.754,0,.352,.062,.486,SEAM);
        for(int s:SIDES) {
            sleeve(m,s,t,lag,id);
            target(m,s,guard,hit,id);
        }
        // Straw pokes through the torn bottom seam.
        for(int j=-4;j<=4;j++) {
            Vec3 a=v(.071*cos(3.5*j),.766,.05*j);
            Vec3 b=a.add(.043*sin(j*3.1),-.167+.067*sin(j*1.7),j*.021);
            m.beam(a,b,.045,(j&1)==0?STRAW:ROPE);
        }
        scarf(m,t,lag,id);
        p.pushPose();
        p.translate(0,1.449,0);
        p.mulPose(Axis.XP.rotation((float)(-.085+.035*cos(t*.12)+.126*lag)));
        p.mulPose(Axis.ZP.rotation((float)(.056+.17*lag)));
        head(m,t,lag,id);
        p.popPose();
        m.flash=0;
        if(hit>0) chaff(m,hit,guard);
        p.popPose();
    }

    private static void sleeve(KnightClient.Mesh m,int s,double t,double lag,int id) {
        // A split sleeve, patch and twine cinch over the exposed wooden spar.
        m.box(0,1.255,.395*s,.263,.264,.32,COAT[id]);
        m.box(0,1.237,.576*s,.22,.219,.126,TRIM[id]);
        m.box(0,1.241,.661*s,.157,.165,.083,SEAM);
        m.box(0,1.241,.667*s,.17,.175,.031,ROPE);
        m.box(.135,1.254,.39*s,.014,.129,.14,s<0?SACK:PATCH);
        for(int i=-1;i<=1;i++) {
            m.box(.146,1.32,s*.39+i*.048,.009,.037,.011,LINEN);
            m.box(.146,1.19,s*.39+i*.048,.009,.037,.011,LINEN);
        }
        for(int i=0;i<8;i++) {
            double a=i*PI/4;
            Vec3 start=v(.042*cos(a),1.25+.043*sin(a),s*.678);
            Vec3 end=start.add(.087*cos(a),.089*sin(a)-.047+.036*lag,s*(.188+.049*cos(i*4.1)));
            m.beam(start,end,.042,i%3==0?SUN:(i&1)==0?ROPE:STRAW);
        }
        // Loose thread on the cuff.
        m.beam(v(.01,1.153,s*.665),v(-.042,1.023+.024*sin(.21*t+s),s*.706),.017,SACK);
    }

    private static Vec3 face(double x,double a,double r) {
        return v(x,1.052+r*sin(a),r*cos(a));
    }
    private static void target(KnightClient.Mesh m,int s,boolean guard,float hit,int id) {
        tube(m,v(s*.155,1.052,0),v(s*.246,1.052,0),.335,.339,16,BARK);
        tube(m,v(s*.243,1.052,0),v(s*.265,1.052,0),.337,.321,16,guard?STEEL:TRIM[id]);
        double x=.268*s;
        for(int i=0;i<16;i++) {
            double a=i*PI/8, b=a+PI/8;
            for(int j=0;j<RINGS.length-1;j++) {
                int ink=(j&1)==0?LINEN:COAT[id];
                if(guard && (j&1)!=0) ink=j==1?0xff255f9e:CYAN;
                else if(hit>.63 && j==3) ink=SUN;
                m.quad(face(x,a,RINGS[j]),face(x,b,RINGS[j]),
                        face(x,b,RINGS[j+1]),face(x,a,RINGS[j+1]),ink);
            }
            if(guard) {
                m.quad(face(x,a,.319),face(x,b,.319),face(x,b,.301),face(x,a,.301),CYAN);
                m.quad(face(x,a,.39),face(x,b,.39),face(x,b,.35),face(x,a,.35),0x7737caff);
            }
            if(i%4==0) {
                Vec3 nail=face(x,a,.309);
                m.box(nail.x,nail.y,nail.z,.021,.024,.024,guard?LINEN:IRON);
            }
        }
    }

    private static void scarf(KnightClient.Mesh m,double t,double lag,int id) {
        loft(m,COAT[id],new double[]{0,1.367,0,.143,.18},new double[]{0,1.424,0,.181,.201},
                new double[]{0,1.498,0,.155,.168});
        m.box(.009,1.424,.179,.149,.132,.121,TRIM[id]);
        for(int i=0;i<2;i++) {
            Vec3 a=v(.04,1.448,.205), b=v(.03,1.387,.172);
            for(int j=1;j<=5;j++) {
                double u=j*.2;
                Vec3 c=v(.04-(.51-i*.139)*u,1.448+u*(.074*sin(t*.22-4*u)-.086-.183*i+.11*lag),.205+u*.205);
                Vec3 d=c.add(0,-.093+.075*pow(u,5),-.026);
                m.quad(a,b,d,c,i==0?TRIM[id]:COAT[id]);
                m.beam(a,c,.012,i==0?SUN:ROPE);
                a=c; b=d;
            }
        }
    }

    private static void head(KnightClient.Mesh m,double t,double lag,int id) {
        loft(m,SACK,new double[]{0,.014,0,.134,.14},new double[]{0,.083,0,.209,.214},
                new double[]{0,.339,0,.209,.214},new double[]{0,.416,0,.165,.178});
        for(int s:SIDES) {
            // Cross-stitched buttons and unruly straw at the temples.
            m.box(.208,.247,s*.108,.025,.079,.07,BARK);
            for(int j:SIDES)
                m.beam(v(.223,.228,s*.108-j*.017),v(.223,.266,s*.108+j*.017),.012,LINEN);
            for(int i=0;i<4;i++) {
                Vec3 root=v(.111-i*.062,.345,s*.179);
                m.beam(root,root.add(.047*cos(i),-.112-.052*sin(i*2.1),s*(.102+.03*i)),
                        .036,(i&1)==0?STRAW:SUN);
            }
        }
        // A triangular cloth nose above a black, unevenly stitched smile.
        m.quad(v(.213,.22,-.045),v(.25,.142,.01),v(.213,.214,.039),v(.213,.22,-.045),0xffbb4829);
        for(int i=-2;i<=2;i++) {
            Vec3 a=v(.215,.115+.009*i*i,.043*i);
            if(i<2) m.beam(a,v(.215,.115+.009*(i+1)*(i+1),.043*(i+1)),.015,BARK);
            m.beam(a.add(.002,-.019,-.007),a.add(.002,.019,.007),.012,BARK);
        }
        var p=m.p;
        p.pushPose();
        p.translate(0,.341,0);
        p.mulPose(Axis.XP.rotation((float)(.122+.135*lag)));
        p.mulPose(Axis.ZP.rotation((float)(-.034-.165*lag)));
        // The twelve woven panels of the brim have slightly different cuts at their tips.
        for(int j=0;j<12;j++) {
            double a=PI*j/6,b=PI*(j+1)/6;
            Vec3 root=v(.18*cos(a),.067,.18*sin(a)),next=v(.18*cos(b),.067,.18*sin(b));
            Vec3 edge=brim(a),end=brim(b);
            facet(m,root,next,end,edge,j%3==0?SACK:STRAW);
            m.quad(edge,end,end.add(0,-.03,0),edge.add(0,-.03,0),ROPE);
            m.beam(root,edge,.012,SUN);
        }
        tube(m,v(0,.04,0),v(-.04,.21,0),.249,.19,12,STRAW);
        tube(m,v(-.04,.21,0),v(-.056,.245,0),.19,.142,12,SACK);
        tube(m,v(-.006,.061,0),v(-.021,.122,0),.25,.23,12,COAT[id]);
        m.box(-.013,.096,-.232,.105,.068,.034,SUN);
        Vec3 root=v(-.034,.089,-.228),tip=v(-.311,.282+.023*sin(t*.192),-.257);
        m.beam(root,tip,.021,ROPE);
        for(int i=0;i<4;i++) {
            Vec3 a=root.lerp(tip,.36+.142*i);
            m.beam(a,a.add(-.032,.069,0),.046,SUN);
            m.beam(a,a.add(-.079,-.005,0),.047,STRAW);
        }
        p.popPose();
    }
    private static Vec3 brim(double a) {
        double radius=.433+.014*sin(5*a);
        return v(radius*cos(a),.012+.032*sin(2*a+.5),radius*sin(a));
    }

    private static void chaff(KnightClient.Mesh m,float hit,boolean guard) {
        double f=1-hit;
        for(int i=0;i<14;i++) {
            double a=i*(PI*2/14), span=.13+f*(.57+.36*cos(3*a));
            Vec3 p=face(.295+.69*f*cos(5*a),a,span).add(0,f*(1.13-1.42*f),0);
            double r=.102*hit+.022, turn=a+f*8;
            m.beam(p,p.add(.28*r,r*cos(turn),r*sin(turn)),.039*hit,guard?CYAN:(i&1)==0?SUN:STRAW);
            if(f<.5) {
                double size=.71*(1-f*2);
                Vec3 from=face(.284,a,.091+f*.84);
                Vec3 to=face(.285,a,.091+f*.84+size*(i%2==0?1:.52));
                m.beam(from,to,.084*size,guard?CYAN:0xffffec9f);
            }
        }
    }
}
