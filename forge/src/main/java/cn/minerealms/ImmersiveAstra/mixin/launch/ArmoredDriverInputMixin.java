package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.frontier.vehicle.ArmoredVehicle;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ServerPlayer.class, remap = false)
abstract class ArmoredDriverInputMixin {
    @Inject(method = {"setPlayerInput", "m_8980_"}, at = @At("TAIL"), remap = false)
    private void astra$springJump(float steering, float throttle, boolean jump, boolean sneak, CallbackInfo info) {
        ServerPlayer driver = (ServerPlayer) (Object) this;
        if (driver.getVehicle() instanceof ArmoredVehicle vehicle) vehicle.setJumpInput(driver, jump);
    }
}
