package cn.minerealms.ImmersiveAstra.space.mixin;

import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import cn.minerealms.ImmersiveAstra.space.MicrogravityMotion;

import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ServerGamePacketListenerImpl.class, remap = false)
abstract class OrbitalMovementListenerMixin {
    @Shadow private boolean clientIsFloating;
    @Shadow private boolean clientVehicleIsFloating;

    @Inject(method = "tick", at = @At("HEAD"), remap = false)
    private void astra$orbitalFloatingIsExpected(CallbackInfo info) {
        var level = ((ServerGamePacketListenerImpl) (Object) this).player.serverLevel();
        if (!PlanetRegistry.zeroGravity(level) && !MicrogravityMotion.orbital(level)) return;
        clientIsFloating = false;
        clientVehicleIsFloating = false;
    }
}
