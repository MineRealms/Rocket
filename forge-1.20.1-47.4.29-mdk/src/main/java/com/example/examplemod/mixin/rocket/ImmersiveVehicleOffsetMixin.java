package com.example.examplemod.mixin.rocket;

import com.example.examplemod.rocket.RocketEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets="qouteall.imm_ptl.core.McHelper",remap=false)
public abstract class ImmersiveVehicleOffsetMixin {
    @Inject(method="getVehicleOffsetFromPassenger",at=@At("HEAD"),cancellable=true,remap=false)
    private static void rocketmod$cabinOffset(Entity vehicle,Entity passenger,CallbackInfoReturnable<Vec3> callback){
        // IP also requests the offset between its dismount and remount calls.
        if(vehicle instanceof RocketEntity rocket && rocket.isPrimaryCraft() && passenger instanceof Player && passenger.getUUID().equals(rocket.driverId())){
            callback.setReturnValue(rocket.position().subtract(rocket.localToWorld(rocket.cabinPosition())));
        }
    }
}
