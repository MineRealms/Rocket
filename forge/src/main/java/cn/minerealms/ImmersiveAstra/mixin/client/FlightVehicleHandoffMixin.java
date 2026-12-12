package cn.minerealms.ImmersiveAstra.mixin.client;

import cn.minerealms.ImmersiveAstra.client.flight.ClientFlightHandoff;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ClientLevel.class, remap = false)
abstract class FlightVehicleHandoffMixin {
    @Inject(method = {"addEntity", "m_104739_"}, at = @At("TAIL"), remap = false)
    private void rocket$mountAfterSpawn(int id, Entity entity, CallbackInfo ci) { ClientFlightHandoff.reattachVehicle(); }
}
