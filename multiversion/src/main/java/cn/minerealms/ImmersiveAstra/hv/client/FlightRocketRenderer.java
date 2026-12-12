package cn.minerealms.ImmersiveAstra.hv.client;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.hv.FlightRocket;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;

/** Renders the original metre-scale meshes through the normal entity pipeline. */
@EventBusSubscriber(modid = "immersiveastra", value = Dist.CLIENT)
public final class FlightRocketRenderer extends EntityRenderer<FlightRocket> {
    private record Vertex(float x, float y, float z, float u, float v, float nx, float ny, float nz) {
        void emit(VertexConsumer out, PoseStack.Pose pose, int tint, int light) {
            out.addVertex(pose, x, y, z).setColor(tint).setUv(u, v)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        }
    }

    private record Batch(RenderType layer, boolean accent, Vertex[] vertices) {}
    private final EnumMap<HvVehicle, Batch[]> meshes = new EnumMap<>(HvVehicle.class);

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Astra.ROCKET.get(), FlightRocketRenderer::new);
    }

    private FlightRocketRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0;
        // The dispatcher recreates renderers on resource reload. No static model or texture cache.
        for (HvVehicle vehicle : HvVehicle.values()) {
            try {
                meshes.put(vehicle, load(context.getResourceManager(), vehicle));
            } catch (IOException | IllegalArgumentException | IndexOutOfBoundsException ex) {
                LogUtils.getLogger().error("Failed to read assembled {} flight mesh", vehicle, ex);
            }
        }
    }

    private static ResourceLocation asset(HvVehicle type, String name) {
        return ResourceLocation.fromNamespaceAndPath("immersiveastra", "spacecraft/" + type.assetDirectory + "/" + name);
    }

    @Override
    public ResourceLocation getTextureLocation(FlightRocket rocket) {
        return asset(rocket.vehicle(), "ceramic.png");
    }

    @Override
    public boolean shouldRender(FlightRocket rocket, Frustum camera, double x, double y, double z) {
        if (!rocket.shouldRender(x, y, z)) return false;
        // A narrow physics body may have its base off screen when the nose is visible.
        double radius = rocket.vehicle() == HvVehicle.C20 ? 6 : 4;
        return camera.isVisible(new AABB(rocket.getX() - radius, rocket.getY() - 1, rocket.getZ() - radius,
                rocket.getX() + radius, rocket.getY() + rocket.vehicle().height + 1, rocket.getZ() + radius));
    }

    @Override
    public void render(FlightRocket rocket, float yaw, float partialTick, PoseStack poses,
                       MultiBufferSource buffers, int light) {
        var mesh = meshes.get(rocket.vehicle());
        if (mesh != null && !rocket.isInvisible()) {
            int accent = switch (rocket.propulsion()) {
                case THAUMIC_EV_V1, THAUMIC_IV_V1 -> 0xffc897ff;
                case STARLIGHT_EV_V1, STARLIGHT_IV_V1 -> 0xff81e8ff;
                default -> 0xffffffff;
            };
            for (Batch batch : mesh) {
                VertexConsumer out = buffers.getBuffer(batch.layer);
                int color = batch.accent ? accent : 0xffffffff;
                for (Vertex vertex : batch.vertices) vertex.emit(out, poses.last(), color, light);
            }
        }
        super.render(rocket, yaw, partialTick, poses, buffers, light);
    }

    /** The bundled OBJ files use positive absolute v/vt/vn indices and convex end caps. */
    private static Batch[] load(ResourceManager manager, HvVehicle vehicle) throws IOException {
        String file = vehicle.name().toLowerCase(java.util.Locale.ROOT) + "_assembled.obj";
        List<float[]> positions = new ArrayList<>(), uv = new ArrayList<>(), normals = new ArrayList<>();
        var groups = new LinkedHashMap<String, List<Vertex>>();
        List<Vertex> current = null;
        try (var reader = manager.openAsReader(asset(vehicle, file))) {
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
        return groups.entrySet().stream().map(entry -> new Batch(
                RenderType.entityCutoutNoCull(asset(vehicle, entry.getKey() + ".png")),
                "ceramic".equals(entry.getKey()), entry.getValue().toArray(Vertex[]::new))).toArray(Batch[]::new);
    }

    private static float[] vector(String[] parts) {
        return new float[]{Float.parseFloat(parts[1]), Float.parseFloat(parts[2]), Float.parseFloat(parts[3])};
    }
}
