package cn.minerealms.ImmersiveAstra.civilization;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Local to the dimension, independent of whether the console is broken and replaced. */
final class ArchiveRecords extends SavedData {
    private final Set<Long> surveyed = new HashSet<>();

    static ArchiveRecords get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(ArchiveRecords::new, ArchiveRecords::load), "immersiveastra_surveyed_archives");
    }

    boolean firstRecovery(BlockPos console) {
        if (!surveyed.add(console.asLong())) return false;
        setDirty();
        return true;
    }

    static ArchiveRecords load(CompoundTag tag, HolderLookup.Provider provider) {
        ArchiveRecords records = new ArchiveRecords();
        for (long pos : tag.getLongArray("Surveyed")) records.surveyed.add(pos);
        return records;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        tag.putLongArray("Surveyed", surveyed.stream().mapToLong(Long::longValue).toArray());
        return tag;
    }
}
