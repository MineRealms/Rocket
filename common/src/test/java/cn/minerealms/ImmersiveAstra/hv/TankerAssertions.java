package cn.minerealms.ImmersiveAstra.hv;

import net.minecraft.nbt.CompoundTag;

import java.util.UUID;

public final class TankerAssertions {
    private static void check(boolean result, String message) {
        if (!result) throw new AssertionError(message);
    }

    public static void main(String[] args) { verify(); }

    public static void verify() {
        var station = UUID.randomUUID();
        var other = UUID.randomUUID();
        var tanker = UUID.randomUUID();
        var crew = UUID.randomUUID();
        var depot = new TankerDepot();
        depot.load(new CompoundTag());
        var flight = new HvFlightComputer(HvVehicle.C20);
        check(!depot.refuel(station, crew, flight), "empty depot");
        check(depot.accept(station, tanker) && depot.accept(station, tanker), "delivery replay");
        check(!depot.accept(other, tanker) && depot.available(station) == 1, "no cross-station replay");
        check(!depot.refuel(station, crew, flight) && depot.available(station) == 1, "refuse on pad");
        check(flight.begin(), "begin flight");
        for (int i = 0; i < 18_000 && flight.phase() != HvFlightComputer.Phase.ORBIT; i++) flight.step(.05);
        check(flight.verifiedOrbit(), "verified orbit");
        var before = flight.snapshot();
        check(!depot.refuel(other, crew, flight), "other station empty");
        check(depot.refuel(station, crew, flight), "refuel in orbit");
        check(Math.abs(flight.totalMass() - HvFlightComputer.restore(before).totalMass() - TankerDepot.MASS) < .001,
                "paired propellant mass");
        check(!depot.refuel(station, crew, flight) && depot.available(station) == 0, "only one refill");
        var saved = new CompoundTag();
        depot.save(saved);
        var restored = new TankerDepot();
        restored.load(saved);
        check(restored.delivered(station, tanker) && !restored.delivered(other, tanker)
                && !restored.delivered(station, crew), "refund checks the original station and hull even after stock is spent");
        check(!depot.delivered(station, UUID.randomUUID()), "an unreceived batch stays refundable");
        check(restored.accept(station, tanker) && restored.available(station) == 0, "delivery after restart");
        var oldShip = HvFlightComputer.restore(before);
        check(!restored.replayRefill(other, crew, oldShip) && !restored.replayRefill(station, tanker, oldShip)
                && oldShip.snapshot().equals(before), "no unsigned or cross-station refill on return");
        check(restored.replayRefill(station, crew, oldShip) && oldShip.snapshot().equals(flight.snapshot())
                && !restored.replayRefill(station, crew, oldShip) && restored.available(station) == 0,
                "replay a signed refill once after reload and revocation without a second debit");
        check(oldShip.returnFromOrbit() && !restored.replayRefill(station, crew, oldShip),
                "no refill during deorbit");
        var returned = HvFlightComputer.restore(flight.snapshot());
        check(returned.returnFromOrbit(), "deorbit");
        for (int i = 0; i < 48_100 && !returned.terminal(); i++) returned.step(.05);
        check(returned.phase() == HvFlightComputer.Phase.LANDED, "landing");
        check(HvFlightComputer.restore(returned.snapshot()).snapshot().equals(returned.snapshot()), "return snapshot");
        check(Math.abs(returned.usedPropellant() + returned.snapshot().jettisonedPropellant()
                - HvVehicle.C20.propellantMass() - TankerDepot.MASS) < .001, "propellant conservation");
        for (int i = 0; i < 200; i++) check(restored.accept(station, UUID.randomUUID()), "fill depot");
        check(!restored.accept(station, UUID.randomUUID()) && restored.available(station) == 200, "depot full");
        System.out.println("C-20 tanker assertions passed");
    }
}
