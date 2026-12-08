package cn.minerealms.ImmersiveAstra.core.progression;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Standalone assertions; explicit AssertionError checks work without -ea. */
public final class ProgressionAssertions {
    private static int checks;

    public static void main(String[] args) {
        ProgressionCatalog catalog = ProgressionCatalog.STANDARD;
        checkCatalogShape(catalog);
        checkTiers();
        checkMinimumTiers(catalog);
        checkLowTierExclusions(catalog);
        checkPrototypeLightVehicles(catalog);
        checkCrewRules(catalog);
        checkX60Boundary(catalog);
        checkUnknownAndNull(catalog);
        System.out.println("ProgressionAssertions: " + checks + " checks passed");
    }

    private static void checkCatalogShape(ProgressionCatalog catalog) {
        List<VehicleFamily> families = catalog.families();
        check(families.size() == 6, "expected exactly six families");
        Set<VehicleId> ids = new HashSet<>();
        for (VehicleFamily family : families) {
            check(ids.add(family.id()), "duplicate family id: " + family.id());
            check(catalog.find(family.id()) == family, "lookup mismatch for " + family.id());
        }
        check(ids.equals(Set.of(VehicleId.values())), "unexpected family id set");
        boolean immutable = false;
        try {
            families.add(null);
        } catch (UnsupportedOperationException expected) {
            immutable = true;
        }
        check(immutable, "families() must return an immutable list");
        check(catalog == ProgressionCatalog.STANDARD, "catalog must be the single standard instance");
    }

    private static void checkTiers() {
        String[] names = {"LV", "MV", "HV", "EV", "IV", "LuV", "ZPM", "UV", "UHV"};
        long[] nominal = {32, 128, 512, 2048, 8192, 32768, 131072, 524288, 2097152};
        long[] recipe = {30, 120, 480, 1920, 7680, 30720, 122880, 491520, 1966080};
        check(Tier.values().length == names.length, "unexpected tier count");
        for (int i = 0; i < Tier.values().length; i++) {
            Tier tier = Tier.values()[i];
            check(tier.name().equals(names[i]), "tier name at " + i);
            check(tier.nominalVoltage() == nominal[i], "nominal voltage for " + tier);
            check(tier.conventionalRecipeEuPerTick() == recipe[i], "recipe EU/t for " + tier);
        }
        check(!Tier.LV.allowsAerospace() && !Tier.MV.allowsAerospace(), "LV/MV must exclude aerospace");
        check(Tier.HV.allowsAerospace(), "HV must allow aerospace");
        check(!Tier.LV.isBasicMaterialsTier(), "LV has no basic-materials stage");
        check(Tier.MV.isBasicMaterialsTier(), "MV is the basic-materials stage");
        check(!Tier.HV.isBasicMaterialsTier(), "HV is not the basic-materials stage");
        check(Tier.UV.supplies(Tier.HV) && !Tier.HV.supplies(Tier.UV), "tier ordering");
    }

    private static void checkMinimumTiers(ProgressionCatalog catalog) {
        check(catalog.find("P-01").minimumTier() == Tier.HV, "P-01 minimum tier");
        check(catalog.find("L-10").minimumTier() == Tier.HV, "L-10 minimum tier");
        check(catalog.find("C-20").minimumTier() == Tier.HV, "C-20 basic type at HV");
        check(catalog.find("C-20").fullTier() == Tier.EV, "C-20 full type at EV");
        check(catalog.find("C-20").crewTier() == Tier.HV, "C-20 basic crew at HV");
        check(catalog.find("H-40").minimumTier() == Tier.IV, "H-40 minimum tier");
        check(catalog.find("S-50").minimumTier() == Tier.LuV, "S-50 minimum tier");
        check(catalog.find("X-60").minimumTier() == Tier.ZPM, "X-60 prototype tier");
        check(catalog.find("X-60").fullTier() == Tier.UV, "X-60 full tier");
    }

