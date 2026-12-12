package cn.minerealms.astracivilization.bandfolk;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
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
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.saveddata.SavedData;

final class VillageTerritories extends SavedData {
    static final class Territory {
        final long id;
        final Set<Long> chunks;
        final Set<UUID> permits = new HashSet<>();
        final Map<UUID, Long> wanted = new HashMap<>();
        UUID lord;
        boolean lordDead;

        Territory(long id, Set<Long> chunks) {
            this.id = id;
            this.chunks = chunks;
        }

        boolean permits(UUID player) { return lord != null && !lordDead && permits.contains(player); }

        boolean contains(BlockPos pos) { return chunks.contains(ChunkPos.asLong(pos)); }
    }

    private final Map<Long, Territory> territories = new HashMap<>();
    private final Map<Long, Territory> byChunk = new HashMap<>();
    private final Set<Long> checkedChunks = new LinkedHashSet<>();

    static VillageTerritories get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(VillageTerritories::new, (tag, access) -> VillageTerritories.load(tag)), "bandfolk_villages");
    }

    @Nullable Territory byId(long id) { return territories.get(id); }

    @Nullable static Territory at(ServerLevel level, BlockPos pos) {
        if (level.dimension() != Level.OVERWORLD) return null;
        return get(level).discover(level, new ChunkPos(pos));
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
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (var start : level.structureManager().startsForStructure(chunk, structure ->
                registry.getResourceKey(structure).flatMap(registry::getHolder).filter(holder -> holder.is(StructureTags.VILLAGE)).isPresent())) {
            long id = start.getChunkPos().toLong();
            if (!territories.containsKey(id)) register(id, villageChunks(start));
        }
        return byChunk.get(key);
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

    @Nullable ServerPlayer enemy(ServerLevel level, Territory territory, HandEntity resident) {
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
            if (!(level.getEntity(entry.getKey()) instanceof ServerPlayer suspect)
                    || !targetable(level, territory, suspect) || !VillageRules.canSeeSuspect(resident, suspect)) continue;
            if (nearest == null || resident.distanceToSqr(suspect) < resident.distanceToSqr(nearest)) nearest = suspect;
        }
        return nearest;
    }

    static boolean targetable(ServerLevel level, Territory territory, ServerPlayer suspect) {
        return suspect.level() == level && suspect.isAlive() && !suspect.isCreative() && !suspect.isSpectator()
                && territory.contains(suspect.blockPosition())
                && territory.wanted.getOrDefault(suspect.getUUID(), 0L) > level.getGameTime();
    }

    @Override public CompoundTag save(CompoundTag root, net.minecraft.core.HolderLookup.Provider access) { return save(root); }

    public CompoundTag save(CompoundTag root) {
        var villages = new ListTag();
        for (Territory territory : territories.values()) {
            var tag = new CompoundTag();
            tag.putLong("Start", territory.id);
            tag.putLongArray("Chunks", territory.chunks.stream().mapToLong(Long::longValue).toArray());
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
        return root;
    }

    static VillageTerritories load(CompoundTag root) {
        var data = new VillageTerritories();
        for (Tag entry : root.getList("Villages", Tag.TAG_COMPOUND)) {
            var tag = (CompoundTag)entry;
            var chunks = new LinkedHashSet<Long>();
            for (long chunk : tag.getLongArray("Chunks")) chunks.add(chunk);
            var territory = data.register(tag.getLong("Start"), chunks);
            territory.lord = tag.hasUUID("Lord") ? tag.getUUID("Lord") : null;
            territory.lordDead = tag.getBoolean("LordDead");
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
