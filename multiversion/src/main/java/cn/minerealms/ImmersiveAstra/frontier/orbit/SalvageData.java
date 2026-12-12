package cn.minerealms.ImmersiveAstra.frontier.orbit;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Keyed by station, independent of the physical relay blocks or the lifetime of the drone. */
final class SalvageData extends SavedData {
    static final int WEST = 1, EAST = 2, BOTH = WEST | EAST, CLAIMED = 4;
    private final Map<UUID, Signal> sites = new HashMap<>();
    record Signal(UUID drone, int flags) {
        boolean has(int mask) { return (flags & mask) == mask; }
        String hint() {
            if (has(CLAIMED)) return "spent";
            if (!has(WEST)) return "west";
            return has(EAST) ? "ready" : "east";
        }
    }

    static SalvageData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage()
                .computeIfAbsent(new Factory<>(SalvageData::new, SalvageData::load), "immersiveastra_salvage");
    }

    Signal find(UUID station) { return sites.get(station); }

    boolean dock(UUID station, UUID drone) {
        if (sites.putIfAbsent(station, new Signal(drone, 0)) != null) return false;
        setDirty();
        return true;
    }

    boolean advance(UUID station, int action) {
        Signal signal = find(station);
        if (signal == null || signal.has(CLAIMED) || signal.has(action)) return false;
        if (action == CLAIMED ? !signal.has(BOTH) : action != WEST && action != EAST) return false;
        sites.put(station, new Signal(signal.drone(), signal.flags() | action));
        setDirty();
        return true;
    }

    static SalvageData load(CompoundTag root, HolderLookup.Provider registry) {
        SalvageData ledger = new SalvageData();
        for (Tag entry : root.getList("Sites", Tag.TAG_COMPOUND)) {
            CompoundTag site = (CompoundTag) entry;
            if (site.hasUUID("Station") && site.hasUUID("Drone")) {
                ledger.sites.put(site.getUUID("Station"), new Signal(site.getUUID("Drone"), site.getInt("Flags")));
            }
        }
        return ledger;
    }

    @Override public CompoundTag save(CompoundTag root, HolderLookup.Provider registry) {
        ListTag list = new ListTag();
        sites.forEach((station, signal) -> {
            CompoundTag site = new CompoundTag();
            site.putUUID("Station", station);
            site.putUUID("Drone", signal.drone());
            site.putInt("Flags", signal.flags());
            list.add(site);
        });
        root.put("Sites", list);
        return root;
    }
}
