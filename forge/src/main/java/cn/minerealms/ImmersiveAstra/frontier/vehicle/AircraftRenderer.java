package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.IA;
import com.google.gson.Gson;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

/** Baked once per renderer reload. Part coordinates are in sixteenths of a block. */
@Mod.EventBusSubscriber(modid = IA.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AircraftRenderer extends EntityRenderer<Aircraft> {
    private static final ResourceLocation WHITE = ArmoredVehicles.id("textures/entity/aircraft_white.png");
    private final List<Panel> opaque = new ArrayList<>();
    private final List<Panel> glass = new ArrayList<>();
    private final PlayerModel<AbstractClientPlayer> pilot, slimPilot;

    private record Panel(int rgb, int alpha, boolean lit, float[] vertices, Vector3f normal) {
        void draw(PoseStack.Pose transform, VertexConsumer buffer, int light) {
            for (int i = 2; i < 14; i += 3) {
                buffer.vertex(transform.pose(), vertices[i], vertices[i+1], vertices[i+2])
                        .color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, alpha).uv(.5f, .5f)
                        .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(lit ? LightTexture.FULL_BRIGHT : light)
                        .normal(transform.normal(), normal.x, normal.y, normal.z).endVertex();
            }
        }
    }

    private AircraftRenderer(EntityRendererProvider.Context context, String name) {
        super(context);
        shadowRadius = 1.4f;
        pilot = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false);
        slimPilot = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        var file = ArmoredVehicles.id("airframes/" + name + ".json");
        try (var reader = Minecraft.getInstance().getResourceManager().openAsReader(file)) {
            for (var v : new Gson().fromJson(reader, float[][].class)) {
                var n = new Vector3f(v[5]-v[2],v[6]-v[3],v[7]-v[4])
                        .cross(v[8]-v[2],v[9]-v[3],v[10]-v[4]).normalize();
                int alpha = v[1] < 0 ? 255 : (int)v[1];
                (alpha == 255 ? opaque : glass).add(new Panel((int)v[0], alpha, v[1] < 0, v, n));
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ArmoredVehicles.BOMB.get(), net.minecraft.client.renderer.entity.TntRenderer::new);
        event.registerEntityRenderer(ArmoredVehicles.AA_GUN.get(), MountedGunRenderer::new);
        event.registerEntityRenderer(ArmoredVehicles.FIELD_GUN.get(), MountedGunRenderer::new);
        for (var type : List.of(ArmoredVehicles.FIGHTER, ArmoredVehicles.BOMBER))
            event.registerEntityRenderer(type.get(), context -> new AircraftRenderer(context, type.getId().getPath()));
    }

    @Override public ResourceLocation getTextureLocation(Aircraft plane) { return WHITE; }

    @Override public void render(Aircraft plane, float yaw, float partial, PoseStack stack,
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
        if (plane.getFirstPassenger() instanceof AbstractClientPlayer rider && !rider.isInvisible()) {
            var skin = "slim".equals(rider.getModelName()) ? slimPilot : pilot;
            stack.pushPose();
            stack.translate(0, 1.45, plane.bomber() ? .375 : .1875);
            stack.scale(.68f, -.68f, -.68f);
            skin.riding = true;
            skin.setupAnim(rider, 0, 0, rider.tickCount + partial,
                    Mth.clamp(Mth.wrapDegrees(rider.getViewYRot(partial) - heading), -42, 42),
                    Mth.clamp(rider.getViewXRot(partial), -18, 18));
            skin.leftArm.xRot = skin.rightArm.xRot = -1.15f;
            skin.leftSleeve.copyFrom(skin.leftArm);
            skin.rightSleeve.copyFrom(skin.rightArm);
            skin.renderToBuffer(stack, buffers.getBuffer(RenderType.entityCutoutNoCull(rider.getSkinTextureLocation())),
                    light, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
            stack.popPose();
        }
        stack.scale(.0625f, .0625f, .0625f);
        var solid = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        for (var panel : opaque) panel.draw(stack.last(), solid, light);
        var tinted = buffers.getBuffer(RenderType.entityTranslucent(WHITE));
        for (var panel : glass) panel.draw(stack.last(), tinted, light);
        stack.popPose();
        super.render(plane, yaw, partial, stack, buffers, light);
    }
}
