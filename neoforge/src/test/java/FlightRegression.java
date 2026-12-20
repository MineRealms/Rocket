import cn.minerealms.ImmersiveAstra.hv.*;

/** No Minecraft bootstrap required. Exercise snapshot restore at both dimension boundaries. */
public final class FlightRegression {
    public static void main(String[] args) {
        L10FlightAssertions.verify();
        for (var vehicle : HvVehicle.values()) {
            for (var profile : HvPropulsion.values()) {
                if (!profile.supports(vehicle)) continue;
                var flight = new HvFlightComputer(vehicle, profile);
                if (!flight.begin()) throw new AssertionError();
                int crossings = 0;
                for (int i = 0; i < 240000 && !flight.terminal(); i++) {
                    if (vehicle.orbitalDelivery() && flight.verifiedOrbit()) flight.returnFromOrbit();
                    flight.step(.05);
                    if ((flight.altitude() >= 100000) != (crossings % 2 == 1)) {
                        crossings++;
                        flight = HvFlightComputer.restore(flight.snapshot());
                    }
                }
                if (crossings != 2 || !flight.verifiedFlight() || flight.phase() != HvFlightComputer.Phase.LANDED
                        || flight.verifiedOrbit() != (vehicle != HvVehicle.P01)
                        || flight.energyUsed() > vehicle.batteryEu) throw new AssertionError(flight.snapshot());
                System.out.println(vehicle + " " + profile + " landed in " + Math.round(flight.snapshot().elapsed()) + " s");
            }
        }
    }
}
