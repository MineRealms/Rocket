package cn.minerealms.ImmersiveAstra.core.progression;

import java.util.Objects;

/**
 * Descriptive family metadata only: basic/minimum and full voltage tiers, crew capability and
 * ground/orbital status. The basic/full distinction for C-20 (HV/EV) is descriptive
 * voltage guidance; it does not authorize research, grant certification, register recipes or
 * validate mass, thrust, propellant, docking or mission outcomes.
 */
public record VehicleFamily(
        VehicleId id,
        String name,
        Tier minimumTier,
        Tier fullTier,
        boolean crewCapable,
        OperationMode operation,
        String role) {

    public VehicleFamily {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(minimumTier, "minimumTier");
        Objects.requireNonNull(fullTier, "fullTier");
        Objects.requireNonNull(operation, "operation");
        Objects.requireNonNull(role, "role");
        if (fullTier.ordinal() < minimumTier.ordinal())
            throw new IllegalArgumentException("Full tier below minimum tier for " + id);
    }

    /** P-01 and L-10 are unmanned at every tier. */
    public boolean unmannedOnly() { return !crewCapable; }

    /** C-20 has basic (HV) and full (EV) tiers. */
    public boolean hasPrototypeStage() { return fullTier != minimumTier; }

    public boolean surfaceLaunch() { return operation.surfaceLaunch(); }
}
