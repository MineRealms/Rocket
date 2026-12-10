package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.assimploader.core.AssimpModelLoader;
import cn.minerealms.assimploader.core.ModelImportMode;
import cn.minerealms.assimploader.model.AssimpScene;
import cn.minerealms.assimploader.render.base.BaseAssimpRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Native Assimp path; immutable scene imports and failures are cached until resource reload. */
final class NativeLaunchRenderer extends BaseAssimpRenderer {
    private static final NativeLaunchRenderer RENDERER=new NativeLaunchRenderer();
    private static final Map<ResourceLocation,AssimpScene> SCENES=new HashMap<>();
    private static final Set<ResourceLocation> FAILED=new HashSet<>();
    @Override protected String getModelName() { return "asterion_launch"; }
    static boolean draw(String part,PoseStack pose,MultiBufferSource buffers,int light,float partial) {
        return drawResource("native/"+part,pose,buffers,light,partial);
    }
    static boolean drawResource(String part,PoseStack pose,MultiBufferSource buffers,int light,float partial) {
        return drawModel(part + ".obj", pose, buffers, light, partial);
    }
    static boolean drawModel(String part,PoseStack pose,MultiBufferSource buffers,int light,float partial) {
        return drawAsset(spacecraftAsset(part), pose, buffers, light, partial);
    }
    static boolean drawAsset(ResourceLocation part,PoseStack pose,MultiBufferSource buffers,int light,float partial) {
        if(!assetReady(part))return false;
        try {
            RENDERER.renderScene(SCENES.get(part),null,pose,buffers,light,OverlayTexture.NO_OVERLAY,partial);
            return true;
        } catch(Exception | LinkageError error) {
            FAILED.add(part);LogUtils.getLogger().error("Launch mesh unavailable: {}",part,error);return false;
        }
    }
    static boolean modelReady(String part) {
        return assetReady(spacecraftAsset(part));
    }
    private static ResourceLocation spacecraftAsset(String part) {
        return ResourceLocation.fromNamespaceAndPath("immersiveastra", "spacecraft/" + part);
    }
    private static boolean assetReady(ResourceLocation part) {
        if(FAILED.contains(part)) return false;
        if(SCENES.containsKey(part))return true;
        try {
            AssimpScene scene=AssimpModelLoader.loadCachedResource(Minecraft.getInstance().getResourceManager(),
                    part,ModelImportMode.STATIC);
            if(scene==null||scene.getMeshes().isEmpty())throw new IllegalStateException("Assimp returned an empty scene");
            SCENES.put(part,scene);
            return true;
        } catch(Exception | LinkageError error) {
            FAILED.add(part);LogUtils.getLogger().error("Launch mesh unavailable: {}",part,error);return false;
        }
    }
    static void clear() { SCENES.clear();FAILED.clear(); }
}
