package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.assimploader.core.AssimpModelLoader;
import cn.minerealms.assimploader.core.ModelImportMode;
import cn.minerealms.assimploader.model.AssimpMesh;
import cn.minerealms.assimploader.model.AssimpScene;
import cn.minerealms.assimploader.render.SceneTransforms;
import cn.minerealms.assimploader.render.base.BaseAssimpRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.WeakHashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/** Native Assimp path; immutable scene imports and failures are cached until resource reload. */
public final class NativeLaunchRenderer extends BaseAssimpRenderer {
    private static final NativeLaunchRenderer RENDERER=new NativeLaunchRenderer();
    private static final Map<ResourceLocation,AssimpScene> SCENES=new HashMap<>();
    private static final Set<ResourceLocation> FAILED=new HashSet<>();
    private record CutModel(List<AABB> hatches, Matrix4f transform, List<SceneTransforms.Instance> meshes) {}
    private static final Map<AssimpMesh, AABB> SOURCE_BOUNDS = new IdentityHashMap<>();
    private static final Map<Entity, Map<ResourceLocation, CutModel>> PAD_MODELS = new WeakHashMap<>();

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
    public static boolean drawAsset(ResourceLocation part,PoseStack pose,MultiBufferSource buffers,int light,float partial) {
        if(!assetReady(part))return false;
        try {
            RENDERER.renderScene(SCENES.get(part),null,pose,buffers,light,OverlayTexture.NO_OVERLAY,partial);
            return true;
        } catch(Exception | LinkageError error) {
            FAILED.add(part);LogUtils.getLogger().error("Launch mesh unavailable: {}",part,error);return false;
        }
    }
    static boolean drawPad(Entity pad, String part, Matrix4f transform, List<AABB> hatches,
                           PoseStack pose, MultiBufferSource buffers, int light, float partial) {
        if (hatches.isEmpty()) return drawResource(part, pose, buffers, light, partial);
        var asset = spacecraftAsset(part + ".obj");
        if (!assetReady(asset)) return false;
        try {
            var scene = SCENES.get(asset);
            var cache = PAD_MODELS.computeIfAbsent(pad, ignored -> new HashMap<>());
            var variant = cache.get(asset);
            if (variant == null || !variant.hatches.equals(hatches) || !variant.transform.equals(transform)) {
                variant = new CutModel(hatches, new Matrix4f(transform), clippedMeshes(scene, transform, hatches));
                cache.put(asset, variant);
            }
            if (variant.meshes == null) return drawAsset(asset, pose, buffers, light, partial);
            RENDERER.renderInstances(scene, variant.meshes, pose, buffers, light, OverlayTexture.NO_OVERLAY);
            return true;
        } catch (Exception | LinkageError error) {
            if (FAILED.add(asset)) LogUtils.getLogger().error("Cannot render launch mesh with GT hatch openings: {}", asset, error);
            return false;
        }
    }

    private static List<SceneTransforms.Instance> clippedMeshes(AssimpScene scene, Matrix4f transform, List<AABB> hatches) {
        var result = new ArrayList<SceneTransforms.Instance>();
        boolean changed = false;
        for (var instance : SceneTransforms.instances(scene)) {
            var mesh = instance.mesh();
            var frame = new Matrix4f(transform).mul(instance.transform());
            var bounds = SOURCE_BOUNDS.computeIfAbsent(mesh, model -> HatchMeshClipper.bounds(model.getVertices()));
            if (!HatchMeshClipper.intersects(bounds, frame, hatches)) { result.add(instance); continue; }
            var triangles = mesh.getIndices().clone();
            for (int i = 0; i < triangles.length; i += 3) {
                int index = triangles[i];
                triangles[i] = triangles[i + 2];
                triangles[i + 2] = index;
            }
            var geometry = HatchMeshClipper.clip(mesh.getVertices(), mesh.getNormals(), mesh.getTexCoords(),
                    triangles, frame, hatches);
            if (geometry == null) result.add(instance);
            else {
                changed = true;
                if (geometry.triangles().length == 0) continue;
                var trimmed = AssimpMesh.fromOutwardTriangles(mesh.getName(), mesh.getMaterialIndex(), geometry.positions(),
                        geometry.triangles(), geometry.normals(), geometry.uv(), null);
                result.add(new SceneTransforms.Instance(trimmed, instance.transform(), instance.node()));
            }
        }
        return changed ? List.copyOf(result) : null;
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
    static AssimpScene yard(ResourceLocation part) { return assetReady(part) ? SCENES.get(part) : null; }
    static void clear() { SCENES.clear();FAILED.clear();SOURCE_BOUNDS.clear();PAD_MODELS.clear(); }
}
