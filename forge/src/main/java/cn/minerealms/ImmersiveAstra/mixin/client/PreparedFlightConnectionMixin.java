package cn.minerealms.ImmersiveAstra.mixin.client;

import cn.minerealms.ImmersiveAstra.client.flight.PreparedFlightConnection;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = ClientPacketListener.class, remap = false)
abstract class PreparedFlightConnectionMixin implements PreparedFlightConnection {
    @Shadow(aliases = "f_104890_", remap = false)
    private ClientLevel.ClientLevelData levelData;
    @Shadow(aliases = "f_104897_", remap = false)
    private int serverChunkRadius;

    @Override
    public void rocket$usePreparedLevelData(ClientLevel.ClientLevelData data) { levelData = data; }
    @Override public int rocket$serverViewDistance() { return serverChunkRadius; }
}
