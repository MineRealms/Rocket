package cn.minerealms.armory;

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

/** A lighthouse suspended above the desk. All pieces use the normal block render pipeline. */
final class ColossusRenderer extends EntityRenderer<Colossus> {
    private final BlockRenderDispatcher blocks;
    private static final Block WHITE = Blocks.SMOOTH_QUARTZ;
    private static final Block DARK = Blocks.POLISHED_DEEPSLATE;
    private static final Block TRIM = Blocks.WEATHERED_CUT_COPPER;
    private static final Block LAMP = Blocks.SEA_LANTERN;

    ColossusRenderer(EntityRendererProvider.Context context) {
        super(context);
        blocks = context.getBlockRenderDispatcher();
    }

    @Override public ResourceLocation getTextureLocation(Colossus echo) {
        return net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS;
    }

    private void box(PoseStack pose, MultiBufferSource buffers, int light, Block block,
                     double x, double y, double z, float w, float h, float d) {
        pose.pushPose();
        pose.translate(x - w / 2, y - h / 2, z - d / 2);
        pose.scale(w, h, d);
        blocks.renderSingleBlock(block.defaultBlockState(), pose, buffers,
                block == LAMP ? LightTexture.FULL_BRIGHT : light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    @Override public void render(Colossus echo, float yaw, float partial, PoseStack p, MultiBufferSource b, int l) {
        super.render(echo, yaw, partial, p, b, l);
        float t = echo.tickCount + partial;
        float bob = (float)Math.sin(t * .08f);
        boolean sealed = echo.shell() > 0;
        p.pushPose();
        p.translate(0, .06 * bob, 0);
        box(p,b,l,DARK,0,.42,0, .74f,.34f,.74f);
        box(p,b,l,TRIM,0,.68,0, .98f,.2f,.98f);
        box(p,b,l,WHITE,0,1.16,0, .88f,.79f,.88f);
        box(p,b,l,DARK,0,1.65,0, 1.26f,.2f,1.26f);
        box(p,b,l,WHITE,0,2.04,0, 1.4f,.62f,1.4f);
        box(p,b,l,TRIM,0,2.43,0, 1.58f,.16f,1.58f);
        for (int i = 0; i < 4; i++) {
            p.mulPose(Axis.YP.rotationDegrees(90));
            box(p,b,l,DARK,0,2.05,.71, .68f,.48f,.07f);
            box(p,b,l,TRIM,0,2.05,.76, .43f,.37f,.06f);
            box(p,b,l,sealed ? Blocks.AMETHYST_BLOCK : LAMP,0,2.05,.81, .26f,.26f,.08f);
            box(p,b,l,DARK,.44,2.84,.44, .11f,.68f,.11f);
            box(p,b,l,TRIM,.46,1.13,.46, .11f,.72f,.11f);
        }
        box(p,b,l,sealed ? DARK : LAMP,0,2.83,0, .71f,.66f,.71f);
        box(p,b,l,DARK,0,3.24,0, 1.2f,.16f,1.2f);
        box(p,b,l,TRIM,0,3.41,0, .85f,.2f,.85f);
        box(p,b,l,WHITE,0,3.59,0, .49f,.17f,.49f);
        p.mulPose(Axis.YP.rotationDegrees(t * .7f));
        for (int sign = -1; sign <= 1; sign += 2) {
            p.pushPose();
            p.translate(sign * 1.06, 1.98 + sign * .1 * bob, 0);
            p.mulPose(Axis.ZP.rotationDegrees(sign * (sealed ? 68 : 8 + bob * 5)));
            box(p,b,l,TRIM,0,0,0, .51f,.51f,.65f);
            box(p,b,l,WHITE,0,-.53,0, .41f,.61f,.52f);
            box(p,b,l,DARK,0,-.96,0, .49f,.28f,.61f);
            box(p,b,l,LAMP,0,-1.13,0, .32f,.08f,.38f);
            p.popPose();
        }
        float burst = echo.shatterProgress(partial);
        if (burst < 1) {
            float size = (float)Math.sin(Math.PI * burst);
            if (size > .01f) {
                p.pushPose();
                p.mulPose(Axis.YP.rotationDegrees(180 * burst));
                box(p,b,l,Armory.BLOCKS.get(Gear.SHATTER_CROWN).get(),0,3.91 + .56 * burst,0, size,size,size);
                p.popPose();
            }
        }
        if (sealed) {
            p.mulPose(Axis.YP.rotationDegrees(t * 1.5f));
            for (int i = 0; i < 9; i++) {
                p.mulPose(Axis.YP.rotationDegrees(40));
                if (i % 3 >= echo.shell()) continue;
                box(p,b,l,Blocks.CALCITE,0,3.65 + .08 * Math.sin(t * .12 + i),1, .56f,.55f,.26f);
                box(p,b,l,LAMP,0,3.53,1.14, .39f,.06f,.04f);
            }
        }
        p.popPose();
    }
}
