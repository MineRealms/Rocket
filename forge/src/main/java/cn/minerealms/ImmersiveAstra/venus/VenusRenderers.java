package cn.minerealms.ImmersiveAstra.venus;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.civilization.AlienFace;
import cn.minerealms.ImmersiveAstra.civilization.ResidentWeaponLayer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = IA.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class VenusRenderers {
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(VenusContent.GLIDER.get(), GliderRenderer::new);
        event.registerEntityRenderer(VenusContent.RESIDENT.get(), ResidentRenderer::new);
    }

    private static final class GliderRenderer extends MobRenderer<SulfurGlider, GliderModel> {
        GliderRenderer(EntityRendererProvider.Context context) {
            super(context, new GliderModel(), 0.42f);
        }

        @Override public ResourceLocation getTextureLocation(SulfurGlider entity) {
            return VenusContent.id("textures/entity/sulfur_glider.png");
        }
    }

    private static final class ResidentRenderer extends MobRenderer<VenusResident, ResidentModel> {
        ResidentRenderer(EntityRendererProvider.Context context) {
            super(context, new ResidentModel(), 0.43f);
            addLayer(new HumanoidArmorLayer<>(this,
                    new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                    new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), context.getModelManager()));
            addLayer(new ResidentWeaponLayer<>(this, context.getItemInHandRenderer(), true));
        }

        @Override public ResourceLocation getTextureLocation(VenusResident entity) {
            return VenusContent.id("textures/entity/venus_resident.png");
        }
    }

    private abstract static class VenusModel<T extends Mob> extends HierarchicalModel<T> {
        final ModelPart frame;

        VenusModel(MeshDefinition mesh) {
            frame = LayerDefinition.create(mesh, 64, 64).bakeRoot();
        }

        @Override public ModelPart root() {
            return frame;
        }
    }

    private static final class GliderModel extends VenusModel<SulfurGlider> {
        private final ModelPart body;
        private final ModelPart left;
        private final ModelPart right;
        private final ModelPart rudder;

        GliderModel() {
            super(mesh());
            body = frame.getChild("body");
            left = body.getChild("left");
            right = body.getChild("right");
            rudder = body.getChild("rudder");
        }

        private static MeshDefinition mesh() {
            var mesh = new MeshDefinition();
            var body = mesh.getRoot().addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 0)
                    .addBox(-4, -3, -8, 8, 5, 15).texOffs(0, 22).addBox(-2, -2, -12, 4, 3, 5)
                    .texOffs(27, 23).addBox(-5, -2, -6, 10, 3, 4), PartPose.offset(0, 17, 0));
            body.addOrReplaceChild("left", wing(false), PartPose.offset(-4, -1, -3));
            body.addOrReplaceChild("right", wing(true), PartPose.offset(4, -1, -3));
            body.addOrReplaceChild("rudder", CubeListBuilder.create().texOffs(0, 46)
                    .addBox(-3, -1, 0, 6, 2, 8).texOffs(32, 49).addBox(-1, -4, 4, 2, 3, 5),
                    PartPose.offset(0, 0, 6));
            return mesh;
        }

        private static CubeListBuilder wing(boolean right) {
            return CubeListBuilder.create().texOffs(0, 32).mirror(right)
                    .addBox(right ? 0 : -12, 0, -2, 12, 1, 7)
                    .texOffs(34, 33).addBox(right ? 9 : -17, 0, 1, 8, 1, 5);
        }

        @Override public void setupAnim(SulfurGlider entity, float swing, float amount, float age, float yaw, float pitch) {
            float wing = entity.isDiving() ? 0.19f : Mth.cos(age * 0.42f) * 0.33f;
            body.xRot = entity.isDiving() ? 0.52f : 0.07f;
            left.zRot = wing;
            right.zRot = -wing;
            left.yRot = entity.isDiving() ? 0.28f : 0;
            right.yRot = -left.yRot;
            rudder.yRot = Mth.sin(age * 0.15f) * 0.14f;
        }
    }

    private static final class ResidentModel extends HumanoidModel<VenusResident> {
        private final AlienFace acting = new AlienFace();

        ResidentModel() {
            super(LayerDefinition.create(mesh(), 64, 64).bakeRoot());
            acting.bind(AlienFace.Style.VENUS, VenusContent.id("textures/entity/venus_resident.png"));
        }

        @Override public void setupAnim(VenusResident mob, float swing, float amount, float age, float yaw, float pitch) {
            body.resetPose();
            rightArm.resetPose();
            leftArm.resetPose();
            super.setupAnim(mob, swing, amount, age, yaw, pitch);
            acting.apply(mob, age, head, body, rightArm, leftArm, attackTime > 0 || AlienFace.busy(mob));
            hat.copyFrom(head);
        }

        @Override public void renderToBuffer(PoseStack stack, VertexConsumer out, int light, int overlay,
                                              float r, float g, float b, float a) {
            super.renderToBuffer(stack, out, light, overlay, r, g, b, a);
            if (young) {
                // Match the head transform of 1.20.1 HumanoidModel.
                stack.pushPose();
                stack.scale(.75f, .75f, .75f);
                stack.translate(0, 1, 0);
            }
            acting.draw(stack, out, light, overlay, r, g, b, a);
            if (young) stack.popPose();
        }

        private static MeshDefinition mesh() {
            var mesh = HumanoidModel.createMesh(CubeDeformation.NONE, 0);
            var root = mesh.getRoot();
            root.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
            // Leave a quarter unit below the outer armor shell for the visor pixels.
            root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0).addBox(-4, -8, -4, 8, 8, 8)
                    .texOffs(32, 0).addBox(-5, -6, -4.75f, 10, 3, 2), PartPose.ZERO);
            root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 18).addBox(-4, 0, -3, 8, 12, 6)
                    .texOffs(30, 18).addBox(-5, 0, -4, 10, 3, 8), PartPose.ZERO);
            root.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(32, 35)
                    .addBox(-3, -2, -2, 4, 12, 4), PartPose.offset(-5, 2, 0));
            root.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(32, 35).mirror()
                    .addBox(-1, -2, -2, 4, 12, 4), PartPose.offset(5, 2, 0));
            root.addOrReplaceChild("right_leg", CubeListBuilder.create().texOffs(0, 45)
                    .addBox(-2, 0, -2, 4, 12, 4), PartPose.offset(-1.9f, 12, 0));
            root.addOrReplaceChild("left_leg", CubeListBuilder.create().texOffs(0, 45).mirror()
                    .addBox(-2, 0, -2, 4, 12, 4), PartPose.offset(1.9f, 12, 0));
            return mesh;
        }
    }

    private VenusRenderers() {}
}
