package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import com.google.gson.Gson;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

/** Baked once per renderer reload. All vehicle part coordinates are in sixteenths of a block. */
final class VehicleMesh {
    static final ResourceLocation WHITE = ArmoredVehicles.id("textures/entity/aircraft_white.png");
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

    VehicleMesh(String name) {
        var file = ArmoredVehicles.id(name + ".json");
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

    void draw(PoseStack stack, MultiBufferSource buffers, int light) {
        var solid = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        for (var panel : opaque) panel.draw(stack.last(), solid, light);
        if (glass.isEmpty()) return;
        var tinted = buffers.getBuffer(RenderType.entityTranslucent(WHITE));
        for (var panel : glass) panel.draw(stack.last(), tinted, light);
    }
}
