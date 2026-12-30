package cn.minerealms.ImmersiveAstra.belt.vessel;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Native model layers driven by a public hinge angle. No level or client block entity is attached. */
final class VesselContainers {
    private final ModelPart single,left,right,shulker;

    VesselContainers(EntityRendererProvider.Context context){
        single=context.bakeLayer(ModelLayers.CHEST);
        left=context.bakeLayer(ModelLayers.DOUBLE_CHEST_LEFT);
        right=context.bakeLayer(ModelLayers.DOUBLE_CHEST_RIGHT);
        shulker=context.bakeLayer(ModelLayers.SHULKER);
    }

    void draw(VesselView view,float partial,PoseStack stack,MultiBufferSource buffers,int light) {
        for(var pos:view.geometry.lids){
            var state=view.geometry.getBlockState(pos);
            float open=view.lid(pos,partial);
            stack.pushPose();
            stack.translate(pos.getX(),pos.getY(),pos.getZ());
            if(state.getBlock() instanceof ShulkerBoxBlock box)shulker(stack,buffers,light,state,box,open);
            else chest(stack,buffers,light,state,open);
            stack.popPose();
        }
    }

    private void chest(PoseStack stack,MultiBufferSource buffers,int light,BlockState state,float open){
        var type=state.getValue(ChestBlock.TYPE);
        boolean trapped=state.is(Blocks.TRAPPED_CHEST);
        var model=switch(type){case LEFT->left;case RIGHT->right;case SINGLE->single;};
        var skin=switch(type){
            case LEFT->trapped?Sheets.CHEST_TRAP_LOCATION_LEFT:Sheets.CHEST_LOCATION_LEFT;
            case RIGHT->trapped?Sheets.CHEST_TRAP_LOCATION_RIGHT:Sheets.CHEST_LOCATION_RIGHT;
            case SINGLE->trapped?Sheets.CHEST_TRAP_LOCATION:Sheets.CHEST_LOCATION;
        };
        stack.mulPose(Axis.YP.rotationDegrees(-state.getValue(ChestBlock.FACING).toYRot()));
        stack.translate(-.5,-.5,-.5);
        float closed=1-open;
        model.getChild("lock").xRot=model.getChild("lid").xRot=-(1-closed*closed*closed)*(float)(Math.PI/2);
        model.render(stack,skin.buffer(buffers,RenderType::entityCutout),light,OverlayTexture.NO_OVERLAY);
    }

    private void shulker(PoseStack stack,MultiBufferSource buffers,int light,BlockState state,ShulkerBoxBlock box,float open){
        var color=box.getColor();
        var skin=color==null?Sheets.DEFAULT_SHULKER_TEXTURE_LOCATION:Sheets.SHULKER_TEXTURE_LOCATION.get(color.getId());
        stack.mulPose(state.getValue(ShulkerBoxBlock.FACING).getRotation());
        stack.scale(.9995f,-.9995f,-.9995f);
        stack.translate(0,-1,0);
        var lid=shulker.getChild("lid");
        lid.setPos(0,24-open*8,0);
        lid.yRot=open*(float)(1.5*Math.PI);
        var out=skin.buffer(buffers,RenderType::entityCutoutNoCull);
        shulker.getChild("base").render(stack,out,light,OverlayTexture.NO_OVERLAY);
        lid.render(stack,out,light,OverlayTexture.NO_OVERLAY);
    }
}
