package cn.minerealms.ImmersiveAstra.transition;

import java.util.UUID;

/** Direct crew vehicles use the same readiness handshake as the debug flight path. */
public interface FlightVehicle {
    boolean isPrimaryCraft();
    boolean canCrossBoundary();
    default boolean canPrepareBoundary() { return canCrossBoundary(); }
    UUID flightId();
    void setTransferHeld(boolean held);
}
