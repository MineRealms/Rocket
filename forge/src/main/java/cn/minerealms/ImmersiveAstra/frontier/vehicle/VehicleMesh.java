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
import java.util.EnumMap;
import java.util.List;

/** Bake local-axis UVs once. Sixteen model units always span one repeating material tile. */
final class VehicleMesh {
    enum Finish {
        ENAMEL("enamel"), STEEL("steel"), RUBBER("rubber"), OPTIC("optic"), GLASS("glass");
        final ResourceLocation texture;
        final RenderType layer;

        Finish(String name) {
            texture = ArmoredVehicles.id("textures/entity/frontier/" + name + ".png");
            layer = name.equals("glass") ? RenderType.entityTranslucent(texture)
                    : RenderType.entityCutoutNoCull(texture);
        }
    }

    private final EnumMap<Finish, List<Panel>> parts = new EnumMap<>(Finish.class);

    private record Panel(int rgb, int alpha, float[] vertices, Vector3f normal, float[] uv) {
        void draw(PoseStack.Pose transform, VertexConsumer buffer, int light) {
            for (int i = 2, j = 0; i < 14; i += 3, j += 2) {
                buffer.vertex(transform.pose(), vertices[i], vertices[i+1], vertices[i+2])
                        .color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, alpha).uv(uv[j], uv[j+1])
                        .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                        .normal(transform.normal(), normal.x, normal.y, normal.z).endVertex();
            }
        }
    }

    private static float[] project(float[] v, Vector3f n) {
        // Pick the major plane, keeping cap triangles continuous and the grain locked during recoil.
        int axis = n.maxComponent();
        int u = axis == 0 ? 2 : 0;
        int t = axis == 1 ? 2 : 1;
        float du = Math.copySign(1f/16, axis == 2 ? n.z : -n.get(axis));
        float[] uv = new float[8];
        for (int i=2, j=0; i<14; i+=3, j+=2) {
            uv[j] = v[i+u] * du + .5f;
            uv[j+1] = .5f - v[i+t]/16;
        }
        return uv;
    }

    VehicleMesh(String name) {
        var file = ArmoredVehicles.id(name + ".json");
        try (var reader = Minecraft.getInstance().getResourceManager().openAsReader(file)) {
            for (var v : new Gson().fromJson(reader, float[][].class)) {
                var n = new Vector3f(v[5]-v[2],v[6]-v[3],v[7]-v[4])
                        .cross(v[8]-v[2],v[9]-v[3],v[10]-v[4]).normalize();
                int rgb = (int)v[0];
                int alpha = v[1] < 0 ? 255 : (int)v[1];
                var surface = v[1] < 0 ? Finish.OPTIC : alpha < 255 ? Finish.GLASS : switch (rgb) {
                    case 0x101825 -> Finish.RUBBER;
                    case 0x283649, 0x596e82, 0x9fb4bf, 0x93a7b8, 0x768c9f -> Finish.STEEL;
                    default -> Finish.ENAMEL;
                };
                parts.computeIfAbsent(surface, k -> new ArrayList<>())
                        .add(new Panel(rgb, alpha, v, n, project(v, n)));
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    void draw(PoseStack stack, MultiBufferSource buffers, int light) {
        // Enum order keeps the translucent canopy last. Never switch texture per face.
        parts.forEach((surface, panels) -> {
            var buffer = buffers.getBuffer(surface.layer);
            int packed = surface == Finish.OPTIC ? LightTexture.FULL_BRIGHT : light;
            for (var panel : panels) panel.draw(stack.last(), buffer, packed);
        });
    }
}
