package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.Astra;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;

@EventBusSubscriber(modid = Astra.MOD_ID, value = Dist.CLIENT)
public final class StationTrimClient {
    private StationTrimClient() {}

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES && ModList.get().isLoaded("assimploader"))
            StationTrimRenderer.render(event.getPoseStack(), event.getCamera().getPosition(), event.getFrustum());
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        StationTrimRenderer.reload();
    }

    @EventBusSubscriber(modid = Astra.MOD_ID, value = Dist.CLIENT)
    public static final class Resources {
        @SubscribeEvent public static void register(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((ResourceManagerReloadListener) manager -> {
                StationTrimRenderer.reload();
                ClientStationScene.resourcesReloaded();
            });
        }
    }

    // NeoForge's build has no AssimpLoader compile dependency. Bind the same API as Forge once per reload.
    static StationTrimRenderer.Model load(ResourceManager resources, ResourceLocation id) throws ReflectiveOperationException {
        String api = "cn.minerealms.assimploader.";
        var loader = Class.forName(api + "core.AssimpModelLoader");
        var mode = Class.forName(api + "core.ModelImportMode");
        var sceneType = Class.forName(api + "model.AssimpScene");
        var meshType = Class.forName(api + "model.AssimpMesh");
        var scene = loader.getMethod("loadCachedResource", ResourceManager.class, ResourceLocation.class, mode)
                .invoke(null, resources, id, mode.getField("DYNAMIC").get(null));
        var meshes = (List<?>) sceneType.getMethod("getMeshes").invoke(scene);
        var first = meshes.getFirst();
        var texture = Class.forName(api + "render.ModelTextureCache").getMethod("getTexture", sceneType, meshType);
        var model = new StationTrimRenderer.Model(() -> (ResourceLocation) texture.invoke(null, scene, first));
        var name = meshType.getMethod("getName");
        var material = meshType.getMethod("getMaterialIndex");
        var triangles = meshType.getMethod("getFaceCount");
        var signature = MethodType.methodType(void.class, meshType, PoseStack.class, MultiBufferSource.class,
                ResourceLocation.class, int.class, int.class);
        var draw = MethodHandles.publicLookup().findStatic(Class.forName(api + "rendering.SimpleMeshRenderer"),
                "render", signature).asType(signature.changeParameterType(0, Object.class));
        for (var mesh : meshes) {
            model.add((String) name.invoke(mesh), (int) material.invoke(mesh), (int) triangles.invoke(mesh),
                    (pose, buffers, palette, light) -> {
                        try {
                            draw.invokeExact(mesh, pose, buffers, palette, light, OverlayTexture.NO_OVERLAY);
                        } catch (RuntimeException | Error error) {
                            throw error;
                        } catch (Throwable error) {
                            throw new IllegalStateException(error);
                        }
                    });
        }
        return model;
    }
}
