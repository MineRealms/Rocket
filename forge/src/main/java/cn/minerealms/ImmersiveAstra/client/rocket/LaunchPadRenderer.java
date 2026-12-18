package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.rocket.LaunchPadEntity;
import cn.minerealms.ImmersiveAstra.launch.LaunchMeshes;
import cn.minerealms.ImmersiveAstra.launch.physics.HatchClearance;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

public class LaunchPadRenderer extends EntityRenderer<LaunchPadEntity>{
    public LaunchPadRenderer(EntityRendererProvider.Context context){super(context);shadowRadius=0;}
    @Override public ResourceLocation getTextureLocation(LaunchPadEntity e){return RocketRenderer.WHITE;}
    @Override public void render(LaunchPadEntity entity,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
        var facing = entity.orientation();
        var hatches = HatchClearance.local(entity.hatchClearance(), entity.position(), facing, new Vec3(1, 1, 1));
        if (LaunchMeshes.available()) {
            if (!entity.active()) return;
            pose.pushPose();
            pose.mulPose(facing);
            for (var mesh : LaunchMeshes.all()) {
                String part = mesh.part();
                if (part.startsWith("rocket_") || part.equals("lift_door") && !entity.moving()) continue;
                var transform = nativePartTransform(entity, part, partial);
                pose.pushPose();
                pose.last().pose().mul(transform.last().pose());
                pose.last().normal().mul(transform.last().normal());
                NativeLaunchRenderer.drawPad(entity, "native/" + part, transform.last().pose(), hatches, pose, buffers, light, partial);
                pose.popPose();
            }
            pose.popPose();
        } else {
            pose.pushPose();
            pose.mulPose(facing);
            for (var batch : SpacecraftMesh.batches("launch_pad")) {
                double x = entity.released() && (batch.part().startsWith("arm") || batch.part().equals("clamps")) ? 8 : 0;
                double y = batch.part().equals("elevator") ? entity.elevatorY() - 119.15 : 0;
                pose.pushPose();
                pose.translate(x, y, 0);
                batch.drawPad(entity, new Matrix4f().translation((float) x, (float) y, 0), hatches, pose.last(), buffers, light);
                pose.popPose();
            }
            pose.popPose();
        }
        LaunchVapor.pad(entity, pose, buffers, partial);
        super.render(entity,yaw,partial,pose,buffers,light);
    }

    private static PoseStack nativePartTransform(LaunchPadEntity entity, String part, float partial) {
        var transform = new PoseStack();
        if (part.startsWith("lift")) transform.translate(0, entity.liftRender(partial), 0);
        if (part.equals("bridge")) {
            transform.translate(20.2, 0, 0);
            transform.scale(1 - entity.bridgeRender(partial) * .96f, 1, 1);
            transform.translate(-20.2, 0, 0);
        }
        var pivot = entity.mechanismPivot(part);
        transform.translate(pivot.x, pivot.y, pivot.z);
        transform.mulPose(entity.mechanismRotation(part, partial));
        transform.translate(-pivot.x, -pivot.y, -pivot.z);
        return transform;
    }
}
