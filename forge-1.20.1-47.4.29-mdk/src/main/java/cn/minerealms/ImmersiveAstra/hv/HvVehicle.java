package cn.minerealms.ImmersiveAstra.hv;

/** Fixed SI vehicle budgets. One Minecraft mB represents one litre here. */
public enum HvVehicle {
    P01("P-01", "proto", 18, 3.25, 14.2, 1800, 3160, 200_000, 650, 180, 175_000, 270),
    L10("L-10", "light", 34, 4.3, 29.05, 15_000, 27_000, 800_000, 2600, 850, 950_000, 300),
    C20("C-20", "medium", 52, 5.3, 43.02, 60_000, 108_000, 8_000_000, 10_400, 3400, 3_800_000, 300),
    H40("H-40", "heavy", 78, 6, 65, 198_000, 356_400, 24_000_000, 29_000, 2600, 12_540_000, 300);

    public final String display, assetDirectory;
    public final double height, padHeight, payloadOrigin, dryStage1, payloadMass, thrust1, isp1;
    public final int fuelMb, oxygenMb;
    public final long batteryEu;

    HvVehicle(String display, String directory, double height, double padHeight, double payloadOrigin,
              int fuel, int oxygen, long battery, double dry, double payload, double thrust, double isp) {
        this.display=display; assetDirectory=directory; this.height=height; this.padHeight=padHeight;
        this.payloadOrigin=payloadOrigin; fuelMb=fuel; oxygenMb=oxygen; batteryEu=battery;
        dryStage1=dry; payloadMass=payload; thrust1=thrust; isp1=isp;
    }
    public double propellantMass() { return fuelMb*.8+oxygenMb*1.14; }
    public double firstStagePropellant() {
        return switch (this) {
            case P01 -> propellantMass();
            case L10 -> 30_000;
            case C20 -> 120_000;
            case H40 -> 396_000;
        };
    }
    public double secondStagePropellant() { return this==P01?0:propellantMass()-firstStagePropellant(); }
    public double secondStageDryMass() {
        return switch (this) { case P01 -> 0; case L10 -> 750; case C20 -> 3000; case H40 -> 8700; };
    }
    public double launchMass() { return dryStage1+payloadMass+secondStageDryMass()+propellantMass(); }
    public boolean orbitalDelivery() { return this == C20 || this == H40; }
    public int foundationWidth() { return switch (this) { case P01 -> 9; case L10 -> 17; case C20 -> 29; case H40 -> 41; }; }
    public int foundationDepth() { return this == C20 ? 25 : this == H40 ? 37 : foundationWidth(); }
    public int foundationHeight() { return (int) Math.floor(padHeight); }
    public double upperEngineHeight() { return switch (this) { case P01 -> 0; case L10 -> 19.22; case C20 -> 25.22; case H40 -> 39.25; }; }
    public String partPrefix() { return name().toLowerCase(java.util.Locale.ROOT) + "_"; }
    public static HvVehicle parse(String id) {
        return switch (id.toLowerCase(java.util.Locale.ROOT)) {
            case "p01", "p-01" -> P01;
            case "l10", "l-10" -> L10;
            case "c20", "c-20" -> C20;
            case "h40", "h-40" -> H40;
            default -> throw new IllegalArgumentException("Unknown HV vehicle: " + id);
        };
    }
}
