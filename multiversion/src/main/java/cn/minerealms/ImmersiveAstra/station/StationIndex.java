package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Dimension-local claims. Both indexes are updated together on the server thread. */
final class StationIndex extends SavedData {
    private final Map<UUID, BlockPos> centers = new HashMap<>();
    private final Map<BlockPos, UUID> owners = new HashMap<>();

    static StationIndex get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(StationIndex::new, StationIndex::load),
                "immersiveastra_s0_stations");
    }

    BlockPos owned(UUID player) { return centers.get(player); }
    UUID at(BlockPos center) { return owners.get(center); }

    boolean claim(UUID owner, BlockPos center) {
        if (centers.containsKey(owner) || owners.containsKey(center)) return false;
        centers.put(owner, center);
        owners.put(center, owner);
        setDirty();
        return true;
    }

    private static StationIndex load(CompoundTag tag, HolderLookup.Provider registries) {
        var index = new StationIndex();
        for (Tag row : tag.getList("Stations", Tag.TAG_COMPOUND)) {
            CompoundTag record = (CompoundTag) row;
            if (record.hasUUID("Owner") && record.contains("Center", Tag.TAG_LONG)) {
                BlockPos center = BlockPos.of(record.getLong("Center"));
                if (center.equals(StationSystems.cell(center))) index.claim(record.getUUID("Owner"), center);
            }
        }
        index.setDirty(false);
        return index;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var rows = new ListTag();
        centers.forEach((owner, center) -> {
            var row = new CompoundTag();
            row.putUUID("Owner", owner);
            row.putLong("Center", center.asLong());
            rows.add(row);
        });
        tag.put("Stations", rows);
        return tag;
    }
}
