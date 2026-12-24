package dev.twf.finalboss.boss.armor.model;

import static dev.twf.finalboss.boss.armor.model.ArmorMesh.Bone.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.twf.finalboss.boss.armor.model.ArmorMesh.Bone;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.EquipmentSlot;

/** One vanilla HumanoidArmorLayer draw. Reuse its already-posed bones, including attack yaw,
 * crouch offsets, arm poses, riding, Elytra and swim rotations. Never change the source model. */
final class WornArmor extends Model {
    private final ArmorMesh mesh;
    private final HumanoidModel<?> pose;
    private final EquipmentSlot slot;
    private final boolean crowned, broken, slim;
    private final float trail;

    WornArmor(ArmorMesh mesh, HumanoidModel<?> pose, EquipmentSlot slot, boolean crowned,
              boolean broken, boolean slim, float trail) {
        super(RenderType::armorCutoutNoCull);
        this.mesh = mesh;
        this.pose = pose;
        this.slot = slot;
        this.crowned = crowned;
        this.broken = broken;
        this.slim = slim;
        this.trail = trail;
    }

    // Folds already incline by 12 degrees in the bind pose. Lift the hem before the rear
    // thigh reaches it, reduce the angle for gliding and never rotate the cuirass itself.
    static float capeAngle(HumanoidModel<?> pose, float speed, boolean prone) {
        float stride = Math.max(0,Math.max(pose.leftLeg.xRot,pose.rightLeg.xRot));
        float lift = Math.max(Math.min(1,speed)*.47f, Math.min(1.5f,stride)*.39f);
        return (prone ? -.05f : lift) - Math.min(.23f, Math.max(0,pose.body.xRot*.45f));
    }

    @Override
    public void renderToBuffer(PoseStack stack, VertexConsumer out, int light, int overlay,
                               float red, float green, float blue, float alpha) {
        int color=((int)(alpha*255)<<24) | ((int)(red*255)<<16) | ((int)(green*255)<<8) | (int)(blue*255);
        var pass = new Pass(mesh,stack,out,light,overlay,color);
        stack.pushPose();
        if (pose.young) {
            if (slot==EquipmentSlot.HEAD) {
                stack.scale(.75f,.75f,.75f);
                stack.translate(0,1,0);
            } else {
                stack.scale(.5f,.5f,.5f);
                stack.translate(0,1.5f,0);
            }
        }
        switch (slot) {
            case HEAD -> {
                if (pose.head.visible) {
                    pose.head.translateAndRotate(stack);
                    pass.draw(HELM);
                    if (crowned) pass.draw(CROWN);
                }
            }
            case CHEST -> {
                if (pose.body.visible) {
                    stack.pushPose();
                    pose.body.translateAndRotate(stack);
                    pass.draw(TORSO);
                    pass.draw(broken ? CHAINS : CLASPS);
                    stack.translate(0,1.25f/16,3.35f/16);
                    stack.mulPose(Axis.XP.rotation(trail));
                    pass.draw(CAPE);
                    stack.popPose();
                }
                pass.arm(pose.leftArm,1,slim);
                pass.arm(pose.rightArm,-1,slim);
            }
            case LEGS -> {
                pass.attached(pose.body,BELT);
                pass.attached(pose.leftLeg,LEFT_LEG);
                pass.attached(pose.rightLeg,RIGHT_LEG);
            }
            case FEET -> {
                pass.attached(pose.leftLeg,LEFT_BOOT);
                pass.attached(pose.rightLeg,RIGHT_BOOT);
            }
            default -> { }
        }
        stack.popPose();
    }

    private record Pass(ArmorMesh mesh, PoseStack stack, VertexConsumer out, int light, int overlay, int color) {
        void draw(Bone bone) {
            mesh.draw(bone,stack.last(),out,light,overlay,color);
        }

        void attached(ModelPart part, Bone bone) {
            if (!part.visible) return;
            stack.pushPose();
            part.translateAndRotate(stack);
            draw(bone);
            stack.popPose();
        }

        void arm(ModelPart arm, int side, boolean slim) {
            if (!arm.visible) return;
            stack.pushPose();
            arm.translateAndRotate(stack);
            if (slim) {
                // Alex has 3px sleeves centred half a pixel nearer the joint.
                stack.translate(-side*.30f/16,0,0);
                stack.scale(.80f,1,1);
            }
            draw(side>0 ? LEFT_ARM : RIGHT_ARM);
            // Separate overlapping shoulder plates from the visor during high blocks.
            float lift = (float)Math.min(1,Math.abs(Math.sin(arm.xRot)) + .55*Math.abs(Math.sin(arm.yRot)));
            stack.translate(side*lift*.66f/16,0,0);
            draw(side>0 ? LEFT_SHOULDER : RIGHT_SHOULDER);
            stack.popPose();
        }
    }
}
