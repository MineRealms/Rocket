package cn.minerealms.ImmersiveAstra.bandfolk;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Locale;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.*;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="bandfolk", value=Dist.CLIENT, bus=Mod.EventBusSubscriber.Bus.MOD)
public final class HandRenderer extends HumanoidMobRenderer<HandEntity,HumanoidModel<HandEntity>> {
    private HandRenderer(EntityRendererProvider.Context context) {
        super(context,new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER)),0.48F);
        addLayer(new HumanoidArmorLayer<>(this,new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)),context.getModelManager()));
        addLayer(new ItemInHandLayer<HandEntity,HumanoidModel<HandEntity>>(this,context.getItemInHandRenderer()) {
            @Override public void render(PoseStack pose, MultiBufferSource buffer,int light,HandEntity hand,
                    float walk,float amount,float partial,float age,float yaw,float pitch) {
                if (!hand.getMainHandItem().isEmpty()) return;
                Item prop=switch(hand.profession()) {
                    case TRADER -> Items.EMERALD;
                    case FARMHAND -> Items.WHEAT;
                    case HAULER -> Items.CHEST;
                    case WARDEN -> Items.WOODEN_SWORD;
                };
                HumanoidArm arm=hand.getMainArm();
                renderArmWithItem(hand,new ItemStack(prop),arm==HumanoidArm.RIGHT ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND :
                        ItemDisplayContext.THIRD_PERSON_LEFT_HAND,arm,pose,buffer,light);
            }
        });
    }
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Bandfolk.HAND.get(),HandRenderer::new);
    }
    @Override public ResourceLocation getTextureLocation(HandEntity hand) {
        return ResourceLocation.fromNamespaceAndPath("bandfolk","textures/entity/hand_"+hand.profession().name().toLowerCase(Locale.ROOT)+".png");
    }
}
