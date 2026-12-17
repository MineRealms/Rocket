package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.IA;
import com.google.gson.Gson;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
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
        for (var type : List.of(ArmoredVehicles.FIGHTER, ArmoredVehicles.BOMBER))
            event.registerEntityRenderer(type.get(), context -> new AircraftRenderer(context, type.getId().getPath()));
    }

    @Override public ResourceLocation getTextureLocation(Aircraft plane) { return WHITE; }

    @Override public void render(Aircraft plane, float yaw, float partial, PoseStack stack,
                                 MultiBufferSource buffers, int light) {
        stack.pushPose();
        stack.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, plane.yRotO, plane.getYRot())));
        stack.translate(0, .85, 0);
        stack.mulPose(Axis.XP.rotationDegrees(.28f * Mth.lerp(partial, plane.xRotO, plane.getXRot())));
        float roll = Mth.clamp(Mth.wrapDegrees(plane.getYRot() - plane.yRotO) * -1.4f, -13, 13);
        stack.mulPose(Axis.ZP.rotationDegrees(roll));
        stack.translate(0, -.85, 0);
        stack.scale(.0625f, .0625f, .0625f);
        var solid = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        for (var panel : opaque) panel.draw(stack.last(), solid, light);
        var tinted = buffers.getBuffer(RenderType.entityTranslucent(WHITE));
        for (var panel : glass) panel.draw(stack.last(), tinted, light);
        stack.popPose();
        super.render(plane, yaw, partial, stack, buffers, light);
    }
}
