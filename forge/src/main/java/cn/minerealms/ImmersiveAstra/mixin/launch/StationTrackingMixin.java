package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.station.StationVisibility;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets="net.minecraft.server.level.ChunkMap$TrackedEntity",remap=false)
public abstract class StationTrackingMixin {
    @Group(name="astra$stationTracking",min=1,max=1)
    @Redirect(method="updatePlayer(Lnet/minecraft/server/level/ServerPlayer;)V",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/Entity;broadcastToPlayer(Lnet/minecraft/server/level/ServerPlayer;)Z"),require=0,remap=false)
    private boolean astra$development(Entity entity,ServerPlayer player){
        return StationVisibility.tracks(player,entity)&&entity.broadcastToPlayer(player);
    }

    @Group(name="astra$stationTracking",min=1,max=1)
    @Redirect(method="m_140497_(Lnet/minecraft/server/level/ServerPlayer;)V",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/Entity;m_6459_(Lnet/minecraft/server/level/ServerPlayer;)Z"),require=0,remap=false)
    private boolean astra$production(Entity entity,ServerPlayer player){
        return StationVisibility.tracks(player,entity)&&entity.broadcastToPlayer(player);
    }
}
