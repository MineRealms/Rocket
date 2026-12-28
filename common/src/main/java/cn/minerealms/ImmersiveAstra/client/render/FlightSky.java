package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;

/** Visual state that survives a validated Earth crossing without keeping either world or vehicle alive. */
final class FlightSky {
    private record Clock(long day, long tick, boolean running, DimensionType type, float rain) {
        long now() { return running ? day + (ticks - tick) : day; }
    }
    private static long ticks;
    private static Clock retained;
    private static Clock pending;
    private static long returnTick;
    private static ResourceKey<Level> destination;
    private static double sourceHeight;
    private static double elevatorHeight = Double.NaN;
    private static long mountDeadline;

    private FlightSky() {}

    static void begin(ResourceKey<Level> target, double height) {
        var level = Minecraft.getInstance().level;
        pending = retained != null ? retained : new Clock(level.getDayTime(), ticks,
                level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT), level.dimensionType(), level.getRainLevel(1));
        destination = target;
        sourceHeight = height;
        elevatorHeight = EarthOrbitVisuals.ridingElevator() ? height : Double.NaN;
    }

    static void finish() {
        retained = pending;
        pending = null;
        returnTick = ticks;
        // Vanilla can send the passenger link after the initial position packet.
        mountDeadline = ticks + 40;
    }

    static void abort() {
        if (pending == null) return;
        pending = null;
        destination = null;
        elevatorHeight = Double.NaN;
    }

    static void reset() {
        pending = retained = null;
        destination = null;
        elevatorHeight = Double.NaN;
        ticks = 0;
    }

    static void tick() {
        Minecraft client = Minecraft.getInstance();
        var level = client.level;
        if (level == null || client.isPaused()) return;
        ticks++;
        if (pending != null) return;
        if (ticks >= mountDeadline || (client.player != null && client.player.getVehicle() instanceof ElevatorCabinEntity))
            elevatorHeight = Double.NaN;
        // A new ClientLevel starts with zero time. Wait for its first server time
        // before handing back the clock, with a bound for servers that omit it.
        if (retained != null && !EarthOrbitVisuals.orbit(level.dimension())
                && (level.getGameTime() > ticks - returnTick + 1 || ticks - returnTick >= 40))
            retained = null;
    }

    static double pendingHeight(ClientLevel level) {
        return pending != null && level.dimension().equals(destination) ? sourceHeight : Double.NaN;
    }

    static double elevatorHeight() {
        var level = Minecraft.getInstance().level;
        return level != null && level.dimension().equals(destination) ? elevatorHeight : Double.NaN;
    }

    private static Clock clock() { return pending != null ? pending : retained; }

    static long dayTime() {
        var level = Minecraft.getInstance().level;
        Clock clock = clock();
        return clock != null ? clock.now() : level == null ? 6000 : level.getDayTime();
    }

    static int moonPhase() {
        var level = Minecraft.getInstance().level;
        Clock clock = clock();
        return clock != null ? clock.type.moonPhase(clock.now()) : level == null ? 0 : level.getMoonPhase();
    }

    static float sunAngle(float partialTick) {
        Clock clock = clock();
        if (clock != null) return clock.type.timeOfDay(clock.now()) * Mth.TWO_PI;
        var level = Minecraft.getInstance().level;
        return level == null ? 0 : level.getSunAngle(partialTick);
    }

    static float rain(float partialTick) {
        Clock clock = clock();
        if (clock != null) return clock.rain;
        return Minecraft.getInstance().level.getRainLevel(partialTick);
    }
}
