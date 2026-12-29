package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.core.station.StationRegions;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
public final class StationLifecycleAssertions {
    static StationData read(StationData d) {
        return StationData.load(d.save(new CompoundTag()));
    }
    public static void main(String... args) {
        CabinOrderAssertions.verify();
        if (!StationLifecycleAssertions.class.desiredAssertionStatus()) throw new AssertionError("enable assertions with -ea");
        for (int i = 0; i < StationRegions.MAX_STATIONS; i++) {
            var region = StationRegions.at(i);
            assert region.x() == 36864 * (i % 128 + 1);
            assert region.z() == 36864 * (i / 128 + 1);
            assert StationRegions.legacySlotAt(region.x() + 16383, region.z()) == i;
            for (double dx : new double[]{-1024,0,1023.99})
                for (double dz : new double[]{-1024,0,1023.99})
                    assert StationRegions.slotAt(region.x()+dx,region.z()+dz) == i;
            for (int edge : new int[]{-1025,1024}) {
                assert StationRegions.slotAt(region.x()+edge,region.z()) == -1;
                assert StationRegions.slotAt(region.x(),region.z()+edge) == -1;
            }
        }
        var berths = new StationBerths();
        var firstStation = UUID.randomUUID();
        var otherStation = UUID.randomUUID();
        var shipOne = UUID.randomUUID();
        var shipTwo = UUID.randomUUID();
        var shipThree = UUID.randomUUID();
        var p1 = StationBerths.Port.P1;
        var p2 = StationBerths.Port.P2;
        var f1 = StationBerths.Port.F1;
        assert berths.reserve(firstStation, shipOne, p1) == p1;
        assert berths.reserve(firstStation, shipTwo, p1) == null;
        assert berths.reserve(firstStation, shipTwo, p1, p2) == p2;
        assert berths.reserve(firstStation, shipOne, f1) == null;
        assert berths.reserve(otherStation, shipOne, p1) == p1;
        assert berths.reserve(firstStation, shipThree, f1) == f1;
        berths.moor(firstStation, shipOne);
        berths = StationBerths.load(berths.save(new CompoundTag()));
        assert berths.claim(firstStation, p1).moored();
        assert !berths.claim(firstStation, p2).moored();
        assert berths.reserve(firstStation, UUID.randomUUID(), p1, p2) == null;
        berths.release(firstStation, shipOne);
        assert berths.claim(firstStation, p1) == null;
        assert berths.claim(otherStation, p1).ship().equals(shipOne);
        var flight = new cn.minerealms.ImmersiveAstra.hv.HvFlightComputer(cn.minerealms.ImmersiveAstra.hv.HvVehicle.C20);
        assert (!berths.transferFuel(firstStation, shipThree, null));
        assert (!berths.transferFuel(firstStation, shipOne, null));
        berths.moor(firstStation, shipThree);
        assert (berths.transferFuel(firstStation, shipThree, null));
        assert (berths.transferFuel(firstStation, shipThree, null));
        assert (berths.tankerStock(firstStation) == 1 && berths.tankerStock(otherStation) == 0);
        assert (!berths.transferFuel(firstStation, shipTwo, flight));
        berths.moor(firstStation, shipTwo);
        assert (!berths.transferFuel(firstStation, shipTwo, flight));
        assert (berths.tankerStock(firstStation) == 1);
        berths = StationBerths.load(berths.save(new CompoundTag()));
        assert (berths.transferFuel(firstStation, shipThree, null));
        assert (berths.tankerStock(firstStation) == 1);
        var p3 = StationBerths.Port.P3;
        var lastPort = UUID.randomUUID();
        assert (berths.reserve(lastPort, shipOne, p3) == p3);
        assert (berths.reserve(lastPort, shipTwo, p3) == null);
        assert (berths.reserve(lastPort, shipThree, p3) == null);
        assert (!berths.moored(lastPort, shipOne, p3));
        berths.moor(lastPort, shipOne);
        berths.release(lastPort, shipTwo);
        assert (berths.moored(lastPort, shipOne, p3));
        assert (berths.blocksTransfer(lastPort));
        berths.release(lastPort, shipOne);
        assert (berths.reserve(lastPort, shipThree, p3) == p3);
        var roster = new java.util.HashSet<UUID>();
        roster.add(shipOne);
        assert (StationParty.inRoster(roster, shipOne));
        roster.remove(shipOne);
        assert (!StationParty.inRoster(roster, shipOne));
        assert (!StationParty.inRoster(null, shipOne));
        var area = new StationRegions.Area(0,0);
        assert area.containsBox(-1024,-1024,1024,1024);
        assert !area.containsBox(-1024,-1024,1024.01,1024);
        assert !area.containsBox(-1024.01,-1024,1024,1024);
        assert area.hasClearance(new StationRegions.Area(10240,0));
        assert !area.hasClearance(new StationRegions.Area(10239,0));
        assert area.hasClearance(new StationRegions.Area(7841,7841));
        assert !area.hasClearance(new StationRegions.Area(7840,7840));
        assert area.dampAxis(2,1015,1016,true) == 1;
        assert area.dampAxis(-2,1015,1016,true) == -2;
        var d = new StationData();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        for (String forbidden : new String[]{"alfheim", "pollution:alfheim", "pollution:alfheim_orbit", "custom:alfheim/orbit"}) {
            try {
                d.reserve(a, "Forbidden station", forbidden);
                throw new AssertionError("Station allocated over " + forbidden);
            } catch (IllegalArgumentException expected) {
                assert d.count(a, false) == 0;
            }
        }
        var x = d.reserve(a,"天宫 一号","earth");
        var y = d.reserve(b,"天宫 一号","example:binary/mars");
        x.status = y.status = StationData.Status.READY;
        var oldAlfheim = x.save();
        oldAlfheim.putString("Body", "pollution:alfheim");
        oldAlfheim.putString("Destination", "pollution:alfheim_orbit");
        oldAlfheim.putString("Travel", StationData.Travel.APPROACH.name());
        var restored = StationData.Station.load(oldAlfheim);
        assert restored.orbiting("earth") && restored.destination.equals("earth");
        x.specialization = "cargo";
        assert !x.label().equals(y.label());
        assert d.setRole(x,a,b,StationData.Role.CREW,true);
        assert d.select(b,x);
        assert d.setRole(y,b,a,StationData.Role.CARGO,true);
        assert d.setRole(x,a,b,StationData.Role.CARGO,true);
        assert d.setRole(x,a,b,StationData.Role.CREW,false);
        assert !x.canDock(b) && x.canAccessCargo(b) && y.canAccessCargo(a);
        assert d.selected(b) == null;
        assert d.setRole(x,a,b,StationData.Role.CREW,true);
        UUID visitor = UUID.randomUUID(), engineer = UUID.randomUUID(), cargo = UUID.randomUUID();
        assert d.setRole(x,a,visitor,StationData.Role.VISITOR,true);
        assert d.setRole(x,a,engineer,StationData.Role.ENGINEER,true);
        assert d.setRole(x,a,cargo,StationData.Role.CARGO,true);
        assert x.accessible(visitor) && !x.canDock(visitor) && !x.canBuild(visitor) && !x.canAccessCargo(visitor);
        assert x.canBuild(engineer) && !x.canDock(engineer) && !x.canAccessCargo(engineer);
        assert x.canAccessCargo(cargo) && !x.canDock(cargo) && !x.canBuild(cargo);
        var teamRow = x.save();
        teamRow.putUUID("SharedParty", UUID.randomUUID());
        teamRow.putBoolean("TeamOwned", true);
        var unverified = StationData.Station.load(teamRow);
        assert !unverified.owns(a) && unverified.accessible(visitor) && unverified.canDock(b);
        assert !y.accessible(visitor) && !y.canBuild(engineer) && !y.canAccessCargo(cargo);
        // Ground launch selection is Earth-only. A Mars station is still a valid ferry stop.
        var mars = d.reserve(a,"火星中继","mars");
        mars.status = StationData.Status.READY;
        assert mars.canDock(a) && !d.select(a,mars);
        for (int i=0;i<14;i++) d.reserve(a,"station"+i);
        var e = d.reserveElevator(a,BlockPos.ZERO);
        assert d.count(a,false)==16 && d.count(a,true)==1;
        assert !d.hasRoom(a,false) && d.hasRoom(a,true);
        try { d.reserve(a,"extra"); throw new AssertionError(); } catch(IllegalArgumentException ok){}
        x.risk.untilCheck = 2;
        assert !x.risk.tickClock(true) && !x.risk.tickClock(false);
        assert x.risk.untilCheck == 1 && x.risk.sequence == 0 && x.risk.occupiedTicks == 1;
        x.risk.part = new StationRisk.Part(new BlockPos(0, 2, 3), "immersiveastra:s0_window",
                Direction.WEST, StationRisk.Material.HULL);
        x.risk.order = 9;
        x.risk.drift = 500;
        x.risk.droneTicks = 369;
        x.risk.parts[0] = 7;
        var z = read(d);
        var reloadedRisk = z.station(x.id).risk;
        assert reloadedRisk.hasFault() && reloadedRisk.part.equals(x.risk.part) && reloadedRisk.droneTicks == 369;
        assert reloadedRisk.parts[0] == 7 && reloadedRisk.drift == 500 && !StationRisk.precisionReady(reloadedRisk);
        assert z.station(y.id).risk.untilCheck == StationRisk.FIRST_CHECK && z.station(y.id).risk.sequence == 0;
        assert reloadedRisk.tickClock(true) && reloadedRisk.sequence == 1 && reloadedRisk.untilCheck == StationRisk.CHECK_INTERVAL;
        reloadedRisk.finish();
        assert !reloadedRisk.hasFault() && reloadedRisk.lastRepair == 9 && reloadedRisk.cooldown == StationRisk.REPAIR_COOLDOWN;
        assert reloadedRisk.drift == 500 && !reloadedRisk.tickClock(false) && reloadedRisk.cooldown == StationRisk.REPAIR_COOLDOWN;
        var u = z.station(x.id);
        assert u.orbiting("earth") && z.station(mars.id).orbiting("mars");
        assert z.station(y.id).orbiting("example:binary/mars");
        assert z.at(x.anchor().getX(),x.anchor().getZ()) == u;
        assert z.at(y.anchor().getX(),y.anchor().getZ()) == z.station(y.id);
        assert !u.contains(y.anchor().getX(),y.anchor().getZ());
        assert u.label().equals(x.label()) && u.specialization.equals("cargo") && z.selected(b).equals(u.id);
        assert z.takeSelection(b).equals(u.id) && z.takeSelection(b)==null;
        z.close(u,false,false);
        assert u.archived && !u.accessible(a) && !u.canDock(b) && !z.hasRoom(a,false);
        assert z.restore(u) && u.canDock(b);
        z.close(u,true,false);
        assert z.hasRoom(a,false) && u.retired && !u.canDock(a);
        var v = z.reserve(a,"new");
        assert !z.restore(u);
        z.close(v,true,true);
        assert z.station(v.id)==null && z.restore(u);
        z.transfer(u,b);
        assert u.owner.equals(b) && !u.accessible(a) && z.count(a,false)==15 && u.roles(b).isEmpty();
        z.close(z.station(e.id),true,false);
        var q = read(z);
        assert q.count(a,true)==0 && q.elevatorAt(BlockPos.ZERO)==null;
        assert q.restore(q.station(e.id)) && q.elevatorAt(BlockPos.ZERO).id.equals(e.id);
        var m = q.reserve(a,"recycled");
        assert m.slot==v.slot && !m.id.equals(v.id);
        assert q.station(x.id).owner.equals(b);
        StationTrimAssertions.verify();
        System.out.println("FORGE LIFECYCLE TEST PASS");
    }
}
