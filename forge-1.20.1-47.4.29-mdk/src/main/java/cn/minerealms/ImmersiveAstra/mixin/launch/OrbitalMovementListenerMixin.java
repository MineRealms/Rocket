package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ServerGamePacketListenerImpl.class, remap = false)
abstract class OrbitalMovementListenerMixin {
    @Shadow(aliases = "f_9736_", remap = false) private boolean clientIsFloating;
    @Shadow(aliases = "f_9738_", remap = false) private boolean clientVehicleIsFloating;

    @Inject(method = {"tick", "m_9933_"}, at = @At("HEAD"), remap = false)
    private void astra$orbitalFloatingIsExpected(CallbackInfo info) {
        if (!PlanetRegistry.weightless(((ServerGamePacketListenerImpl) (Object) this).player.serverLevel())) return;
        clientIsFloating = false;
        clientVehicleIsFloating = false;
    }
}
