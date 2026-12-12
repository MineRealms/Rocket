package cn.minerealms.astrathief;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

@net.neoforged.fml.common.EventBusSubscriber(modid = AstraThief.ID, value = Dist.CLIENT)
public final class ThiefRenderer extends HumanoidMobRenderer<ThiefEntity, HumanoidModel<ThiefEntity>> {
    private static final ResourceLocation TEXTURE = AstraThief.id("textures/entity/thief.png");

    private ThiefRenderer(EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER)), 0.5f);
    }

    @Override public ResourceLocation getTextureLocation(ThiefEntity thief) {
        return TEXTURE;
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(AstraThief.THIEF.get(), ThiefRenderer::new);
    }
}
