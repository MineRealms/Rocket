package cn.minerealms.ImmersiveAstra.hv;

/** Exercise the same C-20 trajectory with a receipt and with a rejected full return. */
public final class StationServiceAssertions {
    private StationServiceAssertions() {}

    public static void verify() {
        double[] payloads = {HvCargo.payload(1, 0, 0), HvCargo.payload(5, 0, 0),
                HvCargo.payload(4, HvCargo.SUPPLY_FUEL, HvCargo.SUPPLY_LOX)};
        for (double payload : payloads) {
            var ship = new HvFlightComputer(HvVehicle.C20);
            ship.loadPayload(payload);
            if (!ship.begin()) throw new AssertionError("Service launch");
            ship.step(.05);
            ship.hold();
            ship = HvFlightComputer.restore(ship.snapshot());
            if (!ship.begin() || ship.snapshot().payloadMass() != payload)
                throw new AssertionError("Interrupted countdown lost its packed payload");
            for (int i = 0; i < 18_000 && !ship.terminal() && !ship.verifiedOrbit(); i++) ship.step(.05);
            if (!ship.verifiedOrbit() || !ship.verifiedFlight()) throw new AssertionError("Missing orbital service window");
            for (boolean signed : new boolean[]{true, false}) {
                var returning = HvFlightComputer.restore(ship.snapshot());
                if (signed) returning.unloadPayload(HvCargo.BUS_MASS);
                if (!returning.returnFromOrbit()) throw new AssertionError("No service return");
                for (int i = 0; i < 48_100 && !returning.terminal(); i++) {
                    returning.step(.05);
                    if (i == 500) returning = HvFlightComputer.restore(returning.snapshot());
                }
                if (returning.phase() != HvFlightComputer.Phase.LANDED
                        || returning.snapshot().payloadMass() != (signed ? HvCargo.BUS_MASS : payload))
                    throw new AssertionError("Service receipt/rejection lost cargo or vehicle: " + returning.snapshot());
            }
        }
    }
}
