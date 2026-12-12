package cn.minerealms.ImmersiveAstra.station.mixin;

import cn.minerealms.ImmersiveAstra.station.StationSystems;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "argent_matter.gcyr.common.entity.data.EntityOxygenSystem", remap = false)
abstract class StationOxygenMixin {
    @Inject(method = "posHasOxygen", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void astra$stationAir(Level level, BlockPos pos, CallbackInfoReturnable<Boolean> result) {
        if (!(level instanceof ServerLevel server)) return;
        if (StationSystems.breathable(server, pos)) result.setReturnValue(true);
        else if (cn.minerealms.ImmersiveAstra.platform.neo.IntegrationService.adaptsCabin()) {
            var climate = cn.minerealms.ImmersiveAstra.environment.Habitats.local(server, pos);
            if (climate != null && climate.breathable()) result.setReturnValue(true);
        }
    }
}
