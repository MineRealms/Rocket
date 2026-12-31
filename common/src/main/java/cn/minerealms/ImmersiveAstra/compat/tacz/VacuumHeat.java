package cn.minerealms.ImmersiveAstra.compat.tacz;

/** Barrel heat without air to carry it away, in tenths of a percent. Time is world ticks, not the advertised fire rate. */
public record VacuumHeat(int value, long tick, boolean locked) {
    public static final int LIMIT = 1000, WARN = 750, RELEASE = 400;
    private static final int PER_SHOT = 40, LOSS = 5;

    public VacuumHeat at(long now) {
        long dt = Math.min(LIMIT / LOSS, Math.max(0, now - tick));
        int heat = Math.max(0, Math.min(LIMIT, value) - (int) dt * LOSS);
        return new VacuumHeat(heat, now, locked && heat > RELEASE);
    }

    public VacuumHeat fired(long now) {
        var state = at(now);
        if (state.locked) return state;
        int next = Math.min(LIMIT, state.value + PER_SHOT);
        return new VacuumHeat(next, now, next >= LIMIT);
    }

    public int seconds() {
        return locked ? (value - RELEASE + 20 * LOSS - 1) / (20 * LOSS) : 0;
    }
}
