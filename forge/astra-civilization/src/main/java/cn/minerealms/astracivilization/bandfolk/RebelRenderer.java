package cn.minerealms.astracivilization.bandfolk;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = Bandfolk.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class RebelRenderer extends HumanoidMobRenderer<RebelEntity, HumanoidModel<RebelEntity>> {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(Bandfolk.ID, "textures/entity/rebel.png");

    private RebelRenderer(EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER)), 0.5F);
    }

    @Override public void render(RebelEntity rebel, float yaw, float partial, PoseStack pose,
            MultiBufferSource buffers, int light) {
        if (rebel.getVehicle() != null && net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES
                .getKey(rebel.getVehicle().getType()).toString().equals("immersiveastra:armored_vehicle")) return;
        model.rightArmPose = rebel.isUsingItem() ? HumanoidModel.ArmPose.BOW_AND_ARROW
                : rebel.isAggressive() ? HumanoidModel.ArmPose.ITEM : HumanoidModel.ArmPose.EMPTY;
        super.render(rebel, yaw, partial, pose, buffers, light);
    }

    @Override public ResourceLocation getTextureLocation(RebelEntity rebel) { return TEXTURE; }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Bandfolk.REBEL.get(), RebelRenderer::new);
    }
}
