package cn.minerealms.ImmersiveAstra.frontier.europa;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.civilization.AlienFace;
import cn.minerealms.ImmersiveAstra.civilization.ResidentWeaponLayer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = IA.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class EuropaRenderer<T extends Mob> extends MobRenderer<T, EuropaRenderer.Model<T>> {
    private enum Shape { MEDUSAN, LEADER, KRILL, JELLY }

    private final Shape shape;
    private final ResourceLocation texture;

    private EuropaRenderer(EntityRendererProvider.Context context, Shape shape, String texture, float shadow) {
        super(context, new Model<>(shape), shadow);
        this.shape = shape;
        this.texture = Europa.id("textures/entity/europa_" + texture + ".png");
        if (shape == Shape.MEDUSAN || shape == Shape.LEADER) {
            model.expressions(AlienFace.Style.MEDUSAN, this.texture);
            addLayer(new ResidentWeaponLayer<>(this, context.getItemInHandRenderer()));
        }
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Europa.RESIDENT.get(), ctx -> new EuropaRenderer<>(ctx, Shape.MEDUSAN, "medusan", .36f));
        event.registerEntityRenderer(Europa.LEADER.get(), ctx -> new EuropaRenderer<>(ctx, Shape.LEADER, "medusan_leader", .44f));
        event.registerEntityRenderer(Europa.KRILL.get(), ctx -> new EuropaRenderer<>(ctx, Shape.KRILL, "giant_krill", 1));
        event.registerEntityRenderer(Europa.JELLY.get(), ctx -> new EuropaRenderer<>(ctx, Shape.JELLY, "super_jellyfish", .8f));
    }

    @Override public ResourceLocation getTextureLocation(T mob) { return texture; }

    @Override protected void scale(T mob, PoseStack pose, float partialTicks) {
        if (shape == Shape.LEADER) pose.scale(1.15f, 1.15f, 1.15f);
        if (shape == Shape.JELLY && mob instanceof EuropaPredator predator) {
            float scale = predator.bellWidth() * .5f;
            pose.scale(scale, 1, scale);
        }
    }

    static final class Model<T extends Mob> extends AlienFace.Model<T> implements ArmedModel {
        private final ModelPart root;
        private final ModelPart face;
        private final ModelPart[] limbs;

        Model(Shape shape) {
            super(RenderType::entityTranslucent);
            var mesh = new MeshDefinition();
            var body = mesh.getRoot();
            boolean humanoid = shape == Shape.MEDUSAN || shape == Shape.LEADER;
            if (humanoid) {
                body.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 32)
                        .addBox(-4, 3, -2, 8, 10, 4), PartPose.ZERO);
                var head = CubeListBuilder.create().texOffs(0, 0).addBox(-5, -4, -4, 10, 7, 8);
                if (shape == Shape.LEADER)
                    head.texOffs(0, 55).addBox(-6, -6, -3, 2, 4, 6).addBox(4, -6, -3, 2, 4, 6)
                            .addBox(-3, -7, -4, 6, 3, 2);
                var face = body.addOrReplaceChild("face", head, PartPose.ZERO);
                face.addOrReplaceChild("eyes", CubeListBuilder.create().texOffs(40, 16)
                        .addBox(-3, -1, -4.2f, 2, 2, 1).addBox(1, -1, -4.2f, 2, 2, 1), PartPose.ZERO);
                face.addOrReplaceChild("bell", CubeListBuilder.create().texOffs(38, 0)
                        .addBox(-6, -3, -5, 12, 3, 10), PartPose.ZERO);
                for (int i = 0; i < 4; i++) {
                    int side = (i & 1) == 0 ? -1 : 1;
                    boolean arm = i < 2;
                    body.addOrReplaceChild("limb" + i, CubeListBuilder.create().texOffs(40, 34)
                            .addBox(-1.5f, 0, -1.5f, 3, arm ? 10 : 11, 3),
                            PartPose.offset(side * (arm ? 5 : 2.1f), arm ? 4 : 13, 0));
                }
            } else if (shape == Shape.KRILL) {
                body.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 0)
                        .addBox(-9, 8, -16, 18, 9, 29)
                        .texOffs(0, 42).addBox(-6, 11, 9, 12, 7, 10)
                        .texOffs(50, 41).addBox(-11, 13, 17, 22, 3, 8), PartPose.ZERO);
                body.addOrReplaceChild("face", CubeListBuilder.create().texOffs(0, 72)
                        .addBox(-5, -2, -5, 10, 6, 8)
                        .texOffs(42, 72).addBox(-7, -3, -13, 1, 1, 12).addBox(6, -3, -13, 1, 1, 12),
                        PartPose.offset(0, 12, -16));
                for (int i = 0; i < 8; i++) {
                    int side = (i & 1) == 0 ? -1 : 1;
                    body.addOrReplaceChild("limb" + i, CubeListBuilder.create().texOffs(57, 82)
                            .addBox(side < 0 ? -5 : 0, 0, -1, 5, 6, 2),
                            PartPose.offset(side * 7, 15, -10 + i / 2 * 6));
                }
            } else {
                body.addOrReplaceChild("face", CubeListBuilder.create().texOffs(0, 0)
                        .addBox(-12, -7, -12, 24, 8, 24)
                        .texOffs(0, 36).addBox(-15, -1, -15, 30, 6, 30)
                        .texOffs(0, 76).addBox(-8, -10, -8, 16, 4, 16), PartPose.ZERO);
                for (int i = 0; i < 8; i++) {
                    double angle = i * Math.PI / 4;
                    body.addOrReplaceChild("limb" + i, CubeListBuilder.create().texOffs(75, 78)
                            .addBox(-1.5f, 0, -1.5f, 3, 12, 3)
                            .texOffs(89, 78).addBox(-1, 12, -1, 2, 7, 2),
                            PartPose.offset((float)Math.cos(angle) * 10, 5, (float)Math.sin(angle) * 10));
                }
            }
            root = LayerDefinition.create(mesh, 128, 128).bakeRoot();
            face = root.getChild("face");
            limbs = new ModelPart[humanoid ? 4 : 8];
            for (int i = 0; i < limbs.length; i++) limbs[i] = root.getChild("limb" + i);
        }

        @Override public ModelPart root() { return root; }

        @Override public void translateToHand(HumanoidArm arm, PoseStack pose) {
            limbs[arm == HumanoidArm.RIGHT ? 0 : 1].translateAndRotate(pose);
            pose.translate(0, .40, 0);
        }

        @Override public void setupAnim(T mob, float stride, float speed, float age, float yaw, float pitch) {
            if (limbs.length == 4) {
                ModelPart body = root.getChild("body");
                resetPosture(body, limbs[0], limbs[1]);
                face.yRot = yaw * Mth.DEG_TO_RAD;
                face.xRot = pitch * Mth.DEG_TO_RAD;
                for (int i = 0; i < limbs.length; i++)
                    limbs[i].xRot = Mth.cos(stride * .6662f + ((i == 0 || i == 3) ? Mth.PI : 0)) * speed * .8f;
                limbs[mob.getMainArm() == HumanoidArm.RIGHT ? 0 : 1].xRot -= mob.getAttackAnim(0) * 1.1f;
                boolean busy = attackTime > 0 || AlienFace.busy(mob);
                acting.apply(mob, age, face, body, limbs[0], limbs[1], busy);
                face.getChild("eyes").y = acting.hasFace() ? 1 : 0;
                // A second quick contraction interrupts the usual slow wave
                // when alarmed. Keep the leader's crown on the rigid head.
                float phase = age * .16f + (mob.getUUID().hashCode() & 31);
                float pulse = acting.near() && !mob.isSleeping() ? Mth.sin(phase) * .045f
                        + Mth.sin(phase * 3) * .087f * acting.tension() : 0;
                float lift = pulse + .095f * acting.spread() + .032f*acting.accent()
                        + .104f*acting.intake() - .069f*acting.acknowledge();
                var bell = face.getChild("bell");
                bell.xScale = bell.zScale = 1 + lift;
                bell.yScale = 1 - .64f * lift;
                bell.y = -.32f * acting.tension();
                bell.zRot = .051f*acting.orient();
                if (!busy) {
                    // The bell contracts first. The two trailing limbs
                    // catch the wave as the body settles back into place.
                    float trail = acting.trailing();
                    limbs[0].zRot += lift + .21f*trail;
                    limbs[1].zRot -= lift + .21f*trail;
                    limbs[0].yRot += .14f*trail;
                    limbs[1].yRot -= .14f*trail;
                }
            } else {
                float strike = mob.getAttackAnim(0) * .8f;
                for (int i = 0; i < limbs.length; i++) {
                    limbs[i].xRot = Mth.sin(age * .26f + i * .85f) * .23f - strike;
                    limbs[i].zRot = Mth.cos(age * .22f + i) * .14f;
                }
            }
        }
    }
}
