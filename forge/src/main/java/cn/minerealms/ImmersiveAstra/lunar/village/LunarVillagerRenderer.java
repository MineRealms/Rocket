/*
 * The model geometry is from ModelAlienVillager in Galacticraft Legacy.
 * Copyright (c) 2023 Team Galacticraft. Licensed under the MIT License.
 * See META-INF/licenses/Galacticraft-Legacy.txt.
 */
package cn.minerealms.ImmersiveAstra.lunar.village;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.civilization.AlienFace;
import cn.minerealms.ImmersiveAstra.civilization.ResidentWeaponLayer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = IA.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class LunarVillagerRenderer extends MobRenderer<LunarVillager, LunarVillagerRenderer.LegacyModel> {
    private static final ModelLayerLocation LAYER = new ModelLayerLocation(LunarVillage.id("lunar_villager"), "main");
    private static final ResourceLocation TEXTURE = LunarVillage.id("textures/entity/lunar_villager.png");

    private LunarVillagerRenderer(EntityRendererProvider.Context context) {
        super(context, new LegacyModel(context.bakeLayer(LAYER)), 0.5f);
        model.expressions(AlienFace.Style.LUNAR, TEXTURE);
        addLayer(new ResidentWeaponLayer<>(this, context.getItemInHandRenderer()));
    }

    @SubscribeEvent public static void layers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(LAYER, LegacyModel::layer);
    }

    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(LunarVillage.VILLAGER.get(), LunarVillagerRenderer::new);
    }

    @Override public ResourceLocation getTextureLocation(LunarVillager mob) {
        return TEXTURE;
    }

    @Override protected void scale(LunarVillager mob, PoseStack pose, float partialTick) {
        pose.scale(0.9375f, 0.9375f, 0.9375f);
    }

    static final class LegacyModel extends AlienFace.Model<LunarVillager> implements ArmedModel {
        private final ModelPart root;
        private final ModelPart head;
        private final ModelPart rightLeg;
        private final ModelPart leftLeg;
        private final ModelPart folded, rightArm, leftArm;

        LegacyModel(ModelPart root) {
            this.root = root;
            head = root.getChild("head");
            rightLeg = root.getChild("right_leg");
            leftLeg = root.getChild("left_leg");
            folded = root.getChild("arms");
            rightArm = root.getChild("right_arm");
            leftArm = root.getChild("left_arm");
        }

        static LayerDefinition layer() {
            var mesh = new MeshDefinition();
            var root = mesh.getRoot();
            var head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0)
                    .addBox(-4, -10, -4, 8, 10, 8, new CubeDeformation(0.001f))
                    .texOffs(32, 0).addBox(-4, -16, -4, 8, 8, 8, new CubeDeformation(0.5f)), PartPose.ZERO);
            head.addOrReplaceChild("nose", CubeListBuilder.create().texOffs(24, 0)
                    .addBox(-1, -1, -6, 2, 4, 2, new CubeDeformation(0.002f)), PartPose.offset(0, -2, 0));
            root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(16, 20)
                    .addBox(-4, 0, -3, 8, 12, 6, new CubeDeformation(0.003f))
                    .texOffs(0, 38).addBox(-4, 0, -3, 8, 18, 6, new CubeDeformation(0.504f)), PartPose.ZERO);
            root.addOrReplaceChild("arms", CubeListBuilder.create().texOffs(44, 22)
                    .addBox(-8, -2, -2, 4, 8, 4, new CubeDeformation(0.005f))
                    .texOffs(44, 22).addBox(4, -2, -2, 4, 8, 4, new CubeDeformation(0.0001f))
                    .texOffs(40, 38).addBox(-4, 2, -2, 8, 4, 4, new CubeDeformation(0.0004f)),
                    PartPose.offsetAndRotation(0, 3, -1, -0.75f, 0, 0));
            root.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(44, 22)
                    .addBox(-2, -2, -2, 4, 8, 4), PartPose.offset(-6, 3, 0));
            root.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(44, 22)
                    .addBox(-2, -2, -2, 4, 8, 4), PartPose.offset(6, 3, 0));
            root.addOrReplaceChild("right_leg", CubeListBuilder.create().texOffs(0, 22)
                    .addBox(-2, 0, -2, 4, 12, 4), PartPose.offset(-2, 12, 0));
            root.addOrReplaceChild("left_leg", CubeListBuilder.create().texOffs(0, 22).mirror()
                    .addBox(-2, 0, -2, 4, 12, 4), PartPose.offset(2, 12, 0));
            return LayerDefinition.create(mesh, 64, 64);
        }

        @Override public ModelPart root() {
            return root;
        }

        @Override public void translateToHand(HumanoidArm arm, PoseStack pose) {
            (arm == HumanoidArm.RIGHT ? rightArm : leftArm).translateAndRotate(pose);
            pose.translate(0, -.14, 0);
        }

        @Override public void setupAnim(LunarVillager mob, float time, float strength, float age, float yaw, float pitch) {
            ModelPart body = root.getChild("body");
            resetPosture(body, rightArm, leftArm);
            head.yRot = yaw * Mth.DEG_TO_RAD;
            head.xRot = pitch * Mth.DEG_TO_RAD;
            rightLeg.xRot = Mth.cos(time * 0.6662f) * 0.7f * strength;
            leftLeg.xRot = Mth.cos(time * 0.6662f + Mth.PI) * 0.7f * strength;
            rightArm.xRot = leftLeg.xRot * .5f;
            leftArm.xRot = rightLeg.xRot * .5f;
            var hand = mob.getMainArm() == HumanoidArm.RIGHT ? rightArm : leftArm;
            hand.xRot -= attackTime * 1.8f;
            boolean busy = attackTime > 0 || AlienFace.busy(mob);
            acting.apply(mob, age, head, body, rightArm, leftArm, busy);
            folded.visible = attackTime == 0 && !ResidentWeaponLayer.weaponsDrawn(mob)
                    && (busy || !acting.movesHand());
            folded.xRot = -.75f - .14f * acting.tension() - .11f*acting.intake();
            rightArm.visible = leftArm.visible = !folded.visible;
            head.getChild("nose").xRot = -.15f * acting.speech() + .095f*acting.acknowledge();
        }
    }
}
