package cn.minerealms.ImmersiveAstra.mixin.client;

import cn.minerealms.ImmersiveAstra.client.render.PlanetVisuals;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LightTexture.class)
abstract class PlanetLightmapMixin {
    @Unique private PlanetVisuals.Lightmap astra$planetLight;

    @Inject(method = {"updateLightTexture", "m_109881_"}, remap = false, at = @At("HEAD"))
    private void astra$readPlanetLight(float partialTick, CallbackInfo ci) {
        astra$planetLight = PlanetVisuals.lightmap(Minecraft.getInstance());
    }

    // The vanilla cosine follows the overworld clock, or fixed_time in some outer worlds.
    @Redirect(method = "updateLightTexture", require = 0, remap = false,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getSkyDarken(F)F"))
    private float astra$stellarDay(net.minecraft.client.multiplayer.ClientLevel level, float partial) {
        if (astra$planetLight == null) return level.getSkyDarken(partial);
        return .2f + .8f * astra$planetLight.daylight();
    }

    @Redirect(method = "m_109881_", require = 0, remap = false,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;m_104805_(F)F"))
    private float astra$stellarDaySrg(net.minecraft.client.multiplayer.ClientLevel level, float partial) {
        return astra$stellarDay(level, partial);
    }

    @Group(name = "astraPlanetPixel", min = 1, max = 1)
    @ModifyArg(method = "updateLightTexture", index = 2, require = 0, remap = false,
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/NativeImage;setPixelRGBA(III)V"))
    private int astra$writePlanetLight(int block, int sky, int color) {
        return astra$planetLight == null ? color : astra$planetLight.pixel(color, block, sky);
    }

    @Group(name = "astraPlanetPixel", min = 1, max = 1)
    @ModifyArg(method = "m_109881_", index = 2, require = 0, remap = false,
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/NativeImage;m_84988_(III)V"))
    private int astra$writePlanetLightSrg(int block, int sky, int color) {
        return astra$writePlanetLight(block, sky, color);
    }
}
