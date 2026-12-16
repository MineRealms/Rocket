package cn.minerealms.armory;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

final class AuroraRenderer extends EntityRenderer<AuroraMissile> {
    private final ItemRenderer items;
    private final BlockRenderDispatcher blocks;
    private final ItemStack model = new ItemStack(Armory.item(Gear.AURORA_MISSILE));

    AuroraRenderer(EntityRendererProvider.Context context) {
        super(context);
        items = context.getItemRenderer();
        blocks = context.getBlockRenderDispatcher();
    }

    @Override public ResourceLocation getTextureLocation(AuroraMissile e) {
        return net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS;
    }

    private void glint(PoseStack pose, MultiBufferSource buffers, Block block, double x, double y,
                       float width, float height) {
        pose.pushPose();
        pose.translate(x-width*.5,y-height*.5,-width*.5);
        pose.scale(width,height,width);
        blocks.renderSingleBlock(block.defaultBlockState(), pose, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    @Override public void render(AuroraMissile e, float yaw, float partial, PoseStack pose, MultiBufferSource b, int light) {
        super.render(e, yaw, partial, pose, b, light);
        float t = e.frame(partial);
        pose.pushPose();
        if (t < AuroraMissile.BLOOM) {
            pose.pushPose();
            pose.translate(0,2.1,0);
            pose.scale(1.4f,1.4f,1.4f);
            items.renderStatic(model, ItemDisplayContext.NONE, light, OverlayTexture.NO_OVERLAY, pose, b, e.level(), 0);
            pose.popPose();
            if (t > 0 && t < AuroraMissile.LIFT) {
                pose.mulPose(Axis.YP.rotationDegrees(t*3));
                for (int i = 0; i < 8; i++) {
                    pose.mulPose(Axis.YP.rotationDegrees(45));
                    glint(pose,b,Blocks.SEA_LANTERN,.66,.1 + t*.095,.09f,.15f);
                }
            } else if (t >= AuroraMissile.LIFT) {
                float pulse = .8f + .2f*(float)Math.cos(2*t);
                glint(pose,b,Blocks.SEA_LANTERN,0,-.34*pulse,.32f,.68f*pulse);
                glint(pose,b,Blocks.BLUE_ICE,0,-.95*pulse,.18f,.56f*pulse);
            }
        } else {
            float v = (t - AuroraMissile.BLOOM) / (AuroraMissile.END - AuroraMissile.BLOOM);
            float size = (float)Math.sin(Math.PI*v);
            if (size > .01f) {
                pose.mulPose(Axis.YP.rotationDegrees(t * 1.5f));
                for (int i = 0; i < 36; i++) {
                    pose.mulPose(Axis.YP.rotationDegrees(10));
                    double y = 1.6 * Math.sin(i * Math.PI / 6 + v * 4) - 5*v;
                    glint(pose,b,i%3 == 0 ? Blocks.SEA_LANTERN : Blocks.BLUE_ICE,
                            12 * (1 - (1-v)*(1-v)),y,.32f*size,(2.2f + i%4)*size);
                }
            }
        }
        pose.popPose();
    }
}
