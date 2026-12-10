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
        return drawAsset(ResourceLocation.fromNamespaceAndPath("immersiveastra", "spacecraft/" + part), pose, buffers, light, partial);
    }
    static boolean drawAsset(ResourceLocation part,PoseStack pose,MultiBufferSource buffers,int light,float partial) {
        if(FAILED.contains(part)) return false;
        try {
            AssimpScene scene=SCENES.get(part);
            if(scene==null) {
                scene=AssimpModelLoader.loadCachedResource(Minecraft.getInstance().getResourceManager(),
                        part,ModelImportMode.STATIC);
                SCENES.put(part,scene);
            }
            RENDERER.renderScene(scene,null,pose,buffers,light,OverlayTexture.NO_OVERLAY,partial);
            return true;
        } catch(Exception error) {
            FAILED.add(part);LogUtils.getLogger().error("Launch mesh unavailable: {}",part,error);return false;
        }
    }
    static void clear() { SCENES.clear();FAILED.clear(); }
}
