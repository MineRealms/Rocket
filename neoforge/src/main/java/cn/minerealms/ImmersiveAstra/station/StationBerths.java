package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Port claims survive entity unloading, player logout, and server restart. */
public final class StationBerths extends SavedData {
    private static final String FILE = "immersiveastra_station_berths";
    public enum Port { P1, P2, P3, F1, H1, L1 }
    public record Claim(UUID ship, boolean moored, boolean shuttle) {
        public Claim(UUID ship, boolean moored) { this(ship, moored, false); }
    }
    private final Map<UUID, EnumMap<Port, Claim>> stations = new HashMap<>();

    private final cn.minerealms.ImmersiveAstra.hv.TankerDepot depot = new cn.minerealms.ImmersiveAstra.hv.TankerDepot();

    public int tankerStock(UUID station) { return depot.available(station); }

    public boolean tankerDelivered(UUID station, UUID ship) { return depot.delivered(station, ship); }

    public void replayRefill(UUID station, UUID ship, cn.minerealms.ImmersiveAstra.hv.HvFlightComputer flight) {
        depot.replayRefill(station, ship, flight);
    }

    public boolean transferFuel(UUID station, UUID ship, cn.minerealms.ImmersiveAstra.hv.HvFlightComputer flight) {
        Port port = port(station, ship);
        if (port == null || !claim(station, port).moored() || claim(station, port).shuttle()) return false;
        boolean accepted = flight == null ? port == Port.F1 && depot.accept(station, ship)
                : (port == Port.P1 || port == Port.P2) && depot.refuel(station, ship, flight);
        if (accepted) setDirty();
        return accepted;
    }

    private MinecraftServer host;
    public static StationBerths get(MinecraftServer server) {
        var data=server.overworld().getDataStorage().computeIfAbsent(new Factory<>(StationBerths::new, StationBerths::load), FILE);
        data.host=server;
        return data;
    }

    private boolean movingHull(UUID station){
        return host!=null&&cn.minerealms.ImmersiveAstra.belt.vessel.VesselDocks.blocksTransfer(host,station);
    }

    public Port port(UUID station, UUID ship) {
        var berths = stations.get(station);
        if (berths != null) for (var entry : berths.entrySet())
            if (entry.getValue().ship().equals(ship)) return entry.getKey();
        return null;
    }

    public Claim claim(UUID station, Port port) {
        var berths = stations.get(station);
        return berths == null ? null : berths.get(port);
    }

    public boolean blocksTransfer(UUID station) {
        if(movingHull(station))return true;
        var slots = stations.get(station);
        return slots != null && (slots.containsKey(Port.P3)
                || slots.values().stream().anyMatch(c -> c.shuttle() || !c.moored()));
    }

    public boolean active(UUID station) { return stations.containsKey(station)||movingHull(station); }

    public Port reserve(UUID station, UUID ship, Port... candidates) {
        if (station == null || ship == null || candidates.length == 0) return null;
        Port assigned = port(station, ship);
        if (assigned != null) {
            for (Port candidate : candidates) if (candidate == assigned) return assigned;
            return null;
        }
        for (Port candidate : candidates) {
            if (claim(station, candidate) != null) continue;
            stations.computeIfAbsent(station, id -> new EnumMap<>(Port.class)).put(candidate, new Claim(ship, false));
            setDirty();
            return candidate;
        }
        return null;
    }

    public boolean reserveShuttle(UUID station, UUID order, Port port) {
        if (port != Port.F1 && port != Port.H1 && port != Port.P1) return false;
        var existing = claim(station, port);
        if (existing != null) return existing.shuttle() && existing.ship().equals(order);
        if (reserve(station, order, port) == null) return false;
        stations.get(station).put(port, new Claim(order, false, true));
        setDirty();
        return true;
    }

    public boolean moored(UUID station, UUID ship, Port port) {
        var claim = claim(station, port);
        return claim != null && !claim.shuttle() && claim.moored() && claim.ship().equals(ship);
    }

    public void undock(UUID station, UUID ship) {
        Port port = port(station, ship);
        if (port == null || !claim(station, port).moored()) return;
        stations.get(station).put(port, new Claim(ship, false, claim(station, port).shuttle()));
        setDirty();
    }

    public void reconcileShuttles(java.util.function.BiPredicate<UUID, UUID> active) {
        for (var station : java.util.List.copyOf(stations.entrySet())) {
            for (var claim : java.util.List.copyOf(station.getValue().values())) {
                if (claim.shuttle() && !active.test(station.getKey(), claim.ship()))
                    release(station.getKey(), claim.ship());
            }
        }
    }

    public void moor(UUID station, UUID ship) {
        Port port = port(station, ship);
        if (port != null && !claim(station, port).moored()) {
            stations.get(station).put(port, new Claim(ship, true, claim(station, port).shuttle()));
            setDirty();
        }
    }

    public void release(UUID station, UUID ship) {
        Port port = port(station, ship);
        if (port == null) return;
        var berths = stations.get(station);
        berths.remove(port);
        if (berths.isEmpty()) stations.remove(station);
        setDirty();
    }

    static StationBerths load(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        var result = new StationBerths();
        for (Tag value : tag.getList("Claims", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag)value;
            if (!entry.hasUUID("Station") || !entry.hasUUID("Ship")) continue;
            Port port;
            try { port = Port.valueOf(entry.getString("Port")); }
            catch (IllegalArgumentException ignored) { continue; }
            UUID station = entry.getUUID("Station");
            UUID ship = entry.getUUID("Ship");
            boolean reserved = entry.getBoolean("Shuttle") ? result.reserveShuttle(station, ship, port)
                    : result.reserve(station, ship, port) != null;
            if (reserved && entry.getBoolean("Moored")) result.moor(station, ship);
        }
        result.depot.load(tag);
        result.setDirty(false);
        return result;
    }

    @Override public CompoundTag save(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        var claims = new ListTag();
        stations.forEach((station, berths) -> berths.forEach((port, claim) -> {
            var entry = new CompoundTag();
            entry.putUUID("Station", station);
            entry.putUUID("Ship", claim.ship());
            entry.putString("Port", port.name());
            entry.putBoolean("Moored", claim.moored());
            if (claim.shuttle()) entry.putBoolean("Shuttle", true);
            claims.add(entry);
        }));
        tag.put("Claims", claims);
        depot.save(tag);
        return tag;
    }
}
