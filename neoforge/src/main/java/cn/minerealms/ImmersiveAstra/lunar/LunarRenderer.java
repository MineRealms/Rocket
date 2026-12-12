package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.hv.client.SpacecraftMesh;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@EventBusSubscriber(modid = LunarSystems.MODID, value = Dist.CLIENT)
public final class LunarRenderer<T extends Entity> extends EntityRenderer<T> {
    private record Part(SpacecraftMesh mesh, double x, double y, double z, boolean descent) {}
    private final List<Part> parts = new ArrayList<>();

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(LunarSystems.CRAFT.get(), ctx -> new LunarRenderer<>(ctx, false));
        event.registerEntityRenderer(LunarSystems.STAGE.get(), ctx -> new LunarRenderer<>(ctx, true));
    }

    private LunarRenderer(EntityRendererProvider.Context context, boolean stage) {
        super(context);
        shadowRadius = 0;
        // Forge manifest origins are already in Minecraft coordinates relative to the cabin.
        load(context, "lunar_descent", 0, -5, 0, true);
        if (!stage) {
            load(context, "lunar_ascent", 0, -1.68, 0, false);
            load(context, "lunar_hatch", 2.1, 0, -.675, false);
            load(context, "lunar_docking", 0, 4.2, 0, false);
        }
    }

    private void load(EntityRendererProvider.Context context, String name,
                      double x, double y, double z, boolean descent) {
        try {
            parts.add(new Part(SpacecraftMesh.load(context.getResourceManager(), "lunar", name + ".obj"),
                    x, y, z, descent));
        } catch (IOException | IllegalArgumentException | IndexOutOfBoundsException error) {
            LogUtils.getLogger().error("Cannot load lander mesh {}", name, error);
        }
    }

    @Override public ResourceLocation getTextureLocation(T entity) {
        return ResourceLocation.fromNamespaceAndPath(LunarSystems.MODID, "spacecraft/lunar/ceramic.png");
    }

    @Override public void render(T entity, float yaw, float partial, PoseStack poses,
                                 MultiBufferSource buffers, int light) {
        if (!entity.isInvisible()) for (var part : parts) {
            if (part.descent && entity instanceof LunarCraftEntity craft && craft.detached()) continue;
            poses.pushPose();
            poses.translate(part.x, part.y, part.z);
            part.mesh.render(poses, buffers, light, 0xffffffff);
            poses.popPose();
        }
        super.render(entity, yaw, partial, poses, buffers, light);
    }
}
