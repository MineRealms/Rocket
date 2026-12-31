package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

final class MountedGunRenderer extends EntityRenderer<MountedGun> {
    private final VehicleMesh foundation, carriage, barrels;

    MountedGunRenderer(EntityRendererProvider.Context context, String name) {
        super(context);
        shadowRadius = .9f;
        String path = "emplacements/" + name;
        foundation = new VehicleMesh(path + "_base");
        carriage = new VehicleMesh(path + "_cradle");
        barrels = new VehicleMesh(path + "_barrels");
    }

    @Override
    public ResourceLocation getTextureLocation(MountedGun gun) {
        return VehicleMesh.Finish.ENAMEL.texture;
    }

    @Override
    public void render(MountedGun gun, float yaw, float partial, PoseStack pose, MultiBufferSource buf, int light) {
        var mc = Minecraft.getInstance();
        if (mc.options.getCameraType().isFirstPerson() && mc.getCameraEntity() != null
                && mc.getCameraEntity().getVehicle() == gun) return;
        pose.pushPose();
        pose.scale(.0625f, .0625f, .0625f);
        foundation.draw(pose, buf, light);
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, gun.yRotO, gun.getYRot())));
        carriage.draw(pose, buf, light);
        pose.translate(0, gun.pivot(), 0);
        pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(partial, gun.xRotO, gun.getXRot())));
        float recoil = Mth.clamp((gun.readyAt() - gun.level().getGameTime() - partial) / AirWeapons.SHOT_TICKS, 0, 1);
        pose.translate(0, 0, -2 * recoil * recoil);
        barrels.draw(pose, buf, light);
        pose.popPose();
        super.render(gun, yaw, partial, pose, buf, light);
    }
}
