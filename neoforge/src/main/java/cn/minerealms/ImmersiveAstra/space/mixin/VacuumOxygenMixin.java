package cn.minerealms.ImmersiveAstra.space.mixin;

import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;

import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Use GCYR's oxygen rules, including its configuration, oxygen spreaders and suits.
 * Do not claim the level as an orbit, which would also activate GCYR's reentry logic. */
@Pseudo
@Mixin(targets = "argent_matter.gcyr.data.loader.PlanetData", remap = false)
abstract class VacuumOxygenMixin {
    @Inject(method = "isSpaceLevel", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void astra$vacuum(Level level, CallbackInfoReturnable<Boolean> result) {
        if (SpaceRuntime.inSpace(level)) result.setReturnValue(true);
    }
}
