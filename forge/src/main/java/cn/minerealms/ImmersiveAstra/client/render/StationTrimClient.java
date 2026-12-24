package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.assimploader.core.AssimpModelLoader;
import cn.minerealms.assimploader.core.ModelImportMode;
import cn.minerealms.assimploader.render.ModelTextureCache;
import cn.minerealms.assimploader.rendering.SimpleMeshRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;

@Mod.EventBusSubscriber(modid = IA.MODID, value = Dist.CLIENT)
public final class StationTrimClient {
    private StationTrimClient() {}

    // Submit before StationSolarWings chooses the docking hardware for this frame.
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES && ModList.get().isLoaded("assimploader"))
            StationTrimRenderer.render(event.getPoseStack(), event.getCamera().getPosition(), event.getFrustum());
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        StationTrimRenderer.reload();
    }

    @Mod.EventBusSubscriber(modid = IA.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Resources {
        @SubscribeEvent public static void register(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((ResourceManagerReloadListener) manager -> StationTrimRenderer.reload());
        }
    }

    static StationTrimRenderer.Model load(ResourceManager resources, ResourceLocation id) throws IOException {
        return Assimp.load(resources, id);
    }

    private static final class Assimp {
        static StationTrimRenderer.Model load(ResourceManager resources, ResourceLocation id) throws IOException {
            // STATIC pretransforms and merges meshes sharing a material, losing the individual part names.
            var scene = AssimpModelLoader.loadCachedResource(resources, id, ModelImportMode.DYNAMIC);
            var first = scene.getMeshes().get(0);
            var model = new StationTrimRenderer.Model(() -> ModelTextureCache.getTexture(scene, first));
            for (var mesh : scene.getMeshes()) {
                model.add(mesh.getName(), mesh.getMaterialIndex(), mesh.getFaceCount(),
                        (pose, buffers, palette, light) -> SimpleMeshRenderer.render(
                                mesh, pose, buffers, palette, light, OverlayTexture.NO_OVERLAY));
            }
            return model;
        }
    }
}
