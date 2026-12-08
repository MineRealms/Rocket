package cn.minerealms.ImmersiveAstra.client.flight;

import net.minecraft.client.multiplayer.ClientLevel;

/** Keeps the packet listener and the reused destination level on the same mutable world data. */
public interface PreparedFlightConnection {
    void rocket$usePreparedLevelData(ClientLevel.ClientLevelData data);
    int rocket$serverViewDistance();
}
