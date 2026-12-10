package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

final class ElevatorCabinRenderer extends EntityRenderer<ElevatorCabinEntity> {
    ElevatorCabinRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0;
    }

    @Override
    public void render(ElevatorCabinEntity cabin, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        String family = cabin.heavy() ? "heavy" : "standard";
        String kind = cabin.lane() % 2 == 0 ? "passenger" : "cargo";
        var client = Minecraft.getInstance();
        String interior = client.options.getCameraType().isFirstPerson() && client.player != null
                && client.player.getVehicle() == cabin ? "_inside" : "";
        NativeLaunchRenderer.drawModel("elevator/compiled/" + family + "_modules/" + family + "_pod_" + kind + interior + ".glb",
                pose, buffers, LightTexture.FULL_BRIGHT, partial);
        double distance = cabin.distanceUp(cabin.getY());
        double endpoint = Math.min(distance, ElevatorCabinEntity.LENGTH - distance);
        if (cabin.moving() && endpoint > 2 && endpoint < 180) {
            float intensity = .65f * (float) (1 - endpoint / 180);
            for (int side : new int[]{-1, 1}) {
                pose.pushPose();
                pose.translate(side * (cabin.heavy() ? 6.5 : 2), cabin.heavy() ? .44 : .22, cabin.heavy() ? 4.8 : 1.5);
                RocketEffects.renderHv(pose, buffers, cabin.heavy() ? .47f : .26f, intensity,
                        !cabin.ground(), cabin.tickCount + partial);
                pose.popPose();
            }
        }
        pose.popPose();
    }

    @Override public ResourceLocation getTextureLocation(ElevatorCabinEntity cabin) {
        return ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "textures/block/elevator_cabin_panel.png");
    }
}
