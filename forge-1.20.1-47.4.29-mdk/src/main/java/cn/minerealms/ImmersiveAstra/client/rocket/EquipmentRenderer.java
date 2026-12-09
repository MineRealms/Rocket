package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.launch.LaunchMeshes;
import com.google.gson.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.registries.ForgeRegistries;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** One cached scene per asset, shared by inventory, dropped items and both hands. */
public final class EquipmentRenderer extends BlockEntityWithoutLevelRenderer {
    private record Fit(double x, double y, double z, float scale) {}
    private static final Map<String, Fit> FITS = new HashMap<>();
    private static boolean loaded;
    private static EquipmentRenderer instance;
    private static final Model NO_ARMOR = new Model(RenderType::entityCutoutNoCull) {
        @Override public void renderToBuffer(PoseStack pose, VertexConsumer vertices, int light, int overlay,
                float red, float green, float blue, float alpha) {}
    };

    private EquipmentRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    public static IClientItemExtensions extensions(boolean suit) {
        return new IClientItemExtensions() {
            @Override public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (instance == null) instance = new EquipmentRenderer();
                return instance;
            }
            @Override public Model getGenericArmorModel(LivingEntity entity, ItemStack stack,
                    EquipmentSlot slot, HumanoidModel<?> original) {
                return suit ? NO_ARMOR : original;
            }
        };
    }

    static void clear() {
        if (!RenderSystem.isOnRenderThread()) { RenderSystem.recordRenderCall(EquipmentRenderer::clear); return; }
        FITS.clear(); loaded = false;
    }

    private static void loadFits() {
        if (loaded) return;
        loaded = true;
        try (var stream = Minecraft.getInstance().getResourceManager().open(ResourceLocation.fromNamespaceAndPath(
                ExampleMod.MODID, "spacecraft/equipment/manifest.json"));
                var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            for (JsonElement element : JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("parts")) {
                var part = element.getAsJsonObject();
                if (!part.get("bone").isJsonNull()) continue;
                var bounds = part.getAsJsonArray("bounds_runtime");
                var low = bounds.get(0).getAsJsonArray(); var high = bounds.get(1).getAsJsonArray();
                double[] center = new double[3]; double extent = 0;
                for (int axis = 0; axis < 3; axis++) {
                    double a = low.get(axis).getAsDouble(), b = high.get(axis).getAsDouble();
                    if (!Double.isFinite(a) || !Double.isFinite(b) || b < a) throw new IllegalArgumentException("Invalid equipment bounds");
                    center[axis] = (a + b) * .5; extent = Math.max(extent, b - a);
                }
                if (extent <= 0) throw new IllegalArgumentException("Empty equipment bounds");
                FITS.put(part.get("id").getAsString(), new Fit(center[0], center[1], center[2], (float)(.8 / extent)));
            }
        } catch (Exception error) { LogUtils.getLogger().error("Equipment manifest unavailable", error); }
    }

    static void draw(String id, PoseStack pose, MultiBufferSource buffers, int light) {
        String asset = "equipment/" + id;
        if (LaunchMeshes.available() && NativeLaunchRenderer.drawResource(asset, pose, buffers, light, 0)) return;
        for (var batch : SpacecraftMesh.batches(asset)) batch.draw(pose.last(), buffers, light);
    }

    @Override public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose,
            MultiBufferSource buffers, int light, int overlay) {
        var key = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (key == null || !key.getNamespace().equals(ExampleMod.MODID)) return;
        loadFits(); Fit fit = FITS.get(key.getPath()); if (fit == null) return;
        pose.pushPose();
        try {
            pose.translate(.5, .5, .5); pose.scale(fit.scale(), fit.scale(), fit.scale());
            pose.translate(-fit.x(), -fit.y(), -fit.z());
            draw(key.getPath(), pose, buffers, light);
        } finally { pose.popPose(); }
    }
}
