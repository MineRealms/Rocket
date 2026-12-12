package cn.minerealms.ImmersiveAstra.mixin.client;

import cn.minerealms.ImmersiveAstra.client.flight.PreparedFlightScene;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ClientChunkCache.class, remap = false)
abstract class PreparedChunkLightMixin {
    @Inject(method = {"onLightUpdate", "m_6506_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void rocket$preparedLighting(LightLayer layer, SectionPos section, CallbackInfo ci) {
        if (PreparedFlightScene.isInactive((Level) ((ClientChunkCache) (Object) this).getLevel())) ci.cancel();
    }
}
