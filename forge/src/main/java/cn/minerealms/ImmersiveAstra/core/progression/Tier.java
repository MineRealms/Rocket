package cn.minerealms.ImmersiveAstra.core.progression;

/** GTM-style voltage tiers with nominal voltage and conventional recipe EU/t (docs/24 section 2). */
public enum Tier {
    LV(32, 30),
    MV(128, 120),
    HV(512, 480),
    EV(2048, 1920),
    IV(8192, 7680),
    LuV(32768, 30720),
    ZPM(131072, 122880),
    UV(524288, 491520),
    UHV(2097152, 1966080);

    private final long nominalVoltage;
    private final long conventionalRecipeEuPerTick;

    Tier(long nominalVoltage, long conventionalRecipeEuPerTick) {
        this.nominalVoltage = nominalVoltage;
        this.conventionalRecipeEuPerTick = conventionalRecipeEuPerTick;
    }

    public long nominalVoltage() { return nominalVoltage; }

    public long conventionalRecipeEuPerTick() { return conventionalRecipeEuPerTick; }

    /** Voltage-only comparison; never grants research, certification, recipes or flight permission. */
    public boolean supplies(Tier required) {
        return required != null && ordinal() >= required.ordinal();
    }

    /** Aerospace content starts at HV; LV and MV have no vehicles, facilities or launch sites. */
    public boolean allowsAerospace() { return supplies(HV); }

    /** LV and MV can premanufacture materials for the HV aerospace program. */
    public boolean isBasicMaterialsTier() { return this == LV || this == MV; }
}
