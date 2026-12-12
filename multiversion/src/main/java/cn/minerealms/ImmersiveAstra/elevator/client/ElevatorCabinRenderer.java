package cn.minerealms.ImmersiveAstra.elevator.client;

import cn.minerealms.ImmersiveAstra.hv.client.SpacecraftMesh;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorSystems;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.MultiBufferSource;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

import java.io.IOException;
import net.minecraft.server.packs.resources.ResourceManager;
import com.mojang.math.Axis;

/** Renders the original metre-scale meshes through the normal entity pipeline. */
@EventBusSubscriber(modid = "immersiveastra", value = Dist.CLIENT)
public final class ElevatorCabinRenderer extends EntityRenderer<ElevatorCabinEntity> {
    private final SpacecraftMesh[] meshes = new SpacecraftMesh[4];
    private final boolean[] attempted = new boolean[4];
    private final ResourceManager resources;

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ElevatorSystems.CABIN.get(), ElevatorCabinRenderer::new);
    }

    private ElevatorCabinRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0;
        resources = context.getResourceManager();
    }

    @Override public ResourceLocation getTextureLocation(ElevatorCabinEntity cabin) {
        return ResourceLocation.fromNamespaceAndPath("immersiveastra", "spacecraft/elevator/" +
                (cabin.heavy() ? "heavy_modules/hm_heavy_machined_ribbed_steel.png"
                        : "standard_modules/sm_brushed_titanium.png"));
    }

    // Load only variants actually seen in the world. Renderer recreation clears the cache on resource reload.
    @Override public void render(ElevatorCabinEntity cabin, float yaw, float partialTick, PoseStack poses,
                                 MultiBufferSource buffers, int light) {
        int key = (cabin.heavy() ? 2 : 0) + (cabin.cargo() ? 1 : 0);
        if (!attempted[key]) {
            attempted[key] = true;
            String type = cabin.heavy() ? "heavy" : "standard";
            String file = type + "_pod_" + (cabin.cargo() ? "cargo" : "passenger") + ".obj";
            try {
                meshes[key] = SpacecraftMesh.load(resources, "elevator/" + type + "_modules", file);
            } catch (IOException | IllegalArgumentException | IndexOutOfBoundsException ex) {
                LogUtils.getLogger().error("Cannot load elevator cabin {}", file, ex);
            }
        }
        if (meshes[key] != null && !cabin.isInvisible()) {
            poses.pushPose();
            poses.mulPose(Axis.YP.rotationDegrees(cabin.getYRot()));
            meshes[key].render(poses, buffers, light, 0xffffffff);
            poses.popPose();
        }
        super.render(cabin, yaw, partialTick, poses, buffers, light);
    }
}
