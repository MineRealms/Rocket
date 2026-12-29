package cn.minerealms.ImmersiveAstra.elevator.client;

import cn.minerealms.ImmersiveAstra.client.render.FlightLighting;
import cn.minerealms.ImmersiveAstra.elevator.InfrastructureRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorSystems;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

import com.mojang.math.Axis;

/** Renders the original metre-scale meshes through the normal entity pipeline. */
@EventBusSubscriber(modid = "immersiveastra", value = Dist.CLIENT)
public final class ElevatorCabinRenderer extends EntityRenderer<ElevatorCabinEntity> {
    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ElevatorSystems.ORBITAL_FERRY.get(),cn.minerealms.ImmersiveAstra.client.rocket.FerryRenderer::new);
        event.registerEntityRenderer(ElevatorSystems.CABIN.get(), ElevatorCabinRenderer::new);
    }

    private ElevatorCabinRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0;
    }

    @Override public ResourceLocation getTextureLocation(ElevatorCabinEntity cabin) {
        return ResourceLocation.fromNamespaceAndPath("immersiveastra", "spacecraft/elevator/" +
                (cabin.heavy() ? "heavy_modules/hm_heavy_machined_ribbed_steel.png"
                        : "standard_modules/sm_brushed_titanium.png"));
    }

    @Override public void render(ElevatorCabinEntity cabin, float yaw, float partialTick, PoseStack poses,
                                 MultiBufferSource buffers, int light) {
        if (!cabin.isInvisible()) {
            var mc = Minecraft.getInstance();
            boolean inside = mc.player != null && mc.player.getVehicle() == cabin && mc.options.getCameraType().isFirstPerson();
            poses.pushPose();
            poses.mulPose(Axis.YP.rotationDegrees(yaw));
            int cabinLight = inside ? LightTexture.FULL_BRIGHT : FlightLighting.vehicleLight(cabin, light);
            InfrastructureRenderer.drawCabin(cabin, inside, poses, buffers, cabinLight, partialTick);
            poses.popPose();
        }
        super.render(cabin, yaw, partialTick, poses, buffers, light);
    }
}
