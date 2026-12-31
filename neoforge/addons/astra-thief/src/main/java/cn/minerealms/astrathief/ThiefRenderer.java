package cn.minerealms.astrathief;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

@net.neoforged.fml.common.EventBusSubscriber(modid = AstraThief.ID, value = Dist.CLIENT)
public final class ThiefRenderer extends HumanoidMobRenderer<ThiefEntity, HumanoidModel<ThiefEntity>> {
    private static final ResourceLocation TEXTURE = AstraThief.id("textures/entity/thief.png");

    private ThiefRenderer(EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER)), 0.5f);
        addLayer(new HumanoidArmorLayer<>(this,
                new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), context.getModelManager()));
    }

    @Override
    protected void setupRotations(ThiefEntity thief, PoseStack pose, float bob, float bodyRot,
                                  float age, float partial) {
        super.setupRotations(thief, pose, bob, bodyRot, age, partial);
        float swim = thief.getSwimAmount(partial);
        if (swim <= 0 || !thief.isAlive()) return;
        float pitch = Mth.lerp(partial, thief.xRotO, thief.getXRot());
        pose.rotateAround(Axis.XP.rotationDegrees(swim * (-75 - Mth.clamp(pitch, -70, 70))),
                0, thief.getBbHeight() * .5f, 0);
    }

    @Override public ResourceLocation getTextureLocation(ThiefEntity thief) {
        return TEXTURE;
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(AstraThief.THIEF.get(), ThiefRenderer::new);
        event.registerEntityRenderer(AstraThief.MARTIAN_THIEF.get(), ThiefRenderer::new);
        event.registerEntityRenderer(AstraThief.VENUSIAN_THIEF.get(), ThiefRenderer::new);
    }
}
