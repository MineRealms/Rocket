package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcSettlementFootprint;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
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

    final class Territory {
        final long id;
        final Set<Long> chunks;
        final Set<UUID> permits = new HashSet<>();
        final Map<UUID, Long> wanted = new HashMap<>();
        UUID lord;
        boolean lordDead;
        BlockPos publicHatch;
        UUID hatchOwner;
        @Nullable private TerrainHeight terrainHeight;
        private List<BoundingBox> footprint = List.of();

        Territory(long id, Set<Long> chunks) {
            this.id = id;
            this.chunks = new LinkedHashSet<>(chunks);
        }

        boolean permits(UUID player) { return lord != null && !lordDead && permits.contains(player); }

        boolean contains(BlockPos pos) {
            if (!chunks.contains(ChunkPos.asLong(pos))) return false;
            return footprint.isEmpty() || footprint.stream()
                    .anyMatch(piece -> NpcSettlementFootprint.column(piece, pos, NpcSettlementFootprint.EDGE));
        }

        boolean canRespondFrom(BlockPos pos) {
            return contains(pos) || footprint.stream()
                    .anyMatch(piece -> NpcSettlementFootprint.contains(piece, pos, NpcSettlementFootprint.RESPONSE_EDGE, 6));
        }

        private boolean coversExactColumn(BlockPos pos) {
            return footprint.isEmpty() || footprint.stream().anyMatch(piece -> NpcSettlementFootprint.column(piece, pos, 0));
        }

        void rememberFootprint(List<BoundingBox> pieces) {
            if (pieces.isEmpty() || footprint.equals(pieces)) return;
            unindex(this);
            footprint = List.copyOf(pieces);
            chunks.clear();
            for (var box : footprint) {
                int margin = NpcSettlementFootprint.EDGE;
                for (int x = SectionPos.blockToSectionCoord(box.minX() - margin); x <= SectionPos.blockToSectionCoord(box.maxX() + margin); x++) {
                    for (int z = SectionPos.blockToSectionCoord(box.minZ() - margin); z <= SectionPos.blockToSectionCoord(box.maxZ() + margin); z++)
                        chunks.add(ChunkPos.asLong(x, z));
                }
            }
            index(this);
            setDirty();
        }

        void rememberTerrain(BoundingBox bounds) {
            terrainHeight = new TerrainHeight(bounds.minY() - 6, bounds.maxY() + 6);
        }

        boolean protectsAtHeight(int y) {
            return terrainHeight == null || terrainHeight.contains(y);
        }

        boolean protects(BlockPos pos) {
            return footprint.isEmpty() ? contains(pos) && protectsAtHeight(pos.getY())
                    : footprint.stream().anyMatch(piece -> NpcSettlementFootprint.contains(piece, pos, NpcSettlementFootprint.EDGE, 6));
        }

        // A gun fired over town is still inside its airspace. Do not expand building/loot rules.
        boolean protectsFromGunfire(BlockPos pos) {
            if (footprint.isEmpty()) return contains(pos) && (terrainHeight == null || pos.getY() >= terrainHeight.min());
            return footprint.stream().anyMatch(piece -> pos.getY() >= piece.minY() - 6
                    && NpcSettlementFootprint.column(piece, pos, NpcSettlementFootprint.EDGE));
        }

        boolean includesBuildingHeight(BlockPos pos) {
            return footprint.stream().anyMatch(piece -> NpcSettlementFootprint.column(piece, pos, 0)
                    && pos.getY() >= piece.minY() + (piece.getXSpan() == 87 && piece.getZSpan() == 87 ? 5 : 0)
                    && pos.getY() <= piece.maxY());
        }

        List<BlockPos> cultivationCells() {
            var cells = new LinkedHashSet<BlockPos>();
            for (var piece : footprint) {
                if (piece.getXSpan() == 87 && piece.getZSpan() == 87) {
                    int middleX = piece.minX() + 43, middleZ = piece.minZ() + 43;
                    int y = piece.minY() + 6;
                    for (int across : new int[]{-4, -3, -2, 2, 3, 4}) {
                        for (int along = -32; along <= 32; along++) {
                            cells.add(new BlockPos(middleX + across, y, middleZ + along));
                            cells.add(new BlockPos(middleX + along, y, middleZ + across));
                        }
                    }
                } else {
                    for (var pos : BlockPos.betweenClosed(piece.minX(), piece.minY(), piece.minZ(),
                            piece.maxX(), piece.maxY(), piece.maxZ())) cells.add(pos.immutable());
                }
            }
            return List.copyOf(cells);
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
    private final Map<Long, Set<Territory>> byChunk = new HashMap<>();
    private final Map<UUID, Long> deathCounts = new HashMap<>();
    private final Set<Long> checkedChunks = new LinkedHashSet<>();

    static VillageTerritories get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(VillageTerritories::new, (tag, provider) -> VillageTerritories.load(tag)), "bandfolk_villages");
    }

    @Nullable Territory byId(long id) { return territories.get(id); }

    long deathCount(UUID player) { return deathCounts.getOrDefault(player, 0L); }

    void clearAfterDeath(UUID player) {
        deathCounts.merge(player, 1L, Long::sum);
        clearWarrants(player);
        setDirty();
    }

    // Dead hands do not need a permanent player death counter.
    void clearWarrants(UUID suspect) {
        for (var territory : territories.values())
            if (territory.wanted.remove(suspect) != null) setDirty();
    }

    @Nullable static Territory at(ServerLevel level, BlockPos pos) {
        if (level.dimension() != Level.OVERWORLD) return null;
        return get(level).discover(level, pos);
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
        return village.protects(pos);
    }

    @Nullable
    private Territory discover(ServerLevel level, BlockPos pos) {
        var chunk = new ChunkPos(pos);
        long key = chunk.toLong();
        var known = matching(key, pos);
        if (checkedChunks.contains(key)) return known;
        var loaded = level.getChunkSource().getChunkNow(chunk.x, chunk.z);
        if (loaded == null) return known;
        if (checkedChunks.size() >= 4096) checkedChunks.remove(checkedChunks.iterator().next());
        checkedChunks.add(key);
        if (loaded.hasAnyStructureReferences()) {
            for (var start : villageStarts(level, chunk)) {
                long id = start.getChunkPos().toLong();
                var village = territories.get(id);
                if (village == null) village = register(id, Set.of(id));
                var pieces = start.getPieces().stream().map(piece -> piece.getBoundingBox()).toList();
                if (!village.footprint.equals(pieces)) {
                    village.rememberFootprint(pieces);
                    village.rememberTerrain(start.getBoundingBox());
                }
            }
        }
        return matching(key, pos);
    }

    @Nullable private Territory matching(long chunk, BlockPos pos) {
        var candidates = byChunk.get(chunk);
        if (candidates == null) return null;
        Territory match = null;
        boolean exactMatch = false;
        for (var village : candidates) {
            if (!village.contains(pos)) continue;
            boolean exact = village.coversExactColumn(pos);
            if (match == null || exact && !exactMatch || exact == exactMatch && village.id < match.id) {
                match = village;
                exactMatch = exact;
            }
        }
        return match;
    }

    private static List<StructureStart> villageStarts(ServerLevel level, ChunkPos chunk) {
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        return level.structureManager().startsForStructure(chunk, structure ->
                registry.getResourceKey(structure).flatMap(registry::getHolder).filter(holder -> holder.is(StructureTags.VILLAGE)).isPresent());
    }

    private void index(Territory territory) {
        territory.chunks.forEach(chunk -> byChunk.computeIfAbsent(chunk, ignored -> new LinkedHashSet<>()).add(territory));
    }

    private void unindex(Territory territory) {
        for (long chunk : territory.chunks) {
            var indexed = byChunk.get(chunk);
            if (indexed != null && indexed.remove(territory) && indexed.isEmpty()) byChunk.remove(chunk);
        }
    }

    Territory register(long id, Set<Long> chunks) {
        var territory = new Territory(id, chunks);
        var replaced = territories.put(id, territory);
        if (replaced != null) unindex(replaced);
        index(territory);
        setDirty();
        return territory;
    }

    @Nullable LivingEntity enemy(ServerLevel level, Territory territory, HandEntity resident, boolean vengeanceOnly) {
        if (!territory.canRespondFrom(resident.blockPosition()) || territory.wanted.isEmpty()) return null;
        LivingEntity nearest = null;
        var iterator = territory.wanted.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            if (level.getGameTime() >= entry.getValue()) {
                iterator.remove();
                setDirty();
                continue;
            }
            boolean vengeance = entry.getValue() == Long.MAX_VALUE;
            if ((vengeanceOnly && !vengeance) || !(level.getEntity(entry.getKey()) instanceof LivingEntity suspect)
                    || !targetable(level, territory, suspect) || resident == suspect || resident.isAlliedTo(suspect)
                    || !vengeanceOnly && !VillageRules.canSeeSuspect(resident, suspect)) continue;
            if (nearest == null || resident.distanceToSqr(suspect) < resident.distanceToSqr(nearest)) nearest = suspect;
        }
        return nearest;
    }

    static boolean targetable(ServerLevel level, Territory territory, LivingEntity suspect) {
        // Wanted entries are keyed by the actual entity UUID. Dismissing a hand does
        // not transfer its warrant to another hire or grant immediate immunity.
        return suspect.level() == level && suspect.isAlive() && !suspect.isSpectator()
                && (suspect instanceof ServerPlayer player && !player.isCreative()
                    || suspect instanceof HandEntity hand && hand.wasHired())
                && territory.contains(suspect.blockPosition())
                && territory.wanted.getOrDefault(suspect.getUUID(), 0L) > level.getGameTime();
    }

    @Override public CompoundTag save(CompoundTag root, HolderLookup.Provider provider) {
        var villages = new ListTag();
        for (Territory territory : territories.values()) {
            var tag = new CompoundTag();
            tag.putLong("Start", territory.id);
            tag.putLongArray("Chunks", territory.chunks.stream().mapToLong(Long::longValue).toArray());
            if (territory.terrainHeight != null) {
                tag.putInt("TerrainMinY", territory.terrainHeight.min());
                tag.putInt("TerrainMaxY", territory.terrainHeight.max());
            }
            if (!territory.footprint.isEmpty()) {
                var pieces = new ListTag();
                for (var box : territory.footprint) {
                    pieces.add(new IntArrayTag(new int[]{box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()}));
                }
                tag.put("Footprint", pieces);
            }
            if (territory.lord != null) tag.putUUID("Lord", territory.lord);
            if (territory.publicHatch != null && territory.hatchOwner != null) {
                tag.putLong("CommunityMaintenance", territory.publicHatch.asLong());
                tag.putUUID("CommunityOwner", territory.hatchOwner);
            }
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

    CompoundTag save(CompoundTag root) { return save(root, NeoCivilCompat.REGISTRIES); }
    CompoundTag save(net.minecraft.core.HolderLookup.Provider provider) { return save(new CompoundTag()); }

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
            var pieces = new java.util.ArrayList<BoundingBox>();
            for (Tag piece : tag.getList("Footprint", Tag.TAG_INT_ARRAY)) {
                int[] box = ((IntArrayTag)piece).getAsIntArray();
                if (box.length == 6) pieces.add(new BoundingBox(box[0], box[1], box[2], box[3], box[4], box[5]));
            }
            if (!pieces.isEmpty()) territory.rememberFootprint(pieces);
            if (tag.contains("CommunityMaintenance") && tag.hasUUID("CommunityOwner")) {
                territory.publicHatch = BlockPos.of(tag.getLong("CommunityMaintenance"));
                territory.hatchOwner = tag.getUUID("CommunityOwner");
            }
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
