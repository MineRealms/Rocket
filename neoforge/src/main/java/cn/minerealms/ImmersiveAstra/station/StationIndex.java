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
    private final Map<UUID, StationService> services = new HashMap<>();
    private final Map<UUID, UUID> routes = new HashMap<>();
    private final Map<UUID, BlockPos> centers = new HashMap<>();
    private final Map<BlockPos, UUID> owners = new HashMap<>();

    static StationIndex get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(StationIndex::new, StationIndex::load),
                "immersiveastra_s0_stations");
    }

    BlockPos owned(UUID player) { return centers.get(player); }
    UUID at(BlockPos center) { return owners.get(center); }

    StationService service(UUID owner) { return services.get(owner); }

    java.util.List<StationService> all() { return java.util.List.copyOf(services.values()); }

    StationService byId(UUID id) {
        for (var station : services.values()) if (station.id.equals(id)) return station;
        return null;
    }

    StationService local(BlockPos center) { return services.get(at(center)); }

    StationService wing(BlockPos pos) {
        for (var service : services.values()) {
            if (service.deck >= 0 && StationWing.contains(service, pos)) return service;
        }
        return null;
    }

    void visit(UUID pilot, UUID owner) {
        if (owner.equals(pilot)) routes.remove(pilot);
        else routes.put(pilot, owner);
        setDirty();
    }

    BlockPos destination(UUID pilot) {
        var target = services.get(routes.getOrDefault(pilot, pilot));
        return target != null && target.dock(pilot) ? target.center : null;
    }

    void tick(ServerLevel level) {
        for (var service : services.values()) {
            if (service.orbit.moving()) {
                for (int x : new int[]{-1,1}) for (int z : new int[]{-1,1,17,33})
                    level.getChunkAt(service.center.offset(x,0,z));
            }
            if (level.hasChunkAt(service.center)) service.tick(level);
        }
    }

    boolean claim(UUID owner, BlockPos center) {
        if (centers.containsKey(owner) || owners.containsKey(center)) return false;
        centers.put(owner, center);
        owners.put(center, owner);
        services.put(owner, new StationService(this, owner, center));
        setDirty();
        return true;
    }

    private static StationIndex load(CompoundTag tag, HolderLookup.Provider registries) {
        var index = new StationIndex();
        for (Tag row : tag.getList("Stations", Tag.TAG_COMPOUND)) {
            CompoundTag record = (CompoundTag) row;
            if (record.hasUUID("Owner") && record.contains("Center", Tag.TAG_LONG)) {
                BlockPos center = BlockPos.of(record.getLong("Center"));
                if (center.equals(StationSystems.cell(center)) && index.claim(record.getUUID("Owner"), center))
                    index.local(center).load(record);
            }
        }
        for (Tag row : tag.getList("Routes", Tag.TAG_COMPOUND)) {
            var route = (CompoundTag) row;
            if (route.hasUUID("Pilot") && route.hasUUID("Target"))
                index.routes.put(route.getUUID("Pilot"), route.getUUID("Target"));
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
            services.get(owner).save(row);
            rows.add(row);
        });
        tag.put("Stations", rows);
        var targets = new ListTag();
        routes.forEach((pilot, target) -> {
            var row = new CompoundTag();
            row.putUUID("Pilot", pilot);
            row.putUUID("Target", target);
            targets.add(row);
        });
        tag.put("Routes", targets);
        return tag;
    }
}
