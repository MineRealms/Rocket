package cn.minerealms.ImmersiveAstra.workflow;

import net.minecraft.core.HolderLookup;
import cn.minerealms.ImmersiveAstra.freight.FreightData;
import cn.minerealms.ImmersiveAstra.hv.FlightRocket;
import cn.minerealms.ImmersiveAstra.hv.HvFlightComputer;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.LinkedHashMap;
import java.util.UUID;

/** Records milestones across dimension changes, chunk unloads and server restarts. */
final class WorkflowFlights extends SavedData {
    private static final int HISTORY = 2048;
    private final LinkedHashMap<UUID, CompoundTag> flights = new LinkedHashMap<>();

    static WorkflowFlights get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(WorkflowFlights::new, WorkflowFlights::load), "immersiveastra_workflow_flights");
    }

    static void tick(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof FlightRocket ship && !ship.isRemoved()
                && ship.level() instanceof ServerLevel level) get(level.getServer()).record(ship, false);
    }

    static void leave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof FlightRocket ship && event.getLevel() instanceof ServerLevel level
                && ship.getRemovalReason() != null && ship.getRemovalReason().shouldDestroy())
            get(level.getServer()).record(ship, true);
    }

    private void record(FlightRocket ship, boolean removed) {
        if (ship.owner() == null || ship.pad() == null) return;
        UUID mission = ship.missionId();
        var data = flights.get(mission);
        if (data == null) {
            data = new CompoundTag();
            data.putUUID("Ship", mission);
            data.putUUID("Owner", ship.owner());
            var metadata = ship.getPersistentData();
            data.putLong("Controller", metadata.contains("AstraSite", Tag.TAG_LONG)
                    ? metadata.getLong("AstraSite") : ship.pad().asLong());
            flights.put(mission, data);
            if (flights.size() > HISTORY) flights.pollFirstEntry();
            setDirty();
        }
        var phase = ship.phase();
        boolean failed = phase == HvFlightComputer.Phase.FAILED || removed && !ship.landed();
        String name = failed ? "FAILED" : phase.name();
        if (data.getString("Phase").equals(name) && data.getBoolean("Docked") == ship.docked()
                && data.getInt("Transfers") == ship.transfers() && !removed) return;
        var telemetry = ship.telemetry();
        if (telemetry == null) return;
        data.putString("Phase", name);
        data.putBoolean("Docked", ship.docked());
        data.putInt("Transfers", ship.transfers());
        if (ship.docked()) data.putBoolean("DockedEver", true);
        if (data.getBoolean("DockedEver") && (!ship.docked() || ship.transfers() >= 2)) data.putBoolean("LeftDock", true);
        if (telemetry.orbitVerified() || phase == HvFlightComputer.Phase.ORBIT) data.putBoolean("Orbit", true);
        if (telemetry.flightVerified() || phase == HvFlightComputer.Phase.ASCENT1
                || ship.transfers() > 0) data.putBoolean("Lifted", true);
        if (ship.landed()) data.putBoolean("Landed", true);
        if (removed && ship.landed() && ship.getRemovalReason() == Entity.RemovalReason.DISCARDED) data.putBoolean("Recovered", true);
        setDirty();
    }

    private static boolean matches(CompoundTag data, TelemetryAssets.Registered ref) {
        return data != null && ref.dimension() == Level.OVERWORLD && ref.owner().equals(data.getUUID("Owner"))
                && ref.pos().asLong() == data.getLong("Controller");
    }

    UUID latest(TelemetryAssets.Registered ref) {
        for (var e : flights.reversed().entrySet()) if (matches(e.getValue(), ref)) return e.getKey();
        return null;
    }

    Boolean reached(TelemetryAssets.Registered ref, UUID ship, String phase, FreightData freight, MinecraftServer server) {
        var data = flights.get(ship);
        if (!matches(data, ref)) return null;
        boolean heavySupply = ref.type().getPath().equals("launch_complex")
                && (cn.minerealms.ImmersiveAstra.rocket.S50Supply.signed(server, ship, ref.owner())
                || cn.minerealms.ImmersiveAstra.elevator.ElevatorConstruction.signed(server, ship, ref.owner()));
        return switch (phase) {
            case "lift_off" -> data.getBoolean("Lifted");
            case "arrived" -> data.getInt("Transfers") > 0;
            case "docked" -> heavySupply || data.getBoolean("DockedEver");
            case "departure" -> data.getBoolean("LeftDock") || heavySupply && !data.getString("Phase").equals("ORBIT");
            case "picked_up" -> freight.pickedUpShipment(ship, ref.owner());
            case "signed" -> heavySupply || freight.signedShipment(ship, ref.owner())
                    || cn.minerealms.ImmersiveAstra.station.StationFlight.signed(server, ship, ref.owner());
            case "recovered" -> data.getBoolean("Recovered");
            case "orbit" -> data.getBoolean("Orbit");
            case "deployed" -> cn.minerealms.ImmersiveAstra.hv.L10Relays.deployed(server, ship);
            case "landed" -> data.getBoolean("Landed");
            default -> data.getString("Phase").equalsIgnoreCase(phase);
        };
    }

    private static WorkflowFlights load(CompoundTag root, HolderLookup.Provider registries) {
        var store = new WorkflowFlights();
        for (var entry : root.getList("Flights", Tag.TAG_COMPOUND)) {
            var data = (CompoundTag) entry;
            if (data.hasUUID("Ship") && data.hasUUID("Owner") && data.contains("Controller", Tag.TAG_LONG))
                store.flights.put(data.getUUID("Ship"), data);
        }
        return store;
    }

    @Override public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        var entries = new ListTag();
        entries.addAll(flights.values());
        root.put("Flights", entries);
        return root;
    }
}
