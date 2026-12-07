package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.rocket.LaunchPadEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

public class LaunchPadRenderer extends EntityRenderer<LaunchPadEntity>{
    public LaunchPadRenderer(EntityRendererProvider.Context context){super(context);shadowRadius=0;}
    @Override public ResourceLocation getTextureLocation(LaunchPadEntity e){return RocketRenderer.WHITE;}
    @Override public void render(LaunchPadEntity entity,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
        for(var batch:SpacecraftMesh.batches("launch_pad")){
            pose.pushPose();
            if(batch.part().equals("elevator"))pose.translate(0,entity.elevatorY()-119.15,0);
            if(entity.released() && (batch.part().startsWith("arm")||batch.part().equals("clamps")))pose.translate(8,0,0);
            batch.draw(pose.last(),buffers,light);pose.popPose();
        }
        super.render(entity,yaw,partial,pose,buffers,light);
    }
}
