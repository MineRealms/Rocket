package cn.minerealms.astracivilization.bandfolk;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.util.BlockSnapshot;

final class ZombieBuiltPlanks extends SavedData {
    private final LongOpenHashSet placed = new LongOpenHashSet();

    private static ZombieBuiltPlanks get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(ZombieBuiltPlanks::new, (tag, provider) -> ZombieBuiltPlanks.load(tag)), "bandfolk_built_planks");
    }

    static void updatePlacement(ServerLevel level, BlockSnapshot snapshot) {
        BlockPos pos = snapshot.getPos();
        var state = level.getBlockState(pos);
        if (state.equals(snapshot.getState())) return;
        if (state.is(BlockTags.PLANKS)) {
            var data = get(level);
            if (data.placed.add(pos.asLong())) data.setDirty();
        } else if (snapshot.getState().is(BlockTags.PLANKS)) forget(level, pos);
    }

    static void forget(ServerLevel level, BlockPos pos) {
        var data = get(level);
        if (data.placed.remove(pos.asLong())) data.setDirty();
    }

    static boolean belongsToSettlement(ServerLevel level, BlockPos pos) {
        return get(level).placed.contains(pos.asLong())
                || level.getChunkAt(pos).hasAnyStructureReferences()
                && level.structureManager().getStructureWithPieceAt(pos, StructureTags.VILLAGE).isValid();
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        tag.putLongArray("Placed", placed.toLongArray());
        return tag;
    }

    CompoundTag save(CompoundTag tag) { return save(tag, NeoCivilCompat.REGISTRIES); }

    private static ZombieBuiltPlanks load(CompoundTag tag) {
        var data = new ZombieBuiltPlanks();
        for (long pos : tag.getLongArray("Placed")) data.placed.add(pos);
        return data;
    }
}