    private static void checkLowTierExclusions(ProgressionCatalog catalog) {
        for (VehicleId id : VehicleId.values()) {
            String symbol = id.symbol();
            check(!catalog.isVoltageEligible(symbol, Tier.LV), id + " must not exist at LV");
            check(!catalog.isVoltageEligible(symbol, Tier.MV), id + " must not exist at MV");
            check(!catalog.isFullCapabilityEligible(symbol, Tier.LV), id + " full capability at LV");
            check(!catalog.isFullCapabilityEligible(symbol, Tier.MV), id + " full capability at MV");
        }
        check(!catalog.allowsCrew("C-20", Tier.MV), "no crew at MV");
    }

    private static void checkPrototypeLightVehicles(ProgressionCatalog catalog) {
        check(catalog.isVoltageEligible("P-01", Tier.HV), "P-01 accepted at HV");
        check(catalog.isVoltageEligible("L-10", Tier.HV), "L-10 accepted at HV");
        check(!catalog.isVoltageEligible("P-01", Tier.MV), "P-01 rejected at MV");
        check(!catalog.isVoltageEligible("L-10", Tier.MV), "L-10 rejected at MV");
        check(catalog.find("P-01").operation() == OperationMode.SUBORBITAL, "P-01 suborbital status");
        check(catalog.find("P-01").surfaceLaunch(), "P-01 has a surface launch");
        check(catalog.isSurfaceLaunched("P-01"), "P-01 is surface-launched even though suborbital");
        check(catalog.find("L-10").operation() == OperationMode.ORBITAL_LAUNCH, "L-10 orbital status");
        check(catalog.isSurfaceLaunched("L-10"), "L-10 launches from the surface into orbit");
        check(catalog.isUnmannedOnly("P-01") && catalog.isUnmannedOnly("L-10"), "P-01/L-10 unmanned only");
        check(!catalog.isUnmannedOnly("C-20"), "C-20 is crew capable");
        check(!catalog.isSurfaceLaunched("X-60"), "X-60 is not surface-launched");
        check(catalog.isOrbitalAssembly("X-60"), "X-60 assembled in orbit");
    }

    private static void checkCrewRules(ProgressionCatalog catalog) {
        for (Tier tier : new Tier[]{Tier.LV, Tier.MV}) {
            for (VehicleId id : VehicleId.values()) {
                check(!catalog.allowsCrew(id.symbol(), tier), "no crew below HV: " + id + " at " + tier);
                check(!catalog.allowsFullCrewCapability(id.symbol(), tier), "no full crew below HV: " + id + " at " + tier);
            }
        }
        for (VehicleId id : VehicleId.values()) {
            check(catalog.allowsCrew(id.symbol(), Tier.HV) == (id == VehicleId.C_20),
                    "only C-20 carries crew at HV: " + id);
            check(!catalog.allowsFullCrewCapability(id.symbol(), Tier.HV), "no full crew capability at HV: " + id);
        }
        check(catalog.allowsCrew(VehicleId.C_20, Tier.HV), "C-20 basic crew at HV by enum");
        check(catalog.allowsFullCrewCapability("C-20", Tier.EV), "C-20 full crew capability at EV");
        check(!catalog.allowsFullCrewCapability("P-01", Tier.UHV) && !catalog.allowsFullCrewCapability("L-10", Tier.UHV),
                "unmanned families have no full crew capability at UHV");
        check(!catalog.allowsCrew("P-01", Tier.UHV) && !catalog.allowsCrew("L-10", Tier.UHV),
                "unmanned families remain unmanned at UHV");
        check(catalog.allowsCrew("C-20", Tier.EV), "C-20 crew at EV");
        check(catalog.allowsCrew("H-40", Tier.IV), "H-40 crew at IV");
        check(catalog.allowsCrew("S-50", Tier.LuV), "S-50 crew at LuV");
        check(!catalog.allowsCrew("X-60", Tier.ZPM) && catalog.allowsCrew("X-60", Tier.UV),
                "X-60 crew follows its full UV capability");
        check(!catalog.allowsFullCrewCapability("H-40", Tier.EV) && catalog.allowsFullCrewCapability("H-40", Tier.IV),
                "H-40 full crew capability at IV");
    }

