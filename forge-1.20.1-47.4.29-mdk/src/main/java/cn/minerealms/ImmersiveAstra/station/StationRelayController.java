package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.core.BlockPos;

import java.util.UUID;

/** Authority for a formed multiblock and the elevator route it belongs to. */
public interface StationRelayController {
    UUID relayOwner();
    UUID relayNetwork();
    boolean relayActive();

    default boolean acceptsWallPort(BlockPos position) {
        return false;
    }

    /** Only a ground terminal that can supply an orbit may request a ground chunk ticket. */
    default BlockPos relayGroundTicketCenter() {
        return null;
    }
}
