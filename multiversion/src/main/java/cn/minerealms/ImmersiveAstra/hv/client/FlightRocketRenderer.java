package cn.minerealms.ImmersiveAstra.hv.client;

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
    private final EnumMap<HvVehicle, SpacecraftMesh> meshes = new EnumMap<>(HvVehicle.class);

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
                meshes.put(vehicle, SpacecraftMesh.load(context.getResourceManager(), vehicle.assetDirectory,
                        vehicle.name().toLowerCase(java.util.Locale.ROOT) + "_assembled.obj"));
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
            mesh.render(poses, buffers, light, accent);
        }
        super.render(rocket, yaw, partialTick, poses, buffers, light);
    }
}