    private static void checkX60Boundary(ProgressionCatalog catalog) {
        VehicleFamily x60 = catalog.find("X-60");
        check(x60.hasPrototypeStage(), "X-60 has prototype/full stages");
        check(catalog.isVoltageEligible("X-60", Tier.ZPM), "X-60 prototype at ZPM");
        check(!catalog.isFullCapabilityEligible("X-60", Tier.ZPM), "X-60 full system unavailable at ZPM");
        check(catalog.isVoltageEligible("X-60", Tier.UV), "X-60 prototype at UV");
        check(catalog.isFullCapabilityEligible("X-60", Tier.UV), "X-60 full system at UV");
        VehicleFamily c20 = catalog.find("C-20");
        check(c20.hasPrototypeStage(), "C-20 has HV basic / EV full stages");
        check(catalog.isVoltageEligible("C-20", Tier.HV), "C-20 basic type at HV");
        check(!catalog.isFullCapabilityEligible("C-20", Tier.HV), "C-20 full type unavailable at HV");
        check(catalog.isFullCapabilityEligible("C-20", Tier.EV), "C-20 full type at EV");
        for (VehicleId id : VehicleId.values()) {
            if (id == VehicleId.X_60 || id == VehicleId.C_20) continue;
            VehicleFamily family = catalog.find(id);
            check(!family.hasPrototypeStage(), id + " has no prototype stage");
            check(family.minimumTier() == family.fullTier(), id + " full tier equals minimum tier");
            check(family.crewTier() == family.minimumTier(), id + " crew tier equals minimum tier");
        }
        boolean rejected = false;
        try {
            new VehicleFamily(VehicleId.C_20, "invalid", Tier.HV, Tier.EV, Tier.IV, true,
                    OperationMode.ORBITAL_LAUNCH, "crew tier above full tier");
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        check(rejected, "crew tier must stay within minimum..full range");
    }

    private static void checkUnknownAndNull(ProgressionCatalog catalog) {
        check(catalog.find((String) null) == null, "null string lookup");
        check(catalog.find((VehicleId) null) == null, "null enum lookup");
        check(catalog.find("Y-99") == null, "unknown id lookup");
        check(catalog.find("p-01") == null, "lookup is case sensitive");
        check(VehicleId.fromSymbol(null) == null, "null symbol parse");
        check(VehicleId.fromSymbol("P-01") == VehicleId.P_01, "known symbol parse");
        check(!catalog.isVoltageEligible((String) null, Tier.HV), "null id eligibility");
        check(!catalog.isVoltageEligible((VehicleId) null, Tier.HV), "null enum eligibility");
        check(!catalog.isVoltageEligible("P-01", null), "null tier eligibility");
        check(!catalog.isVoltageEligible("Y-99", Tier.HV), "unknown id eligibility");
        check(!catalog.isFullCapabilityEligible((String) null, Tier.UV), "null full-capability id");
        check(!catalog.allowsCrew((String) null, Tier.EV), "null crew id");
        check(!catalog.allowsCrew("P-01", null), "null crew tier");
        check(!catalog.allowsCrew("Y-99", Tier.UHV), "unknown crew id");
        check(!catalog.allowsFullCrewCapability((String) null, Tier.UHV), "null full crew id");
        check(!catalog.allowsFullCrewCapability("C-20", null), "null full crew tier");
        check(!catalog.isUnmannedOnly("Y-99"), "unknown unmanned status");
        check(!catalog.isSurfaceLaunched(null) && !catalog.isOrbitalAssembly(null), "null operation status");
        check(!Tier.LV.supplies(null), "null required tier");
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }

    private ProgressionAssertions() { }
}
