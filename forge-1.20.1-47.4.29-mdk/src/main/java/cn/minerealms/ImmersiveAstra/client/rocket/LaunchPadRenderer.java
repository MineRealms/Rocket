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
        if(cn.minerealms.ImmersiveAstra.launch.LaunchMeshes.available()) {
            if(!entity.active())return;
            pose.pushPose();pose.mulPose(entity.orientation());
            for(var mesh:cn.minerealms.ImmersiveAstra.launch.LaunchMeshes.all()) {
                String part=mesh.part();if(part.startsWith("rocket_"))continue;
                pose.pushPose();
                if(part.equals("lift_door")&&!entity.moving()) { pose.popPose();continue; }
                if(part.startsWith("lift"))pose.translate(0,entity.liftRender(partial),0);
                if(part.equals("bridge")) {
                    pose.translate(20.2,0,0);pose.scale(1-entity.bridgeRender(partial)*.96f,1,1);pose.translate(-20.2,0,0);
                }
                var pivot=entity.mechanismPivot(part);
                pose.translate(pivot.x,pivot.y,pivot.z);pose.mulPose(entity.mechanismRotation(part,partial));pose.translate(-pivot.x,-pivot.y,-pivot.z);
                NativeLaunchRenderer.draw(part,pose,buffers,light,partial);pose.popPose();
            }
            pose.popPose();super.render(entity,yaw,partial,pose,buffers,light);return;
        }
        for(var batch:SpacecraftMesh.batches("launch_pad")){
            pose.pushPose();
            if(batch.part().equals("elevator"))pose.translate(0,entity.elevatorY()-119.15,0);
            if(entity.released() && (batch.part().startsWith("arm")||batch.part().equals("clamps")))pose.translate(8,0,0);
            batch.draw(pose.last(),buffers,light);pose.popPose();
        }
        super.render(entity,yaw,partial,pose,buffers,light);
    }
}
