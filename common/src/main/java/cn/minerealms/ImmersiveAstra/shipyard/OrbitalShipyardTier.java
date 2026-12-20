package cn.minerealms.ImmersiveAstra.shipyard;

import com.gregtechceu.gtceu.api.GTValues;
import java.util.List;
import java.util.Locale;

public enum OrbitalShipyardTier {
    ASSEMBLY_RACK("orbital_assembly_rack", "Orbital Assembly Rack", GTValues.EV, 15, 9, 21, Hull.PROBE),
    LAUNCH_PORT("orbital_launch_port", "Orbital Launch Port", GTValues.IV, 25, 15, 35, Hull.SHUTTLE, Hull.LANDER),
    DRY_DOCK("orbital_dry_dock", "Orbital Dry Dock", GTValues.LuV, 41, 25, 65, Hull.FREIGHTER);

    public enum Hull {
        PROBE(240, 360, 120, 1000, 4.5, 2.25, 5.0, 4.1),
        SHUTTLE(480, 600, 240, 4000, 4.6, 1.65, 6.5, 6.6),
        LANDER(480, 720, 240, 5000, 3.5, 2.65, 4.4, 3.9),
        FREIGHTER(960, 1200, 480, 12000, 4.1, 2.7, 8.0, 8.15);

        static final int STAGES = 3;
        private final int[] ticks;
        private final int fuel;

        final double halfWidth, halfHeight, aft, bow;

        Hull(int frame, int systems, int provisioning, int fuel, double halfWidth, double halfHeight, double aft, double bow) {
            this.ticks = new int[]{frame, systems, provisioning};
            this.fuel = fuel;
            this.halfWidth = halfWidth;
            this.halfHeight = halfHeight;
            this.aft = aft;
            this.bow = bow;
        }

        public String key() { return name().toLowerCase(Locale.ROOT); }
        int ticks(int stage) { return ticks[stage]; }
        int fuel() { return fuel; }
    }

    public static final int DEPARTURE_TICKS = 160;
    private final String id, displayName;
    private final int voltageTier, width, height, length;
    private final List<Hull> hulls;

    OrbitalShipyardTier(String id, String name, int voltage, int width, int height, int length, Hull... hulls) {
        this.id = id;
        this.displayName = name;
        this.voltageTier = voltage;
        this.width = width;
        this.height = height;
        this.length = length;
        this.hulls = List.of(hulls);
    }

    public String id() { return id; }
    public String displayName() { return displayName; }
    public int voltageTier() { return voltageTier; }
    public int width() { return width; }
    public int height() { return height; }
    public int length() { return length; }
    public List<Hull> hulls() { return hulls; }
    double modelScale() { return width / 15.0; }

    public double flightDistance(double progress) {
        double burn = Math.max(0, Math.min(1, (progress - .29) / .71));
        return burn * burn * 63 * modelScale();
    }

    public double flightClimb(double progress) {
        double climb = Math.max(0, flightDistance(progress) / modelScale() - 21);
        return climb * climb * .033 * modelScale();
    }

    public double flightPitch(double progress) {
        double climb = Math.max(0, flightDistance(progress) / modelScale() - 21);
        return -Math.atan(climb * .066);
    }
    int clearanceHalfWidth() { return width / 2 - 2; }

    public char symbol(int x, int y, int z) {
        int dx = Math.abs(x - width / 2);
        if (y == 0 && z == 0 && dx <= 2) return "IESCF".charAt(x - width / 2 + 2);
        if (y == 0 && z == 0 && x == width / 2 + 3) return 'F';
        boolean rail = dx == width / 2;
        boolean sill = y == 0 || y == height - 1;
        boolean rib = z == length - 1 || z % (length / 4) == 0;
        if (rail && sill || rib && (rail || sill)) return 'T';
        if (dx <= clearanceHalfWidth() && y > 0 && y < height - 1) return 'A';
        return ' ';
    }
}
