package cn.minerealms.ImmersiveAstra.mixin.client;

import cn.minerealms.ImmersiveAstra.space.SpaceEnvironment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = LevelRenderer.class, remap = false)
abstract class PlanetSnowRenderMixin {
    @ModifyVariable(method = {"renderSnowAndRain", "m_109703_"}, at = @At("STORE"), ordinal = 0, remap = false)
    private Biome.Precipitation astra$surfaceSnow(Biome.Precipitation precipitation) {
        return SpaceEnvironment.precipitation(Minecraft.getInstance().level, precipitation);
    }
}
