package cn.minerealms.astracivilization.bandfolk;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;

final class VillageTerritories extends SavedData {
    private record TerrainHeight(int min, int max) {
        boolean contains(int y) { return y >= min && y <= max; }
    }

    static final class Territory {
        final long id;
        final Set<Long> chunks;
        final Set<UUID> permits = new HashSet<>();
        final Map<UUID, Long> wanted = new HashMap<>();
        UUID lord;
        boolean lordDead;
        @Nullable private TerrainHeight terrainHeight;

        Territory(long id, Set<Long> chunks) {
            this.id = id;
            this.chunks = chunks;
        }

        boolean permits(UUID player) { return lord != null && !lordDead && permits.contains(player); }

        boolean contains(BlockPos pos) { return chunks.contains(ChunkPos.asLong(pos)); }

        void rememberTerrain(BoundingBox bounds) {
            terrainHeight = new TerrainHeight(bounds.minY() - 6, bounds.maxY() + 6);
        }

        boolean protectsAtHeight(int y) {
            return terrainHeight == null || terrainHeight.contains(y);
        }

        AABB bounds(ServerLevel level) {
            var start = new ChunkPos(id);
            AABB area = chunkBounds(level, start);
            for (long key : chunks) area = area.minmax(chunkBounds(level, new ChunkPos(key)));
            return area;
        }

        private static AABB chunkBounds(ServerLevel level, ChunkPos chunk) {
            return new AABB(chunk.getMinBlockX(), level.getMinBuildHeight(), chunk.getMinBlockZ(),
                    chunk.getMaxBlockX() + 1, level.getMaxBuildHeight(), chunk.getMaxBlockZ() + 1);
        }
    }

    private final Map<Long, Territory> territories = new HashMap<>();
    private final Map<Long, Territory> byChunk = new HashMap<>();
    private final Map<UUID, Long> deathCounts = new HashMap<>();
    private final Set<Long> checkedChunks = new LinkedHashSet<>();

