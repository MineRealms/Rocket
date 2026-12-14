package cn.minerealms.ImmersiveAstra.hv.client;

import cn.minerealms.ImmersiveAstra.hv.AlfheimSkiff;
import cn.minerealms.ImmersiveAstra.hv.ArcaneContent;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "immersiveastra", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AlfheimSkiffRenderer extends EntityRenderer<AlfheimSkiff> {
    private final BlockRenderDispatcher blocks;

    private AlfheimSkiffRenderer(EntityRendererProvider.Context context) {
        super(context);
        blocks = context.getBlockRenderDispatcher();
        shadowRadius = .7f;
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ArcaneContent.ALFHEIM_SKIFF.get(), AlfheimSkiffRenderer::new);
    }

    @Override public ResourceLocation getTextureLocation(AlfheimSkiff craft) {
        return ResourceLocation.parse("minecraft:textures/atlas/blocks.png");
    }

    @Override public void render(AlfheimSkiff craft, float yaw, float partialTick, PoseStack pose,
                                 MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        part(Blocks.POLISHED_BLACKSTONE, pose, buffers, light, -.54, .06, -.79, 1.08f, .23f, 1.58f);
        part(Blocks.WAXED_OXIDIZED_COPPER, pose, buffers, light, -.7, .26, -.68, 1.4f, .17f, 1.36f);
        part(Blocks.PURPUR_PILLAR, pose, buffers, light, -.46, .40, -.26, .92f, .14f, .72f);
        part(Blocks.WAXED_CUT_COPPER, pose, buffers, light, -.28, .42, .52, .56f, .23f, .22f);
        part(Blocks.WAXED_CUT_COPPER, pose, buffers, light, -.33, .32, .74, .66f, .1f, .24f);
        for (int side : new int[]{-1, 1}) {
            double x = side == -1 ? -.78 : .45;
            part(Blocks.WAXED_CUT_COPPER, pose, buffers, light, x, .42, -.69, .33f, .21f, 1.18f);
            part(side < 0 ? Blocks.AMETHYST_BLOCK : Blocks.SEA_LANTERN, pose, buffers, LightTexture.FULL_BRIGHT,
                    x + .035, .55, -.59, .26f, .20f, .48f);
        }
        pose.popPose();
        super.render(craft, yaw, partialTick, pose, buffers, light);
    }

    private void part(Block material, PoseStack pose, MultiBufferSource buffers, int light,
                      double x, double y, double z, float width, float height, float length) {
        pose.pushPose();
        pose.translate(x, y, z);
        pose.scale(width, height, length);
        blocks.renderSingleBlock(material.defaultBlockState(), pose, buffers, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
}
