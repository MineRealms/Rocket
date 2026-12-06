package com.example.examplemod.mixin.rocket;

import com.example.examplemod.rocket.RocketEntity;
import com.example.examplemod.rocket.RocketEvents;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets="qouteall.imm_ptl.core.teleportation.ClientTeleportationManager",remap=false)
public abstract class ImmersiveClientVehicleTransferMixin {
    @Group(name="rocketmod$clientDismount",min=1,max=1)
    @Redirect(method="changePlayerDimension",at=@At(value="INVOKE",target="Lnet/minecraft/client/player/LocalPlayer;unRide()V",remap=false),remap=false,require=0)
    private static void rocketmod$developmentDismount(LocalPlayer player){rocketmod$dismount(player);}

    @Group(name="rocketmod$clientDismount",min=1,max=1)
    @Redirect(method="changePlayerDimension",at=@At(value="INVOKE",target="Lnet/minecraft/client/player/LocalPlayer;m_19877_()V",remap=false),remap=false,require=0)
    private static void rocketmod$productionDismount(LocalPlayer player){rocketmod$dismount(player);}

    private static void rocketmod$dismount(LocalPlayer player){
        if(player.getVehicle() instanceof RocketEntity rocket && rocket.isPrimaryCraft())RocketEvents.withAuthorizedDismount(rocket,player::unRide);
        else player.unRide();
    }
}
