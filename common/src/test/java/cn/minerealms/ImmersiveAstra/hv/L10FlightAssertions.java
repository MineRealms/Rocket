package cn.minerealms.ImmersiveAstra.hv;

public final class L10FlightAssertions {
    private L10FlightAssertions() {}

    public static void verify() {
        for (var profile : HvPropulsion.values()) {
            if (!profile.supports(HvVehicle.L10)) continue;
            var flight = new HvFlightComputer(HvVehicle.L10, profile);
            double payload = HvVehicle.L10.payloadMass + HvCargo.L10_RELAY_MASS;
            flight.loadPayload(payload);
            if (!flight.begin()) throw new AssertionError("L-10 with a relay failed to start");
            for (int step = 0; step < 18_000 && !flight.terminal() && !flight.verifiedOrbit(); step++) {
                flight.step(.05);
                if (step == 1000) flight = HvFlightComputer.restore(flight.snapshot());
            }
            if (!flight.verifiedOrbit() || flight.snapshot().payloadMass() != payload)
                throw new AssertionError("L-10 did not carry a relay to orbit using " + profile + ": " + flight.snapshot());
            flight.unloadPayload(HvVehicle.L10.payloadMass);
            if (flight.snapshot().payloadMass() != HvVehicle.L10.payloadMass)
                throw new AssertionError("Deploying an L-10 relay did not reduce the mass");
            for (int step = 0; step < 48_100 && !flight.terminal(); step++) flight.step(.05);
            if (flight.phase() != HvFlightComputer.Phase.LANDED)
                throw new AssertionError("L-10 did not return after deploying a relay using " + profile);
        }
    }
}
