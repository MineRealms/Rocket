package cn.minerealms.ImmersiveAstra.hv.client;

import cn.minerealms.ImmersiveAstra.client.render.FlightLighting;
import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.hv.FlightRocket;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

import java.io.IOException;
import java.util.EnumMap;

/** Renders the original metre-scale meshes through the normal entity pipeline. */
@EventBusSubscriber(modid = "immersiveastra", value = Dist.CLIENT)
public final class FlightRocketRenderer extends EntityRenderer<FlightRocket> {
    private record Part(int mask, double x, double y, double z, SpacecraftMesh model) {}
    private final EnumMap<HvVehicle, java.util.List<Part>> meshes = new EnumMap<>(HvVehicle.class);

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Astra.ROCKET.get(), FlightRocketRenderer::new);
    }

    private FlightRocketRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0;
        // The dispatcher recreates renderers on resource reload. No static model or texture cache.
        for (HvVehicle vehicle : HvVehicle.values()) {
            var manager = context.getResourceManager();
            try (var reader = manager.openAsReader(asset(vehicle, "manifest.json"))) {
                var parts = new java.util.ArrayList<Part>();
                int bit = 1;
                for (var entry : com.google.gson.JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("parts")) {
                    var data = entry.getAsJsonObject();
                    String name = data.get("id").getAsString();
                    var offset = data.getAsJsonArray("origin_minecraft");
                    boolean pad = name.startsWith("lp");
                    var mesh = SpacecraftMesh.load(manager, vehicle.assetDirectory, name + ".obj");
                    parts.add(new Part(pad ? 0 : bit, offset.get(0).getAsDouble(),
                            offset.get(1).getAsDouble(), offset.get(2).getAsDouble(), mesh));
                    if (!pad) bit <<= 1;
                }
                meshes.put(vehicle, parts);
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
        light = FlightLighting.vehicleLight(rocket, light);
        var mesh = meshes.get(rocket.vehicle());
        if (mesh != null && !rocket.isInvisible()) {
            int accent = switch (rocket.propulsion()) {
                case THAUMIC_EV_V1, THAUMIC_IV_V1 -> 0xffc897ff;
                case STARLIGHT_EV_V1, STARLIGHT_IV_V1 -> 0xff81e8ff;
                default -> 0xffffffff;
            };
            boolean staged = rocket.phase() == cn.minerealms.ImmersiveAstra.hv.HvFlightComputer.Phase.PAD
                    || rocket.phase() == cn.minerealms.ImmersiveAstra.hv.HvFlightComputer.Phase.COUNTDOWN;
            // The physics body follows the lowest attached segment, including the recovery capsule.
            double base = 0;
            if ((rocket.parts() & 1) == 0) {
                base = rocket.vehicle().payloadOrigin;
                for (var part : mesh) if ((rocket.parts() & part.mask) != 0) base = Math.min(base, part.y);
            }
            for (var part : mesh) {
                if (part.mask == 0 ? !staged : (rocket.parts() & part.mask) == 0) continue;
                poses.pushPose();
                poses.translate(part.x, part.y - base + (staged && part.mask != 0 ? rocket.vehicle().padHeight : 0), part.z);
                part.model.render(poses,buffers,light,part.mask == 0 ? 0xffffffff : accent);
                poses.popPose();
            }
            if (rocket.throttle() > .005f)
                RocketEffects.renderHv(poses,buffers,rocket.vehicle() == HvVehicle.P01 ? .83f : 1.1f,
                        rocket.throttle(),rocket.flightAltitude() > 70000,rocket.tickCount + partialTick);
        }
        super.render(rocket, yaw, partialTick, poses, buffers, light);
    }
}
