package cn.minerealms.ImmersiveAstra.core.progression;

import java.util.Objects;

/**
 * Descriptive family metadata only: minimum, basic-crew and full voltage tiers, crew capability
 * and ground/orbital status. It does not authorize research, grant certification, register recipes
 * or validate mass, thrust, propellant, docking or mission outcomes.
 */
public record VehicleFamily(
        VehicleId id,
        String name,
        Tier minimumTier,
        Tier fullTier,
        Tier crewTier,
        boolean crewCapable,
        OperationMode operation,
        String role) {

    public VehicleFamily {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(minimumTier, "minimumTier");
        Objects.requireNonNull(fullTier, "fullTier");
        Objects.requireNonNull(crewTier, "crewTier");
        Objects.requireNonNull(operation, "operation");
        Objects.requireNonNull(role, "role");
        if (fullTier.ordinal() < minimumTier.ordinal())
            throw new IllegalArgumentException("Full tier below minimum tier for " + id);
        if (crewTier.ordinal() < minimumTier.ordinal() || crewTier.ordinal() > fullTier.ordinal())
            throw new IllegalArgumentException("Crew tier outside minimum..full range for " + id);
    }

    /** P-01 and L-10 are unmanned at every tier; crewTier is ignored for unmanned families. */
    public boolean unmannedOnly() { return !crewCapable; }

    /** C-20 (HV basic / EV full) and X-60 (ZPM prototype / UV full) have separate capability tiers. */
    public boolean hasPrototypeStage() { return fullTier != minimumTier; }

    public boolean surfaceLaunch() { return operation.surfaceLaunch(); }
}
