package com.example.examplemod.client.rocket;

import com.example.examplemod.rocket.LaunchPadEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

public class LaunchPadRenderer extends EntityRenderer<LaunchPadEntity>{
    public LaunchPadRenderer(EntityRendererProvider.Context context){super(context);shadowRadius=0;}
    @Override public ResourceLocation getTextureLocation(LaunchPadEntity e){return RocketRenderer.WHITE;}
    @Override public void render(LaunchPadEntity entity,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
        var v=buffers.getBuffer(RenderType.entitySolid(RocketRenderer.WHITE));
        for(var box:SpacecraftMesh.load("launch_pad")){
            pose.pushPose();
            if(box.part().equals("elevator"))pose.translate(0,entity.elevatorY()-119.15,0);
            if(entity.released() && (box.part().startsWith("arm")||box.part().equals("clamps")))pose.translate(8,0,0);
            SpacecraftMesh.box(pose.last(),buffers.getBuffer(box.a()<.99?RenderType.entityTranslucent(box.texture()):RenderType.entitySolid(box.texture())),box,light);pose.popPose();
        }
        for(var mesh:SpacecraftMesh.meshes("launch_pad")){
            pose.pushPose();if(mesh.part().equals("elevator"))pose.translate(0,entity.elevatorY()-119.15,0);if(entity.released()&&(mesh.part().startsWith("arm")||mesh.part().equals("clamps")))pose.translate(8,0,0);
            SpacecraftMesh.mesh(pose.last(),buffers.getBuffer(mesh.a()<.99?RenderType.entityTranslucent(mesh.texture()):RenderType.entitySolid(mesh.texture())),mesh,light);pose.popPose();
        }
        super.render(entity,yaw,partial,pose,buffers,light);
    }
}
