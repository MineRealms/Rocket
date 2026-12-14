package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.space.SpaceEnvironment;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = ServerLevel.class, remap = false)
abstract class PlanetSnowfallMixin {
    @ModifyVariable(method = {"tickChunk", "m_8714_"}, at = @At("STORE"), ordinal = 0, remap = false)
    private Biome.Precipitation astra$surfaceSnow(Biome.Precipitation precipitation) {
        return SpaceEnvironment.precipitation((ServerLevel) (Object) this, precipitation);
    }
}
