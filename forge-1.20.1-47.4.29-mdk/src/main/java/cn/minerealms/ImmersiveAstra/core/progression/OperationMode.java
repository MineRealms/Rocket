package cn.minerealms.ImmersiveAstra.core.progression;

/** Explicit ground/orbital status for aerospace vehicles. */
public enum OperationMode {
    SUBORBITAL("suborbital flight, never stable orbit", true),
    ORBITAL_LAUNCH("orbit reached from a surface launch site", true),
    ORBITAL_ASSEMBLY("assembled in orbit, not surface-launched", false);

    private final String description;
    private final boolean surfaceLaunch;

    OperationMode(String description, boolean surfaceLaunch) {
        this.description = description;
        this.surfaceLaunch = surfaceLaunch;
    }

    public String description() { return description; }

    public boolean surfaceLaunch() { return surfaceLaunch; }
}
