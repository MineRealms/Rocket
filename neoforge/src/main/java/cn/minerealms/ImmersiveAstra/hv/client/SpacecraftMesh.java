package cn.minerealms.ImmersiveAstra.hv.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

public final class SpacecraftMesh {
    private record Vertex(float x, float y, float z, float u, float v, float nx, float ny, float nz) {
        void emit(VertexConsumer out, PoseStack.Pose pose, int tint, int light) {
            out.addVertex(pose, x, y, z).setColor(tint).setUv(u, v)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        }
    }

    private record Batch(RenderType layer, boolean accent, Vertex[] vertices) {}
    private final Batch[] batches;

    private SpacecraftMesh(Batch[] batches) { this.batches = batches; }

    private static ResourceLocation asset(String directory, String name) {
        return ResourceLocation.fromNamespaceAndPath("immersiveastra", "spacecraft/" + directory + "/" + name);
    }

    public void render(PoseStack poses, MultiBufferSource buffers, int light, int accent) {
        for (Batch batch : batches) {
            VertexConsumer out = buffers.getBuffer(batch.layer);
            int color = batch.accent ? accent : 0xffffffff;
            for (Vertex vertex : batch.vertices) vertex.emit(out, poses.last(), color, light);
        }
    }

    /** The bundled OBJ files use positive absolute v/vt/vn indices and convex end caps. */
    public static SpacecraftMesh load(ResourceManager manager, String directory, String file) throws IOException {
        List<float[]> positions = new ArrayList<>(), uv = new ArrayList<>(), normals = new ArrayList<>();
        var groups = new LinkedHashMap<String, List<Vertex>>();
        List<Vertex> current = null;
        try (var reader = manager.openAsReader(asset(directory, file))) {
            for (String line; (line = reader.readLine()) != null; ) {
                String[] parts = line.strip().split(" +");
                switch (parts[0]) {
                    case "v" -> positions.add(vector(parts));
                    case "vn" -> normals.add(vector(parts));
                    case "vt" -> uv.add(new float[]{Float.parseFloat(parts[1]), 1 - Float.parseFloat(parts[2])});
                    case "usemtl" -> {
                        if (!parts[1].matches("[a-z0-9_]+")) throw new IOException("Invalid rocket material");
                        current = groups.computeIfAbsent(parts[1], k -> new ArrayList<>());
                    }
                    case "f" -> {
                        if (current == null || parts.length < 4) throw new IOException("Invalid rocket face");
                        Vertex[] face = new Vertex[parts.length - 1];
                        for (int i = 1; i < parts.length; i++) {
                            String[] idx = parts[i].split("/");
                            float[] p = positions.get(Integer.parseInt(idx[0]) - 1);
                            float[] t = uv.get(Integer.parseInt(idx[1]) - 1);
                            float[] normal = normals.get(Integer.parseInt(idx[2]) - 1);
                            // Mirror Z and reverse winding to match the original Assimp coordinate conversion.
                            face[face.length - i] = new Vertex(p[0], p[1], -p[2], t[0], t[1],
                                    normal[0], normal[1], -normal[2]);
                        }
                        // Emit a fan of quads. Duplicate only the final corner for an odd triangle.
                        for (int i = 1; i + 1 < face.length; i += 2) {
                            current.add(face[0]);
                            current.add(face[i]);
                            current.add(face[i + 1]);
                            current.add(face[Math.min(i + 2, face.length - 1)]);
                        }
                    }
                }
            }
        }
        return new SpacecraftMesh(groups.entrySet().stream().map(entry -> new Batch(
                RenderType.entityCutoutNoCull(asset(directory, entry.getKey() + ".png")),
                "ceramic".equals(entry.getKey()), entry.getValue().toArray(Vertex[]::new))).toArray(Batch[]::new));
    }

    private static float[] vector(String[] parts) {
        return new float[]{Float.parseFloat(parts[1]), Float.parseFloat(parts[2]), Float.parseFloat(parts[3])};
    }
}
