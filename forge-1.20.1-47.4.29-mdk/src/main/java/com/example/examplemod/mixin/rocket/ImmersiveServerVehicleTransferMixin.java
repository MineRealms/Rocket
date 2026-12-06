package com.example.examplemod.mixin.rocket;

import com.example.examplemod.rocket.RocketEntity;
import com.example.examplemod.rocket.RocketEvents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.ducks.IEServerPlayerEntity;
import net.minecraft.server.level.ServerPlayer;
import com.example.examplemod.compat.immptl.DebugFlightPortal;

@Mixin(targets="qouteall.imm_ptl.core.teleportation.ServerTeleportationManager",remap=false)
public abstract class ImmersiveServerVehicleTransferMixin {
    @Inject(method="canPlayerTeleport",at=@At("HEAD"),cancellable=true,remap=false)
    private void rocketmod$validateMountedBoundary(ServerPlayer player,ResourceKey<Level> previousDimension,Vec3 previousPosition,Entity portalEntity,CallbackInfoReturnable<Boolean> callback){
        if(player.getVehicle() instanceof RocketEntity rocket && rocket.isPrimaryCraft() && portalEntity instanceof DebugFlightPortal portal){
            callback.setReturnValue(portal.canTeleportEntity(player)
                    && player.level().dimension().equals(previousDimension)
                    && player.position().distanceToSqr(previousPosition)<256
                    && portal.getDistanceToPlane(previousPosition)<20);
        }
    }
    @Redirect(method="changePlayerDimension",at=@At(value="INVOKE",target="Lqouteall/imm_ptl/core/ducks/IEServerPlayerEntity;stopRidingWithoutTeleportRequest()V",remap=false),remap=false,require=1)
    private void rocketmod$scopedDismount(IEServerPlayerEntity player){
        Entity rider=(Entity)player;
        if(rider.getVehicle() instanceof RocketEntity rocket && rocket.isPrimaryCraft()){
            RocketEvents.withAuthorizedDismount(rocket,player::stopRidingWithoutTeleportRequest);
        }else player.stopRidingWithoutTeleportRequest();
    }

    @Inject(method="teleportVehicleAcrossDimensions",at=@At("RETURN"),remap=false)
    private void rocketmod$restoreCraftMotion(Entity original,ResourceKey<Level> destination,Vec3 eyePosition,CallbackInfoReturnable<Entity> callback){
        if(original instanceof RocketEntity source && callback.getReturnValue() instanceof RocketEntity restored && restored.isPrimaryCraft()){
            restored.setDeltaMovement(source.getDeltaMovement());
            restored.afterTransfer();
        }
    }
}
