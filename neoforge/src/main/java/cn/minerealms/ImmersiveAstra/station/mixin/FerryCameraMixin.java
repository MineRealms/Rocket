package cn.minerealms.ImmersiveAstra.station.mixin;

import cn.minerealms.ImmersiveAstra.freight.OrbitalFerry;
import cn.minerealms.ImmersiveAstra.shipyard.shared.FerryWindow;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class FerryCameraMixin {
    @Shadow protected abstract void setPosition(Vec3 position);

    @Inject(method="setup", at=@At("TAIL"))
    private void immersiveastra$ferryCamera(BlockGetter level, Entity entity, boolean detached,
                                            boolean mirrored, float partial, CallbackInfo ci) {
        if (detached && entity.getVehicle() instanceof OrbitalFerry ferry && !ferry.freighter())
            setPosition(FerryWindow.chase(entity, ferry, mirrored, partial));
    }
}
