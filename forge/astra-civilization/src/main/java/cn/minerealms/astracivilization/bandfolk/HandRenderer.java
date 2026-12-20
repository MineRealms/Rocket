package cn.minerealms.astracivilization.bandfolk;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.VillagerRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.resources.ResourceLocation;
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
public final class HandRenderer extends HumanoidMobRenderer<Villager, HumanoidModel<Villager>> {
    private static final ResourceLocation LORD = skin("lord");
    private static final Map<BandData.Profession, ResourceLocation> UNIFORMS = Map.of(
            BandData.Profession.TRADER, skin("trader"),
            BandData.Profession.FARMHAND, skin("farmhand"),
            BandData.Profession.HAULER, skin("hauler"),
            BandData.Profession.WARDEN, skin("warden"));
    private final VillagerRenderer vanilla;

    private HandRenderer(EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER)), 0.48F);
        vanilla = new VillagerRenderer(context);
        layers.removeIf(ItemInHandLayer.class::isInstance);
        addLayer(new HeldGearLayer(this, context));
        addLayer(new HumanoidArmorLayer<>(this,
                new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)),
                context.getModelManager()));
    }

    @Override public ResourceLocation getTextureLocation(Villager villager) {
        if (villager instanceof HandEntity hand)
            return hand.isVillageLord() ? LORD : UNIFORMS.get(hand.profession());
        return vanilla.getTextureLocation(villager);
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
        super.render(villager, yaw, partial, pose, buffers, light);
    }

    private static final class HeldGearLayer extends ItemInHandLayer<Villager, HumanoidModel<Villager>> {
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
