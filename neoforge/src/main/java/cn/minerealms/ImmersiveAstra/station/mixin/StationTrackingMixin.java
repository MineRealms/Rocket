package cn.minerealms.ImmersiveAstra.station.mixin;

import cn.minerealms.ImmersiveAstra.freight.OrbitalFerry;
import cn.minerealms.ImmersiveAstra.station.StationPackets;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class StationTrackingMixin {
    @Shadow @Final Entity entity;

    @Redirect(method = "updatePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;broadcastToPlayer(Lnet/minecraft/server/level/ServerPlayer;)Z"))
    private boolean astra$tracksSite(Entity entity, ServerPlayer player) {
        return StationPackets.tracks(player,entity) && entity.broadcastToPlayer(player);
    }

    @ModifyExpressionValue(method = "updatePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ChunkMap;isChunkTracked(Lnet/minecraft/server/level/ServerPlayer;II)Z"))
    private boolean astra$retainRiddenFerry(boolean chunkTracked, ServerPlayer player) {
        // A mounted rider remains paired during the change of chunk subscription.
        return chunkTracked || entity instanceof OrbitalFerry && player.getVehicle() == entity;
    }
}
