package cn.minerealms.ImmersiveAstra.hv;

/** Versioned propulsion budgets for the flight integrator and the LP-1 loader. */
public enum HvPropulsion {
    CHEMICAL("", 0, 0, 0, 0, 0, 0, 0, false),
    THAUMIC_EV_V1("thaumic_propellant", 23_000, 1850, 30_000, 950_000, 300, 210_000, 352, false),
    STARLIGHT_EV_V1("starlight_propellant", 22_000, 1930, 30_000, 930_000, 302, 205_000, 355, false),
    THAUMIC_IV_V1("thaumic_propellant", 22_700, 1850, 29_500, 960_000, 307, 210_000, 355, true),
    STARLIGHT_IV_V1("starlight_propellant", 21_750, 1930, 29_500, 940_000, 310, 205_000, 360, true);

    private final String fluid;
    private final int litres;
    private final int densityKgPerCubicMetre;
    private final double firstMass, firstThrust, firstIsp, secondThrust, secondIsp;
    private final boolean interrealmQualification;

    HvPropulsion(String fluid, int litres, int densityKgPerCubicMetre, double firstMass, double firstThrust, double firstIsp,
                 double secondThrust, double secondIsp, boolean interrealmQualification) {
        this.fluid = fluid;
        this.litres = litres;
        this.densityKgPerCubicMetre = densityKgPerCubicMetre;
        this.firstMass = firstMass;
        this.firstThrust = firstThrust;
        this.firstIsp = firstIsp;
        this.secondThrust = secondThrust;
        this.secondIsp = secondIsp;
        this.interrealmQualification = interrealmQualification;
    }

    public boolean arcane() { return this != CHEMICAL; }
    public boolean supports(HvVehicle vehicle) { return !arcane() || vehicle == HvVehicle.L10; }
    public boolean qualifiesForAlfheim() { return interrealmQualification; }
    public String fuelId() { return arcane() ? "immersiveastra:" + fluid : ""; }
    public int fuelMb(HvVehicle vehicle) { return arcane() ? litres : vehicle.fuelMb; }
    public int oxygenMb(HvVehicle vehicle) { return arcane() ? 0 : vehicle.oxygenMb; }
    public int fluidDensity() { return densityKgPerCubicMetre; }
    public double propellantMass(HvVehicle vehicle) { return arcane() ? litres*(densityKgPerCubicMetre/1000d) : vehicle.propellantMass(); }
    public double firstStagePropellant(HvVehicle vehicle) { return arcane() ? firstMass : vehicle.firstStagePropellant(); }
    public double firstStageThrust(HvVehicle vehicle) { return arcane() ? firstThrust : vehicle.thrust1; }
    public double firstStageIsp(HvVehicle vehicle) { return arcane() ? firstIsp : vehicle.isp1; }
    public double secondStageThrust(HvVehicle vehicle) {
        return arcane() ? secondThrust : switch (vehicle) {
            case C20 -> 840_000;
            case H40 -> 2_772_000;
            default -> 210_000;
        };
    }
    public double secondStageIsp() { return arcane() ? secondIsp : 350; }
}
