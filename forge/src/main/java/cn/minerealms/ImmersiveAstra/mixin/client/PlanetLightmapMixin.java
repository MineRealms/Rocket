package cn.minerealms.ImmersiveAstra.mixin.client;

import cn.minerealms.ImmersiveAstra.client.render.PlanetVisuals;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LightTexture.class)
abstract class PlanetLightmapMixin {
    @Unique private PlanetVisuals.Lightmap astra$planetLight;

    @Inject(method = "updateLightTexture", at = @At("HEAD"))
    private void astra$readPlanetLight(float partialTick, CallbackInfo ci) {
        astra$planetLight = PlanetVisuals.lightmap(Minecraft.getInstance());
    }

    // The vanilla cosine follows the overworld clock, or fixed_time in some outer worlds.
    @org.spongepowered.asm.mixin.injection.Redirect(method="updateLightTexture", require=0,
            at=@At(value="INVOKE", target="Lnet/minecraft/client/multiplayer/ClientLevel;getSkyDarken(F)F"))
    private float astra$stellarDay(net.minecraft.client.multiplayer.ClientLevel level,float partial) {
        if (astra$planetLight==null) return level.getSkyDarken(partial);
        return .2f+.8f*astra$planetLight.daylight();
    }

    @ModifyArg(method = "updateLightTexture", index = 2, at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/platform/NativeImage;setPixelRGBA(III)V"))
    private int astra$writePlanetLight(int block, int sky, int color) {
        return astra$planetLight == null ? color : astra$planetLight.pixel(color, block, sky);
    }
}