    static VillageTerritories get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(
                VillageTerritories::load, VillageTerritories::new, "bandfolk_villages");
    }

    @Nullable Territory byId(long id) { return territories.get(id); }

    long deathCount(UUID player) { return deathCounts.getOrDefault(player, 0L); }

    void clearAfterDeath(UUID player) {
        deathCounts.merge(player, 1L, Long::sum);
        territories.values().forEach(territory -> territory.wanted.remove(player));
        setDirty();
    }

    @Nullable static Territory at(ServerLevel level, BlockPos pos) {
        if (level.dimension() != Level.OVERWORLD) return null;
        return get(level).discover(level, new ChunkPos(pos));
    }

    static boolean protectsTerrain(ServerLevel level, BlockPos pos) {
        var village = at(level, pos);
        if (village == null) return false;
        if (village.terrainHeight == null) {
            for (var start : villageStarts(level, new ChunkPos(pos))) {
                if (start.getChunkPos().toLong() != village.id) continue;
                village.rememberTerrain(start.getBoundingBox());
                get(level).setDirty();
                break;
            }
        }
        return village.protectsAtHeight(pos.getY());
    }

    @Nullable
    private Territory discover(ServerLevel level, ChunkPos chunk) {
        long key = chunk.toLong();
        var known = byChunk.get(key);
        if (known != null || checkedChunks.contains(key)) return known;
        var loaded = level.getChunkSource().getChunkNow(chunk.x, chunk.z);
        if (loaded == null) return null;
        if (checkedChunks.size() >= 4096) checkedChunks.remove(checkedChunks.iterator().next());
        checkedChunks.add(key);
        if (!loaded.hasAnyStructureReferences()) return null;
        for (var start : villageStarts(level, chunk)) {
            long id = start.getChunkPos().toLong();
            if (!territories.containsKey(id)) register(id, villageChunks(start)).rememberTerrain(start.getBoundingBox());
        }
        return byChunk.get(key);
    }

    private static List<StructureStart> villageStarts(ServerLevel level, ChunkPos chunk) {
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        return level.structureManager().startsForStructure(chunk, structure ->
                registry.getResourceKey(structure).flatMap(registry::getHolder).filter(holder -> holder.is(StructureTags.VILLAGE)).isPresent());
    }

    private static Set<Long> villageChunks(StructureStart start) {
        Set<Long> chunks = new LinkedHashSet<>();
        for (var piece : start.getPieces()) {
            var box = piece.getBoundingBox();
            for (int x = SectionPos.blockToSectionCoord(box.minX()); x <= SectionPos.blockToSectionCoord(box.maxX()); x++) {
                for (int z = SectionPos.blockToSectionCoord(box.minZ()); z <= SectionPos.blockToSectionCoord(box.maxZ()); z++)
                    chunks.add(ChunkPos.asLong(x, z));
            }
        }
        return chunks;
    }

    Territory register(long id, Set<Long> chunks) {
        var territory = new Territory(id, Set.copyOf(chunks));
        territories.put(id, territory);
        chunks.forEach(chunk -> byChunk.putIfAbsent(chunk, territory));
        setDirty();
        return territory;
    }

    @Nullable ServerPlayer enemy(ServerLevel level, Territory territory, HandEntity resident, boolean vengeanceOnly) {
        if (!territory.contains(resident.blockPosition()) || territory.wanted.isEmpty()) return null;
        ServerPlayer nearest = null;
        var iterator = territory.wanted.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            if (level.getGameTime() >= entry.getValue()) {
                iterator.remove();
                setDirty();
                continue;
            }
            boolean vengeance = entry.getValue() == Long.MAX_VALUE;
            if ((vengeanceOnly && !vengeance) || !(level.getEntity(entry.getKey()) instanceof ServerPlayer suspect)
                    || !targetable(level, territory, suspect) || !vengeance && !VillageRules.canSeeSuspect(resident, suspect)) continue;
            if (nearest == null || resident.distanceToSqr(suspect) < resident.distanceToSqr(nearest)) nearest = suspect;
        }
        return nearest;
    }

    static boolean targetable(ServerLevel level, Territory territory, ServerPlayer suspect) {
        return suspect.level() == level && suspect.isAlive() && !suspect.isCreative() && !suspect.isSpectator()
                && territory.contains(suspect.blockPosition())
                && territory.wanted.getOrDefault(suspect.getUUID(), 0L) > level.getGameTime();
    }

    @Override public CompoundTag save(CompoundTag root) {
        var villages = new ListTag();
        for (Territory territory : territories.values()) {
            var tag = new CompoundTag();
            tag.putLong("Start", territory.id);
            tag.putLongArray("Chunks", territory.chunks.stream().mapToLong(Long::longValue).toArray());
            if (territory.terrainHeight != null) {
                tag.putInt("TerrainMinY", territory.terrainHeight.min());
                tag.putInt("TerrainMaxY", territory.terrainHeight.max());
            }
            if (territory.lord != null) tag.putUUID("Lord", territory.lord);
            tag.putBoolean("LordDead", territory.lordDead);
            var permits = new ListTag();
            territory.permits.forEach(player -> permits.add(NbtUtils.createUUID(player)));
            tag.put("Permits", permits);
            var wanted = new ListTag();
            territory.wanted.forEach((player, until) -> {
                var warrant = new CompoundTag();
                warrant.putUUID("Player", player);
                warrant.putLong("Until", until);
                wanted.add(warrant);
            });
            tag.put("Wanted", wanted);
            villages.add(tag);
        }
        root.put("Villages", villages);
        var deaths = new ListTag();
        deathCounts.forEach((id, count) -> {
            var death = new CompoundTag();
            death.putUUID("Player", id);
            death.putLong("Count", count);
            deaths.add(death);
        });
        root.put("Deaths", deaths);
        return root;
    }

    static VillageTerritories load(CompoundTag root) {
        var data = new VillageTerritories();
        for (Tag entry : root.getList("Deaths", Tag.TAG_COMPOUND)) {
            var death = (CompoundTag)entry;
            if (death.hasUUID("Player")) data.deathCounts.put(death.getUUID("Player"), death.getLong("Count"));
        }
        for (Tag entry : root.getList("Villages", Tag.TAG_COMPOUND)) {
            var tag = (CompoundTag)entry;
            var chunks = new LinkedHashSet<Long>();
            for (long chunk : tag.getLongArray("Chunks")) chunks.add(chunk);
            var territory = data.register(tag.getLong("Start"), chunks);
            if (tag.contains("TerrainMinY", Tag.TAG_INT) && tag.contains("TerrainMaxY", Tag.TAG_INT))
                territory.terrainHeight = new TerrainHeight(tag.getInt("TerrainMinY"), tag.getInt("TerrainMaxY"));
            territory.lordDead = tag.getBoolean("LordDead");
            territory.lord = !territory.lordDead && tag.hasUUID("Lord") ? tag.getUUID("Lord") : null;
            for (Tag permit : tag.getList("Permits", Tag.TAG_INT_ARRAY)) territory.permits.add(NbtUtils.loadUUID(permit));
            for (Tag warrant : tag.getList("Wanted", Tag.TAG_COMPOUND)) {
                var threat = (CompoundTag)warrant;
                if (threat.hasUUID("Player")) territory.wanted.put(threat.getUUID("Player"), threat.getLong("Until"));
            }
        }
        data.setDirty(false);
        return data;
    }
}
