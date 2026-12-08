package cn.minerealms.ImmersiveAstra.core.celestial;

import java.util.Objects;
import java.util.UUID;

/** Tick-driven TT clock. It never reads wall time or Minecraft dayTime. */
public final class UniverseClock {
    public record Snapshot(UUID id, long revision, long ticks, double offsetSeconds, boolean paused) {
        public Snapshot {
            Objects.requireNonNull(id);
            if (revision < 1 || ticks < 0 || !Double.isFinite(offsetSeconds)
                    || !Double.isFinite(offsetSeconds + ticks / 20.0))
                throw new IllegalArgumentException("Invalid universe clock snapshot");
        }
        public double seconds() { return offsetSeconds + ticks / 20.0; }
    }

    private final UUID id;
    private long revision;
    private long ticks;
    private double offsetSeconds;
    private boolean paused;

    public UniverseClock() { this(new Snapshot(UUID.randomUUID(), 1, 0, 0, false)); }
    public UniverseClock(Snapshot saved) {
        id = saved.id(); revision = saved.revision(); ticks = saved.ticks();
        offsetSeconds = saved.offsetSeconds(); paused = saved.paused();
    }
    public Snapshot snapshot() { return new Snapshot(id, revision, ticks, offsetSeconds, paused); }
    public double seconds() { return offsetSeconds + ticks / 20.0; }
    public void advanceTick() {
        if (!paused) ticks = Math.incrementExact(ticks);
    }
    public void setSeconds(double seconds) {
        if (!Double.isFinite(seconds)) throw new IllegalArgumentException("Non-finite universe time");
        long nextRevision = Math.incrementExact(revision);
        offsetSeconds = seconds; ticks = 0; revision = nextRevision;
    }
    public void pause(boolean value) {
        if (value == paused) return;
        revision = Math.incrementExact(revision); paused = value;
    }
}
