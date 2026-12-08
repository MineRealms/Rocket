package cn.minerealms.ImmersiveAstra.core.progression;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Bounded immutable descriptive catalog for docs/24-space-program-and-industry.md sections 2-3.
 * Eligibility queries are voltage-only: they never grant research, certification, recipes,
 * construction rights or flight permission, and they do not replace physical/mission checks.
 */
public final class ProgressionCatalog {
    public static final ProgressionCatalog STANDARD = new ProgressionCatalog();

    private final List<VehicleFamily> families;
    private final Map<VehicleId, VehicleFamily> byId;

    private ProgressionCatalog() {
        families = List.of(
                new VehicleFamily(VehicleId.P_01, "P-01 prototype sounding rocket", Tier.HV, Tier.HV, Tier.HV,
                        false, OperationMode.SUBORBITAL,
                        "Suborbital telemetry and instrument recovery; no universal cargo bay or docking port"),
                new VehicleFamily(VehicleId.L_10, "L-10 light launch vehicle", Tier.HV, Tier.HV, Tier.HV,
                        false, OperationMode.ORBITAL_LAUNCH,
                        "Two-stage unmanned satellite and light supply delivery; no crew passage"),
                new VehicleFamily(VehicleId.C_20, "C-20 medium launch vehicle", Tier.HV, Tier.EV, Tier.HV,
                        true, OperationMode.ORBITAL_LAUNCH,
                        "HV basic crewed type for the first Moon landing; EV unlocks full cargo/tanker capability"),
                new VehicleFamily(VehicleId.H_40, "H-40 heavy launch vehicle", Tier.IV, Tier.IV, Tier.IV,
                        true, OperationMode.ORBITAL_LAUNCH,
                        "Station sections, lunar landing and heavy logistics with C-20 return interface"),
                new VehicleFamily(VehicleId.S_50, "S-50 super heavy launch vehicle", Tier.LuV, Tier.LuV, Tier.LuV,
                        true, OperationMode.ORBITAL_LAUNCH,
                        "Large station sections and bulk fuel for deep-space assembly"),
                new VehicleFamily(VehicleId.X_60, "X-60 orbital transfer system", Tier.ZPM, Tier.UV, Tier.UV,
                        true, OperationMode.ORBITAL_ASSEMBLY,
                        "Orbital-assembled transfer stages; ZPM prototype, UV full system"));
        Map<VehicleId, VehicleFamily> lookup = new EnumMap<>(VehicleId.class);
        for (VehicleFamily family : families) lookup.put(family.id(), family);
        byId = Map.copyOf(lookup);
    }

    public List<VehicleFamily> families() { return families; }

    /** Returns null for null or unknown ids; no research state is consulted. */
    public VehicleFamily find(String id) {
        VehicleId parsed = VehicleId.fromSymbol(id);
        return parsed == null ? null : byId.get(parsed);
    }

    public VehicleFamily find(VehicleId id) { return id == null ? null : byId.get(id); }

    /** Voltage-only minimum/prototype eligibility; false for null or unknown inputs. */
    public boolean isVoltageEligible(String id, Tier tier) {
        VehicleFamily family = find(id);
        return family != null && tier != null && tier.supplies(family.minimumTier());
    }

    public boolean isVoltageEligible(VehicleId id, Tier tier) {
        VehicleFamily family = find(id);
        return family != null && tier != null && tier.supplies(family.minimumTier());
    }

    /** Voltage-only full-capability eligibility (X-60 requires UV); never grants certification. */
    public boolean isFullCapabilityEligible(String id, Tier tier) {
        VehicleFamily family = find(id);
        return family != null && tier != null && tier.supplies(family.fullTier());
    }

    public boolean isFullCapabilityEligible(VehicleId id, Tier tier) {
        VehicleFamily family = find(id);
        return family != null && tier != null && tier.supplies(family.fullTier());
    }

    /**
     * Voltage-only basic crew eligibility: P-01/L-10 are unmanned; crew-capable families need their
     * crew tier (C-20 basic crew at HV, X-60 at UV). Never mission authorization.
     */
    public boolean allowsCrew(String id, Tier tier) {
        return allowsCrew(VehicleId.fromSymbol(id), tier);
    }

    public boolean allowsCrew(VehicleId id, Tier tier) {
        VehicleFamily family = find(id);
        return family != null && family.crewCapable() && tier != null && tier.supplies(family.crewTier());
    }

    /** Voltage-only crew eligibility with the family's full capability (C-20 full type at EV). */
    public boolean allowsFullCrewCapability(String id, Tier tier) {
        return allowsFullCrewCapability(VehicleId.fromSymbol(id), tier);
    }

    public boolean allowsFullCrewCapability(VehicleId id, Tier tier) {
        VehicleFamily family = find(id);
        return family != null && family.crewCapable() && tier != null && tier.supplies(family.fullTier());
    }

    public boolean isUnmannedOnly(String id) {
        VehicleFamily family = find(id);
        return family != null && family.unmannedOnly();
    }

    /** True for P-01 (suborbital surface launch) and surface-launched orbital families; X-60 is orbital assembly. */
    public boolean isSurfaceLaunched(String id) {
        VehicleFamily family = find(id);
        return family != null && family.surfaceLaunch();
    }

    public boolean isOrbitalAssembly(String id) {
        VehicleFamily family = find(id);
        return family != null && family.operation() == OperationMode.ORBITAL_ASSEMBLY;
    }
}
