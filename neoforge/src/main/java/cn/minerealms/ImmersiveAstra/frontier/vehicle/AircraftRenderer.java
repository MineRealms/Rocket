package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.Astra;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

import java.util.List;

@EventBusSubscriber(modid = Astra.MOD_ID, value = Dist.CLIENT)
public final class AircraftRenderer extends EntityRenderer<Aircraft> {
    private final VehicleMesh mesh;
    private final PlayerModel<AbstractClientPlayer> pilot, slimPilot;
    private final net.minecraft.client.model.EntityModel<StarPilot> patrolPilot;

    private AircraftRenderer(EntityRendererProvider.Context context, String name) {
        super(context);
        shadowRadius = 1.4f;
        patrolPilot = cn.minerealms.ImmersiveAstra.frontier.mars.RedvaultRenderer.cockpitPilot(context);
        pilot = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false);
        slimPilot = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        mesh = new VehicleMesh("airframes/" + name);
    }

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ArmoredVehicles.BOMB.get(), PayloadRenderer::new);
        for (var type : List.of(ArmoredVehicles.AA_GUN, ArmoredVehicles.FIELD_GUN))
            event.registerEntityRenderer(type.get(), context -> new MountedGunRenderer(context, type.getId().getPath()));
        for (var type : List.of(ArmoredVehicles.FIGHTER, ArmoredVehicles.BOMBER))
            event.registerEntityRenderer(type.get(), context -> new AircraftRenderer(context, type.getId().getPath()));
    }

    private static final class PayloadRenderer extends EntityRenderer<ImpactBomb> {
        private final VehicleMesh pod = new VehicleMesh("airframes/impact_bomb");

        PayloadRenderer(EntityRendererProvider.Context context) {
            super(context);
            shadowRadius = .32f;
        }

        @Override
        public ResourceLocation getTextureLocation(ImpactBomb entity) {
            return VehicleMesh.Finish.ENAMEL.texture;
        }

        @Override
        public void render(ImpactBomb entity, float yaw, float partial, PoseStack pose,
                           MultiBufferSource buffers, int light) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(-yaw));
            pose.scale(.0625f, .0625f, .0625f);
            pod.draw(pose, buffers, light);
            pose.popPose();
            super.render(entity, yaw, partial, pose, buffers, light);
        }
    }

    @Override
    public ResourceLocation getTextureLocation(Aircraft plane) {
        return VehicleMesh.Finish.ENAMEL.texture;
    }

    @Override
    public void render(Aircraft plane, float yaw, float partial, PoseStack stack,
                       MultiBufferSource buffers, int light) {
        var mc = Minecraft.getInstance();
        if (mc.options.getCameraType().isFirstPerson() && mc.getCameraEntity() != null
                && mc.getCameraEntity().getVehicle() == plane) return;
        stack.pushPose();
        float heading = Mth.rotLerp(partial, plane.yRotO, plane.getYRot());
        stack.mulPose(Axis.YP.rotationDegrees(-heading));
        stack.translate(0, .85, 0);
        stack.mulPose(Axis.XP.rotationDegrees((plane.onGround() ? 0 : .28f) * Mth.lerp(partial, plane.xRotO, plane.getXRot())));
        stack.mulPose(Axis.ZP.rotationDegrees(plane.roll(partial)));
        stack.translate(0, -.85, 0);
        // Both pilots share the airframe's pitch and roll, including during a full roll.
        stack.pushPose();
        // The narrow canopy is 9.9 model units wide. Lower the seat and allow room for the hat layer.
        stack.translate(0, 1.21, plane.bomber() ? .375 : .1875);
        stack.scale(.56f, -.56f, -.56f);
        if (plane.getFirstPassenger() instanceof AbstractClientPlayer rider && !rider.isInvisible()) {
            PlayerSkin playerSkin = rider.getSkin();
            var skin = playerSkin.model() == PlayerSkin.Model.SLIM ? slimPilot : pilot;
            skin.riding = true;
            skin.setupAnim(rider, 0, 0, rider.tickCount + partial,
                    Mth.clamp(Mth.wrapDegrees(rider.getViewYRot(partial) - heading), -32, 32),
                    Mth.clamp(rider.getViewXRot(partial), -10, 10));
            skin.leftArm.xRot = skin.rightArm.xRot = -1.15f;
            skin.leftSleeve.copyFrom(skin.leftArm);
            skin.rightSleeve.copyFrom(skin.rightArm);
            skin.renderToBuffer(stack, buffers.getBuffer(RenderType.entityCutoutNoCull(playerSkin.texture())),
                    light, OverlayTexture.NO_OVERLAY, 0xffffffff);
        } else if (plane.getFirstPassenger() instanceof StarPilot rider && !rider.isInvisible()) {
            patrolPilot.setupAnim(rider, 0, 0, rider.tickCount + partial, 0, 0);
            var texture = mc.getEntityRenderDispatcher().getRenderer(rider).getTextureLocation(rider);
            patrolPilot.renderToBuffer(stack, buffers.getBuffer(RenderType.entityCutoutNoCull(texture)),
                    light, OverlayTexture.NO_OVERLAY, 0xffffffff);
        }
        stack.popPose();
        stack.scale(.0625f, .0625f, .0625f);
        mesh.draw(stack, buffers, light);
        stack.popPose();
        super.render(plane, yaw, partial, stack, buffers, light);
    }
}
