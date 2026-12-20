package cn.minerealms.ImmersiveAstra.propulsion;

import java.util.List;

public final class PropellantPackaging {
    public static final String DEFAULT_FUEL = "gtceu:light_fuel";
    public static final List<String> CHEMICAL_FUELS = List.of(
            "gtceu:rp_1_rocket_fuel", "gtceu:kerosene", DEFAULT_FUEL);
    public static final String OXIDIZER = "gtceu:liquid_oxygen";
    public static final int CHARGE_EUT = 400;
    public static final int LUNAR_FUEL = 1_600;
    public static final int LUNAR_OXIDIZER = 2_880;
    public static final int LUNAR_OXYGEN = 900;
    public static final int LUNAR_COMMISSIONING_EU = 100_000;
    public static final int LUNAR_CABIN_EU = 200_000;
    public static final int LUNAR_ANALYSIS_EUT = 480;
    public static final int LUNAR_ANALYSIS_TICKS = 200;

    private PropellantPackaging() {}

    public static int chargeDuration(long energy) {
        if (energy % CHARGE_EUT != 0) throw new IllegalArgumentException("Inexact charge budget: " + energy);
        return Math.toIntExact(energy / CHARGE_EUT);
    }
}
