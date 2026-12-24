package dev.twf.finalboss.boss.armor.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.entity.EquipmentSlot;
import org.joml.Matrix4f;

/** Headless exercise of the real PoseStack and VertexConsumer path. Optional arg: dump directory. */
public final class ArmorPoseCheck {
    private static final List<EquipmentSlot> SLOTS = List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,
            EquipmentSlot.LEGS,EquipmentSlot.FEET);

    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static HumanoidModel<?> pose(String name) {
        var m = new HumanoidModel<>(PlayerModel.createMesh(CubeDeformation.NONE,name.equals("slim")).getRoot().bake(64,64));
        m.young = false;
        m.leftArm.zRot=-.062f;
        m.rightArm.zRot=.062f;
        switch (name) {
            case "crouch" -> {
                m.crouching=true;
                m.body.y=3.2f;
                m.body.xRot=.5f;
                m.head.y=4.2f;
                m.head.xRot=.32f;
                m.head.yRot=.24f;
                m.leftLeg.z=m.rightLeg.z=4;
                m.leftLeg.y=m.rightLeg.y=12.2f;
                m.leftArm.y=m.rightArm.y=5.2f;
                m.leftArm.xRot=m.rightArm.xRot=.4f;
            }
            case "block", "slim" -> {
                m.head.yRot=.17f;
                m.leftArm.setRotation(-.97f,.59f,-.04f);
                m.rightArm.setRotation(-.38f,0,.04f);
            }
            case "swing" -> {
                m.body.yRot=-.18f;
                m.leftArm.z=.90f;
                m.rightArm.z=-.90f;
                m.rightArm.setRotation(-2.13f,-.55f,-.28f);
                m.leftArm.setRotation(.42f,-.18f,-.09f);
            }
            case "run" -> {
                m.rightArm.xRot=m.leftLeg.xRot=1.37f;
                m.leftArm.xRot=m.rightLeg.xRot=-1.37f;
            }
            case "flight" -> {
                m.head.xRot=-.785f;
                m.rightArm.xRot=m.leftArm.xRot=-.42f;
                m.rightLeg.xRot=.11f;
                m.leftLeg.xRot=-.11f;
            }
            case "seated" -> {
                m.riding=true;
                m.rightLeg.setRotation(-1.4137f,.314f,.0785f);
                m.leftLeg.setRotation(-1.4137f,-.314f,-.0785f);
            }
        }
        return m;
    }

    public static void main(String[] args) throws Exception {
        var url = ArmorPoseCheck.class.getResource("/assets/twffinalboss/models/entity/final_toll.json");
        require(url!=null,"missing armor geometry");
        ArmorMesh mesh;
        try (var reader = new InputStreamReader(url.openStream(), StandardCharsets.UTF_8)) {
            mesh = new ArmorMesh(reader);
        }
        Path output = args.length==0 ? null : Files.createDirectories(Path.of(args[0]));
        int[] base = new int[4];
        for (String name : List.of("idle","trim","crouch","block","slim","swing","run","flight","seated","reset")) {
            var m = pose(name);
            var stack = new PoseStack();
            boolean alt = name.equals("trim");
            try (var stream = output==null ? null : new DataOutputStream(new java.io.BufferedOutputStream(
                    Files.newOutputStream(output.resolve(name+".bin"))))) {
                int count=0;
                for (int i=0; i<SLOTS.size(); i++) {
                    var slot=SLOTS.get(i);
                    m.setAllVisible(false);
                    m.head.visible = slot==EquipmentSlot.HEAD;
                    m.body.visible = slot==EquipmentSlot.CHEST || slot==EquipmentSlot.LEGS;
                    m.leftArm.visible=m.rightArm.visible=slot==EquipmentSlot.CHEST;
                    m.leftLeg.visible=m.rightLeg.visible=slot==EquipmentSlot.LEGS || slot==EquipmentSlot.FEET;
                    float angle=WornArmor.capeAngle(m,name.equals("run")?1:0,name.equals("flight"));
                    var armor = new WornArmor(mesh,m,slot,alt,alt,name.equals("slim"),angle);
                    var sink = new Capture(stream,i);
                    var parts=List.of(m.head,m.body,m.leftArm,m.rightArm,m.leftLeg,m.rightLeg);
                    var before=parts.stream().map(ModelPart::storePose).toList();
                    var prior=new Matrix4f(stack.last().pose());
                    armor.renderToBuffer(stack,sink,0,0,1,1,1,1);
                    require(stack.clear() && prior.equals(stack.last().pose()),"leaked matrix "+slot);
                    for (int k=0;k<parts.size();k++) {
                        ModelPart p=parts.get(k);
                        var orig=before.get(k);
                        require(p.x==orig.x && p.y==orig.y && p.z==orig.z && p.xRot==orig.xRot
                                && p.yRot==orig.yRot && p.zRot==orig.zRot,"changed skeleton");
                    }
                    require(sink.count>=24 && sink.count%4==0, "empty or incomplete "+slot);
                    require(sink.lit>0 && sink.lit<sink.count,"lighting "+slot);
                    if (slot!=EquipmentSlot.FEET) require(sink.full>0,"missing bright detail "+slot);
                    if (name.equals("idle")) base[i]=sink.count;
                    require(alt && i<2?sink.count>base[i]:sink.count==base[i],"cosmetics "+slot);
                    count+=sink.count;
                    int emitted=sink.count;
                    m.setAllVisible(false);
                    armor.renderToBuffer(stack,sink,0,0,1,1,1,1);
                    require(emitted==sink.count,"hidden bones emitted geometry");
                }
                System.out.println(name+" "+count+" vertices OK");
                // Include the full second skin layer as a diagnostic surface for the offline preview.
                if (stream!=null) {
                    var skin=PlayerModel.createMesh(CubeDeformation.NONE,name.equals("slim")).getRoot().bake(64,64);
                    var bones=List.of(m.head,m.body,m.leftArm,m.rightArm,m.leftLeg,m.rightLeg);
                    int i=0;
                    for (String key:List.of("hat","jacket","left_sleeve","right_sleeve","left_pants","right_pants")) {
                        var part=skin.getChild(key);
                        part.copyFrom(bones.get(i));
                        part.visible=true;
                        part.render(stack,new Capture(stream,4+i++),0,0);
                    }
                }
            }
        }
    }

    private static final class Capture implements VertexConsumer {
        private final DataOutputStream stream;
        private final int slot;
        private int count,lit,full,light;
        private float x,y,z,u,v;

        private Capture(DataOutputStream stream,int slot) {
            this.stream=stream;
            this.slot=slot;
        }
        private void finish() {
            require(Float.isFinite(x+y+z) && Math.max(Math.max(Math.abs(x),Math.abs(y)),Math.abs(z))<2.5f,"bounds");
            require(slot>=4 || u>0 && u<1 && v>0 && v<1,"UV outside atlas");
            if (light!=0) lit++;
            if (light==LightTexture.FULL_BRIGHT) full++;
            count++;
            if (stream!=null) try {
                stream.writeInt(slot);
                stream.writeFloat(x);
                stream.writeFloat(y);
                stream.writeFloat(z);
                stream.writeFloat(u);
                stream.writeFloat(v);
                stream.writeInt(light);
            } catch (IOException e) { throw new UncheckedIOException(e); }
        }
        public VertexConsumer vertex(double x,double y,double z) { this.x=(float)x; this.y=(float)y; this.z=(float)z; return this; }
        public VertexConsumer color(int r,int g,int b,int a) { return this; }
        public VertexConsumer uv(float u,float v) { this.u=u; this.v=v; return this; }
        public VertexConsumer overlayCoords(int u,int v) { return this; }
        public VertexConsumer uv2(int u,int v) { light=u|(v<<16); return this; }
        public VertexConsumer normal(float nx,float ny,float nz) { normalCheck(nx,ny,nz); return this; }
        public void endVertex() { finish(); }
        public void defaultColor(int r,int g,int b,int a) {}
        public void unsetDefaultColor() {}
        private static void normalCheck(float x,float y,float z) {
            float squared=x*x+y*y+z*z;
            require(squared>.94f && squared<1.06f,"invalid normal "+squared);
        }
    }
}
