package cn.minerealms.ImmersiveAstra.gcyr.mixin;

import cn.minerealms.ImmersiveAstra.client.render.AltitudeVisuals;
import cn.minerealms.ImmersiveAstra.client.render.EarthOrbitVisuals;
import cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge;
import cn.minerealms.ImmersiveAstra.venus.VenusContent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Select our GCYR surface and orbit effects by world key. */
@Mixin(value = ClientLevel.class, remap = false)
abstract class EarthOrbitEffectsMixin {
    @Inject(method = {"effects", "m_104583_"}, at = @At("RETURN"), cancellable = true, remap = false)
    private void rocket$earthOrbitEffects(CallbackInfoReturnable<DimensionSpecialEffects> cir) {
        var dimension = ((ClientLevel) (Object) this).dimension();
        if (VenusContent.VENUS.equals(dimension)) cir.setReturnValue(AltitudeVisuals.venusEffects());
        else if (EarthOrbitVisuals.orbit(dimension) || ShaderpackBridge.managedGcyrSky(dimension))
            cir.setReturnValue(AltitudeVisuals.earthOrbitEffects());
    }
}
