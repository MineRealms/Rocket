package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcActing;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.VillagerRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = Bandfolk.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class HandRenderer extends HumanoidMobRenderer<Villager, HandRenderer.HandModel> {
    private static final ResourceLocation LORD = skin("lord");
    private static final Map<BandData.Profession, ResourceLocation> UNIFORMS = Map.of(
            BandData.Profession.TRADER, skin("trader"),
            BandData.Profession.FARMHAND, skin("farmhand"),
            BandData.Profession.HAULER, skin("hauler"),
            BandData.Profession.WARDEN, skin("warden"));
    private final VillagerRenderer vanilla;
    private final Map<ResourceLocation, ResourceLocation> portraits = new HashMap<>();

    private HandRenderer(EntityRendererProvider.Context context) {
        super(context, new HandModel(context.bakeLayer(ModelLayers.PLAYER)), 0.48F);
        vanilla = new VillagerRenderer(context);
        portraits.put(LORD, NpcActing.skin(LORD));
        for (var skin : UNIFORMS.values()) portraits.put(skin, NpcActing.skin(skin));
        layers.removeIf(ItemInHandLayer.class::isInstance);
        addLayer(new HeldGearLayer(this, context));
        addLayer(new HumanoidArmorLayer<>(this,
                new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)),
                context.getModelManager()));
    }

    @Override public ResourceLocation getTextureLocation(Villager villager) {
        if (!(villager instanceof HandEntity hand)) return vanilla.getTextureLocation(villager);
        var uniform = hand.isVillageLord() ? LORD : UNIFORMS.get(hand.profession());
        return model.drawFace ? portraits.get(uniform) : uniform;
    }

    @Override public void render(Villager villager, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        if (!(villager instanceof HandEntity hand)) {
            vanilla.render(villager, yaw, partial, pose, buffers, light);
            return;
        }
        model.leftArmPose = HumanoidModel.ArmPose.EMPTY;
        model.rightArmPose = HumanoidModel.ArmPose.EMPTY;
        if (hand.isUsingItem() && hand.getUseItem().getItem() instanceof BowItem) {
            var arm = hand.getUsedItemHand() == InteractionHand.MAIN_HAND ? hand.getMainArm() : hand.getMainArm().getOpposite();
            if (arm == HumanoidArm.LEFT) model.leftArmPose = HumanoidModel.ArmPose.BOW_AND_ARROW;
            else model.rightArmPose = HumanoidModel.ArmPose.BOW_AND_ARROW;
        }
        var uniform = hand.isVillageLord() ? LORD : UNIFORMS.get(hand.profession());
        model.frame = NpcActing.sample(hand, hand.tickCount + partial);
        model.drawFace = model.frame.detail() != 0 && !portraits.get(uniform).equals(uniform);
        model.spectacles = uniform.equals(UNIFORMS.get(BandData.Profession.TRADER));
        try {
            super.render(villager, yaw, partial, pose, buffers, light);
        } finally {
            model.drawFace = false;
            model.frame = null;
        }
    }

    static final class HandModel extends HumanoidModel<Villager> {
        private NpcActing.Frame frame;
        private boolean drawFace, spectacles;

        HandModel(ModelPart root) { super(root); }

        @Override public void setupAnim(Villager entity, float stride, float amount, float age, float yaw, float pitch) {
            // The vanilla swimming lerp otherwise starts from the previous resident's head pose.
            head.xRot = pitch * Mth.DEG_TO_RAD;
            head.zRot = 0;
            body.yRot = rightArm.z = leftArm.z = 0;
            super.setupAnim(entity, stride, amount, age, yaw, pitch);
            if (frame == null || frame.detail() == 0 || !(entity instanceof HandEntity hand)
                    || hand.combatReady() || attackTime > 0 || swimAmount > 0 || hand.isUsingItem()) return;
            boolean busy = !hand.workTool().isEmpty()
                    || !hand.getMainHandItem().isEmpty() && hand.displaysGear(InteractionHand.MAIN_HAND)
                    || !hand.getOffhandItem().isEmpty() && hand.displaysGear(InteractionHand.OFF_HAND);
            NpcActing.animate(frame, hand, head, body, rightArm, leftArm, busy);
            if (!busy && !hand.isPassenger() && !hand.isCrouching() && !hand.swinging
                    && !hand.isFallFlying() && !hand.isVisuallySwimming()) {
                // The shoulder seams on this rig can rise independently of the chest.
                float lift = NpcActing.shoulderLift(frame);
                rightArm.y -= lift;
                leftArm.y -= lift;
                float tilt = frame.focus() * .1f + frame.shy() * .12f + frame.care() * .13f
                        + frame.amount("DOUBT") * .12f + frame.yawn() * .08f;
                var nuance = frame.nuance();
                float shrug = frame.amount("DOUBT") * .39f - .42f*nuance.asymmetry()
                        - .28f*frame.attention().arch();
                rightArm.y -= shrug;
                leftArm.y += shrug;
                if (frame.mood().equals("HELP") || frame.mood().equals("LEARNED")) tilt += .14f * frame.posture();
                float roll = tilt * (hand.getMainArm() == HumanoidArm.RIGHT ? 1 : -1)
                        + .125f*nuance.asymmetry() + .024f*nuance.tremor() + .067f*frame.attention().follow();
                head.zRot = Mth.clamp(head.zRot+roll,-.26f,.26f);
            }
            hat.copyFrom(head);
        }

        @Override public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay,
                                             float red, float green, float blue, float alpha) {
            super.renderToBuffer(pose, buffer, light, overlay, red, green, blue, alpha);
            if (!drawFace || !head.visible || head.skipDraw) return;
            pose.pushPose();
            if (young) { // Match the HumanoidModel head pass of AgeableListModel.
                pose.scale(.75f, .75f, .75f);
                pose.translate(0, 1, 0);
            }
            head.translateAndRotate(pose);
            NpcActing.face(frame, pose.last(), buffer, light, overlay, red, green, blue, alpha, spectacles);
            pose.popPose();
        }
    }

    private static final class HeldGearLayer extends ItemInHandLayer<Villager, HandModel> {
        HeldGearLayer(HandRenderer renderer, EntityRendererProvider.Context context) {
            super(renderer, context.getItemInHandRenderer());
        }

        @Override public void render(PoseStack pose, MultiBufferSource buffers, int light, Villager entity,
                                     float stride, float amount, float partial, float age, float yaw, float pitch) {
            if (entity instanceof HandEntity hand && !hand.workTool().isEmpty() && !hand.combatReady() && !hand.isUsingItem()) {
                var arm = hand.getMainArm();
                var display = arm == HumanoidArm.LEFT ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                        : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
                super.renderArmWithItem(hand, hand.workTool(), display, arm, pose, buffers, light);
                return;
            }
            super.render(pose, buffers, light, entity, stride, amount, partial, age, yaw, pitch);
        }

        @Override protected void renderArmWithItem(LivingEntity entity, ItemStack stack,
                ItemDisplayContext perspective, HumanoidArm arm, PoseStack pose, MultiBufferSource buffers, int light) {
            if (entity instanceof HandEntity hand) {
                var handSlot = arm == hand.getMainArm() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
                if (!hand.displaysGear(handSlot)) return;
            }
            super.renderArmWithItem(entity, stack, perspective, arm, pose, buffers, light);
        }
    }

    private static ResourceLocation skin(String role) {
        return ResourceLocation.fromNamespaceAndPath(Bandfolk.ID, "textures/entity/hand_" + role + ".png");
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(EntityType.VILLAGER, HandRenderer::new);
    }
}
