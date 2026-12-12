package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Level.class, remap = false)
abstract class VacuumWeatherMixin {
    @Inject(method = {"getRainLevel(F)F", "m_46722_(F)F", "getThunderLevel(F)F", "m_46661_(F)F"},
            at = @At("HEAD"), cancellable = true, remap = false, require = 2)
    private void astra$noWeatherInVacuum(float partialTick, CallbackInfoReturnable<Float> info) {
        if (PlanetRegistry.vacuum((Level) (Object) this)) info.setReturnValue(0f);
    }
}
