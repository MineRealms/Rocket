package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.UUID;

/** Server-independent checks using the same StationIndex and station NBT as the game. */
public final class StationAssertions {
    private static void check(boolean result,String label) {
        if (!result) throw new AssertionError(label);
    }

    public static void main(String[] args) {
        CabinOrderAssertions.verify();
        cn.minerealms.ImmersiveAstra.hv.TankerAssertions.verify();
        var berths = new StationBerths();
        var firstStation = UUID.randomUUID();
        var otherStation = UUID.randomUUID();
        var shipOne = UUID.randomUUID();
        var shipTwo = UUID.randomUUID();
        var shipThree = UUID.randomUUID();
        var p1 = StationBerths.Port.P1;
        var p2 = StationBerths.Port.P2;
        var f1 = StationBerths.Port.F1;
        check(berths.reserve(firstStation, shipOne, p1) == p1, "berth ledger invariant");
        check(berths.reserve(firstStation, shipTwo, p1) == null, "berth ledger invariant");
        check(berths.reserve(firstStation, shipTwo, p1, p2) == p2, "berth ledger invariant");
        check(berths.reserve(firstStation, shipOne, f1) == null, "berth ledger invariant");
        check(berths.reserve(otherStation, shipOne, p1) == p1, "berth ledger invariant");
        check(berths.reserve(firstStation, shipThree, f1) == f1, "berth ledger invariant");
        berths.moor(firstStation, shipOne);
        berths = StationBerths.load(berths.save(new CompoundTag(),null),null);
        check(berths.claim(firstStation, p1).moored(), "berth ledger invariant");
        check(!berths.claim(firstStation, p2).moored(), "berth ledger invariant");
        check(berths.reserve(firstStation, UUID.randomUUID(), p1, p2) == null, "berth ledger invariant");
        berths.release(firstStation, shipOne);
        check(berths.claim(firstStation, p1) == null, "berth ledger invariant");
        check(berths.claim(otherStation, p1).ship().equals(shipOne), "berth ledger invariant");
        var flight = new cn.minerealms.ImmersiveAstra.hv.HvFlightComputer(cn.minerealms.ImmersiveAstra.hv.HvVehicle.C20);
        check(!berths.transferFuel(firstStation, shipThree, null), "Tanker transfer and receipt");
        check(!berths.transferFuel(firstStation, shipOne, null), "Tanker transfer and receipt");
        berths.moor(firstStation, shipThree);
        check(berths.transferFuel(firstStation, shipThree, null), "Tanker transfer and receipt");
        check(berths.transferFuel(firstStation, shipThree, null), "Tanker transfer and receipt");
        check(berths.tankerStock(firstStation) == 1 && berths.tankerStock(otherStation) == 0, "Tanker transfer and receipt");
        check(!berths.transferFuel(firstStation, shipTwo, flight), "Tanker transfer and receipt");
        berths.moor(firstStation, shipTwo);
        check(!berths.transferFuel(firstStation, shipTwo, flight), "Tanker transfer and receipt");
        check(berths.tankerStock(firstStation) == 1, "Tanker transfer and receipt");
        berths = StationBerths.load(berths.save(new CompoundTag(), null), null);
        check(berths.transferFuel(firstStation, shipThree, null), "Tanker transfer and receipt");
        check(berths.tankerStock(firstStation) == 1, "Tanker transfer and receipt");
        var p3 = StationBerths.Port.P3;
        var lastPort = UUID.randomUUID();
        check(berths.reserve(lastPort, shipOne, p3) == p3, "P3 or FTB membership");
        check(berths.reserve(lastPort, shipTwo, p3) == null, "P3 or FTB membership");
        check(berths.reserve(lastPort, shipThree, p3) == null, "P3 or FTB membership");
        check(!berths.moored(lastPort, shipOne, p3), "P3 or FTB membership");
        berths.moor(lastPort, shipOne);
        berths.release(lastPort, shipTwo);
        check(berths.moored(lastPort, shipOne, p3), "P3 or FTB membership");
        check(berths.blocksTransfer(lastPort), "P3 or FTB membership");
        berths.release(lastPort, shipOne);
        check(berths.reserve(lastPort, shipThree, p3) == p3, "P3 or FTB membership");
        var roster = new java.util.HashSet<UUID>();
        roster.add(shipOne);
        check(StationParty.inRoster(roster, shipOne), "P3 or FTB membership");
        roster.remove(shipOne);
        check(!StationParty.inRoster(roster, shipOne), "P3 or FTB membership");
        check(!StationParty.inRoster(null, shipOne), "P3 or FTB membership");
        var index = new StationIndex();
        var a = UUID.randomUUID();
        var b = UUID.randomUUID();
        var first = StationIndex.anchor(0);
        var second = StationIndex.anchor(1);
        var other = StationIndex.anchor(2);
        for (String forbidden : new String[]{"alfheim", "pollution:alfheim", "pollution:alfheim_orbit", "custom:alfheim/orbit"}) {
            check(!index.claim(a, first, forbidden) && index.count(a) == 0 && index.local(first) == null,
                    "Alfheim cannot claim a station by " + forbidden);
        }
        var oldAlfheim = new CompoundTag();
        oldAlfheim.putString("Body", "pollution:alfheim");
        oldAlfheim.putString("Destination", "mars");
        oldAlfheim.putInt("JourneySeconds", 145);
        var recoveredOrbit = new StationOrbit();
        recoveredOrbit.load(oldAlfheim);
        check(recoveredOrbit.body.equals("earth") && !recoveredOrbit.moving() && recoveredOrbit.journey == 0,
                "refuse an imported Alfheim orbit without losing the station");
        check(index.claim(a,first,"mars"),"initial claim in a logical Mars orbit");
        check(!index.claim(b,first),"occupied");
        check(!index.claim(b,first.south(32)),"adjacent S-0 must not overlap the industrial spine");
        check(index.claim(a,second) && index.claim(b,other,"example:binary/mars"),"independent homes");
        var s = index.local(first);
        check(s != index.local(second) && second.equals(index.destination(a)),"select newest station");
        int x = first.getX(), z = first.getZ();
        check(index.protectedSite(x,z+32) == s,"protect room for extensions");
        check(index.protectedSite(x-1024,z-1024) == s,"closed near corner");
        check(index.protectedSite(x+1023,z+1023) == s,"last legal far corner");
        check(index.protectedSite(x-1025,z) == null && index.protectedSite(x+1024,z) == null,
                "exclude the first block at either edge");
        check(!index.select(b,s),"no access by default");
        s.roles.put(b,EnumSet.of(StationAccess.Role.CREW));
        check(index.select(b,s) && first.equals(index.destination(b)),"visit");
        var secondStation = index.local(second);
        secondStation.roles.put(b,EnumSet.of(StationAccess.Role.CREW));
        s.roles.get(b).add(StationAccess.Role.CARGO);
        s.roles.get(b).remove(StationAccess.Role.CREW);
        check(!s.dock(b) && s.canAccessCargo(b) && secondStation.dock(b), "only the selected grant was revoked");
        check(other.equals(index.destination(b)), "revoked visit falls back to the home station");
        s.roles.get(b).add(StationAccess.Role.CREW);
        check(index.select(b,s), "independent grant remains valid");
        var guest = UUID.randomUUID();
        s.roles.put(guest,EnumSet.of(StationAccess.Role.CARGO));
        check(s.visit(guest) && s.canAccessCargo(guest) && !s.dock(guest)
                && !s.granted(guest,StationAccess.Role.ENGINEER),"cargo permission is independent of other grants");
        s.team = UUID.randomUUID();
        s.teamOwned = true;
        check(!s.owns(a) && s.dock(b) && s.canAccessCargo(guest),"unverified team freezes management only");
        s.team = null;
        s.teamOwned = false;
        s.name = "天宫 二号";
        s.specialization = "industry";
        s.deck = 2;
        check(s.risk.untilCheck == StationRisk.FIRST_CHECK && StationRisk.precisionReady(s.risk), "old-style station has a clean risk clock");
        s.risk.untilCheck = 2;
        check(!s.risk.tickClock(true) && !s.risk.tickClock(false) && s.risk.untilCheck == 1,
                "vacant station freezes the remaining inspection ticks");
        s.risk.part = new StationRisk.Part(new BlockPos(-3, 2, 3), "immersiveastra:hv_photovoltaic_panel",
                Direction.UP, StationRisk.Material.ARRAY);
        s.risk.order = 7;
        s.risk.drift = 300;
        s.risk.droneTicks = 530;
        s.risk.parts[1] = 3;
        index = StationIndex.load(index.save(new CompoundTag(),null),null);
        s = index.byId(s.id);
        check(s.risk.hasFault() && s.risk.part.face() == Direction.UP && s.risk.droneTicks == 530
                && s.risk.parts[1] == 3 && !StationRisk.precisionReady(s.risk), "durable repair, inventory and attitude state");
        check(index.local(other).risk.untilCheck == StationRisk.FIRST_CHECK && index.local(other).risk.sequence == 0,
                "neighboring station stays independent in the shared host dimension");
        check(s.risk.tickClock(true) && s.risk.sequence == 1 && s.risk.untilCheck == StationRisk.CHECK_INTERVAL,
                "resume the persisted occupied-time clock with one draw");
        s.risk.finish();
        check(s.risk.lastRepair == 7 && !s.risk.hasFault() && s.risk.drift == 300
                && !s.risk.tickClock(false) && s.risk.cooldown == StationRisk.REPAIR_COOLDOWN,
                "closing the work order preserves its independent attitude and freezes the repair cooldown");
        check(s.name.equals("天宫 二号") && s.specialization.equals("industry") && s.deck == 2,"persistent ID and data");
        check(first.equals(index.destination(b)) && second.equals(index.destination(a)),"persistent routes");
        check(s.orbit.body.equals("mars") && s.orbit.destination.equals("mars") && s.openPassages,
                "logical orbit and passage layout survive a restart");
        check(index.protectedSite(first.getX(),first.getZ()) == s
                        && index.protectedSite(other.getX(),other.getZ()).orbit.body.equals("example:binary/mars"),
                "each protected area retains its own logical orbit");
        var plan = StationPlan.DECKS.getFirst();
        for (int throatZ = StationLayout.PHASED.serviceLength - 1; throatZ <= StationLayout.PHASED.nodeZ - 2; throatZ++) {
            var passage = new BlockPos(2,1,throatZ);
            check(plan.rooms().contains(passage) && plan.walls().get(passage.above()) == 'R', "straight 1x1 service passage");
        }
        check(StationPlan.DECKS.stream().noneMatch(deck -> deck.walls().containsValue('J'))
                && StationPlan.LEGACY_DECKS.getFirst().walls().containsValue('J'), "new decks omit ladders and legacy decks retain their plan");
        s.roles.clear();
        check(other.equals(index.destination(b)),"revocation reverts to home");
        var moved = StationIndex.anchor(3);
        index.move(s,moved);
        check(index.byId(s.id) == s && index.local(first) == null && index.protectedSite(moved.getX(),moved.getZ()) == s,"move");
        index.transfer(s,b);
        check(s.owns(b) && !s.owns(a) && index.count(a)==1 && index.count(b)==2,"transfer");
        check(index.retiredCore(s.id,"immersiveastra:mars")==null,"live station counted as retired");
        index.retire(s);
        check(index.byId(s.id)==null && index.protectedSite(moved.getX(),moved.getZ())==null && index.claim(a,moved),"reclaim");
        var persisted = index.save(new CompoundTag(),null);
        var recovered = StationIndex.load(persisted,null);
        check(s.core().equals(recovered.retiredCore(s.id,"immersiveastra:mars"))
                        && recovered.retiredCore(s.id,"immersiveastra:venus")==null
                        && recovered.retiredCore(UUID.randomUUID(),"immersiveastra:mars")==null,
                "retirement evidence survives slot reuse and rejects unknown stations");
        persisted.remove("RetiredStations");
        var legacyIndex = StationIndex.load(persisted,null);
        check(legacyIndex.retiredCore(s.id,"immersiveastra:mars")==null && legacyIndex.local(moved)!=null,
                "old station index does not invent lost station retirements");
        for (int i=4;i<18;i++) check(index.claim(a,StationIndex.anchor(i)),"capacity");
        check(!index.claim(a,StationIndex.anchor(18)),"limit");
        var legacy = new CompoundTag();
        var rows = new ListTag();
        var row = new CompoundTag();
        var old = new BlockPos(16,144,16);
        row.putUUID("Owner",a);
        row.putLong("Center",old.asLong());
        rows.add(row);
        legacy.put("Stations",rows);
        var grants = new ListTag();
        var crew = new CompoundTag();
        crew.putUUID("Player",b);
        crew.putBoolean("CREW",true);
        grants.add(crew);
        row.put("Grants",grants);
        var visits = new ListTag();
        var route = new CompoundTag();
        route.putUUID("Pilot",b);
        route.putUUID("Target",a);
        visits.add(route);
        legacy.put("Routes",visits);
        index = StationIndex.load(legacy,null);
        var id = UUID.nameUUIDFromBytes((a + "/" + old.asLong()).getBytes(StandardCharsets.UTF_8));
        check(index.byId(id) == index.local(old) && old.equals(index.owned(a)),"legacy freight identity");
        check(old.equals(index.destination(b)),"legacy owner-based visit converted");
        check(index.claim(a,other) && old.equals(index.destination(b)),"visit stays on original site");
        var oldSite = index.byId(id);
        oldSite.sealed = true;
        index.invalidate(oldSite);
        index = StationIndex.load(index.save(new CompoundTag(),null),null);
        check(index.byId(id).sealed && index.destination(b) == null && other.equals(index.owned(a)),
                "sealed visit denied and alternate home retained");
        System.out.println("Station claims, routing, revocation, lifecycle and legacy save checks passed");
    }
}
