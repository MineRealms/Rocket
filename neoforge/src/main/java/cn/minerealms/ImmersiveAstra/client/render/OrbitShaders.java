package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.Astra;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import java.io.IOException;

@EventBusSubscriber(modid = Astra.MOD_ID, value = Dist.CLIENT)
public final class OrbitShaders {
    private static ShaderInstance surface;
    private static ShaderInstance sky;
    private static ShaderInstance plume;

    private OrbitShaders() {}

    public static ShaderInstance surface() { return surface; }
    public static ShaderInstance sky() { return sky; }
    public static ShaderInstance plume() { return plume; }

    @SubscribeEvent
    public static void register(RegisterShadersEvent event) throws IOException {
        OrbitalTerrainRenderer.invalidateTerrain();
        WorldTerrainAtlas.invalidate();
        event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "orbit_surface"), DefaultVertexFormat.POSITION_TEX_COLOR),
                shader -> surface = shader);
        event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "orbit_sky"), DefaultVertexFormat.POSITION), shader -> sky = shader);
        event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "rocket_plume"), DefaultVertexFormat.POSITION_TEX_COLOR), shader -> plume = shader);
    }
}
