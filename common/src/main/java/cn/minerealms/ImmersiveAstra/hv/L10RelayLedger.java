package cn.minerealms.ImmersiveAstra.hv;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.LinkedHashMap;
import java.util.UUID;

final class L10RelayLedger {
    static final long SIGNAL_PERIOD = 1_200;
    static final long SERVICE_INTERVAL = 72_000;
    static final int RANGE = 1024;
    private final LinkedHashMap<UUID, Relay> relays = new LinkedHashMap<>();

    record Relay(UUID flight, UUID owner, BlockPos station, long lastService, long loggedSignals) {
        boolean active(long now) { return now - lastService < SERVICE_INTERVAL; }
        long signals(long now) {
            return loggedSignals + Math.max(0, Math.min(now - lastService, SERVICE_INTERVAL)) / SIGNAL_PERIOD;
        }
        Relay service(long now) { return new Relay(flight, owner, station, now, signals(now)); }
    }

    java.util.Collection<Relay> entries() { return relays.values(); }

    boolean contains(UUID flight) { return relays.containsKey(flight); }

    boolean deploy(UUID flight, UUID owner, BlockPos site, long now) {
        return relays.putIfAbsent(flight, new Relay(flight, owner, site.immutable(), now, 0)) == null;
    }

    Relay get(UUID flight) { return relays.get(flight); }

    void service(Relay relay, long now) { relays.put(relay.flight(), relay.service(now)); }

    void load(CompoundTag root) {
        for (var entry : root.getList("Satellites", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) entry;
            if (!row.hasUUID("Flight") || !row.hasUUID("Owner")) continue;
            var id = row.getUUID("Flight");
            relays.put(id, new Relay(id, row.getUUID("Owner"), BlockPos.of(row.getLong("Site")),
                    row.getLong("LastService"), row.getLong("Signals")));
        }
    }

    CompoundTag save(CompoundTag root) {
        var satellites = new ListTag();
        for (var relay : relays.values()) {
            var row = new CompoundTag();
            row.putUUID("Flight", relay.flight());
            row.putUUID("Owner", relay.owner());
            row.putLong("Site", relay.station().asLong());
            row.putLong("LastService", relay.lastService());
            row.putLong("Signals", relay.loggedSignals());
            satellites.add(row);
        }
        root.put("Satellites", satellites);
        return root;
    }
}
