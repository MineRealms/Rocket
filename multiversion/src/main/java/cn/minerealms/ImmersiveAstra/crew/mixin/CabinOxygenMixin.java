package cn.minerealms.ImmersiveAstra.crew.mixin;

import cn.minerealms.ImmersiveAstra.crew.CrewSystems;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only bypass environmental checks on a passenger with an active, vehicle-bound supply.
 * Bubble maps, atmosphere, nearby entities, oxygenated armor and unrelated damage remain untouched. */
@Pseudo
@Mixin(targets = {
        "argent_matter.gcyr.common.entity.data.EntityOxygenSystem",
        "argent_matter.gcyr.common.entity.data.EntityTemperatureSystem"
}, remap = false)
abstract class CabinOxygenMixin {
    @Inject(method = {"oxygenTick", "temperatureTick"}, at = @At("HEAD"), cancellable = true,
            require = 0, remap = false)
    private static void astra$sealedCabin(LivingEntity entity, ServerLevel level, CallbackInfo ci) {
        if (entity instanceof ServerPlayer player && CrewSystems.supplied(player)) ci.cancel();
    }
}
