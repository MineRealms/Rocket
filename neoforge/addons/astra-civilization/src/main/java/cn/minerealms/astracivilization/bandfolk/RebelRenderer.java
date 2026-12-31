package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.client.renderer.MultiBufferSource;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

@net.neoforged.fml.common.EventBusSubscriber(modid = Bandfolk.ID, value = Dist.CLIENT)
public final class RebelRenderer extends HumanoidMobRenderer<RebelEntity, HumanoidModel<RebelEntity>> {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(Bandfolk.ID, "textures/entity/rebel.png");

    private RebelRenderer(EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER)), 0.5F);
        addLayer(new HumanoidArmorLayer<>(this,
                new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), context.getModelManager()));
    }

    @Override
    public void render(RebelEntity rebel, float yaw, float partial, PoseStack pose,
                       net.minecraft.client.renderer.MultiBufferSource buffers, int light) {
        if (rebel.getVehicle() != null && BuiltInRegistries.ENTITY_TYPE.getKey(rebel.getVehicle().getType())
                .equals(ResourceLocation.fromNamespaceAndPath("immersiveastra", "armored_vehicle"))) return;
        model.rightArmPose = rebel.isUsingItem() ? HumanoidModel.ArmPose.BOW_AND_ARROW
                : rebel.isAggressive() ? HumanoidModel.ArmPose.ITEM : HumanoidModel.ArmPose.EMPTY;
        super.render(rebel, yaw, partial, pose, buffers, light);
    }

    @Override public ResourceLocation getTextureLocation(RebelEntity rebel) { return TEXTURE; }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Bandfolk.REBEL.get(), RebelRenderer::new);
    }
}
