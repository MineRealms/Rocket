package cn.minerealms.ImmersiveAstra.rocket;

import net.minecraft.nbt.CompoundTag;

/** Standalone regression for the EV launch, including reload halfway through the finite burn. */
public final class HeavyFlightAssertions {
    private static HeavyFlight run(boolean restore) {
        HeavyFlight flight = new HeavyFlight();
        flight.enter(MissionPhase.COUNTDOWN);
        for (int i = 0; i < 12000 && flight.phase != MissionPhase.LANDED; i++) {
            var previous = flight.phase;
            flight.step(false);
            if (restore && (previous != flight.phase || i == 6873)) {
                CompoundTag saved = new CompoundTag();
                flight.save(saved);
                flight = new HeavyFlight();
                flight.load(saved);
            }
            if (!flight.navigation.finiteState() || flight.power <= 0 || flight.fuel < 0)
                throw new AssertionError("Invalid heavy flight state at " + i);
            if (flight.phase == MissionPhase.ORBIT && !flight.navigation.safeOrbit())
                throw new AssertionError("Unsafe parking orbit");
            if (flight.phase == MissionPhase.SM_SEPARATION && flight.navigation.periapsis() >= 80000)
                throw new AssertionError("Retrograde burn did not reach the entry corridor");
        }
        if (!flight.verified || flight.phase != MissionPhase.LANDED || flight.dv < 120
                || flight.parts != (RocketParts.CAPSULE | RocketParts.RECOVERY))
            throw new AssertionError("Incomplete heavy return");
        return flight;
    }

    public static void main(String[] args) {
        cn.minerealms.ImmersiveAstra.hv.L10RelayAssertions.verify();
        cn.minerealms.ImmersiveAstra.rocket.S50SupplyAssertions.verify();
        cn.minerealms.ImmersiveAstra.hv.StationServiceAssertions.verify();
        var reference = run(false);
        var restored = run(true);
        if (reference.elapsed != restored.elapsed || reference.power != restored.power || reference.fuel != restored.fuel)
            throw new AssertionError("Heavy flight changed after reload");
        System.out.println("Heavy flight verified, " + reference.elapsed + " simulation steps");
    }
}
