package cn.minerealms.ImmersiveAstra.environment.industry;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** One ledger per surface dimension. A plot covers a fixed 4×4 chunk habitat. */
abstract class BiosphereStore extends SavedData {
    static final int CYCLE = 1250;
    static final int RESERVE = 600;
    static final int ORBIT = 1800;
    static final int MAX_PLOTS = 256;
    static final int MAX_BATCHES = 10;

    static long key(BlockPos pos) {
        return net.minecraft.world.level.ChunkPos.asLong(pos.getX() >> 6, pos.getZ() >> 6);
    }

    static final class Plot {
        BlockPos site;
        long lastObserved = Long.MIN_VALUE;
        long nextVisit;
        final UUID owner;
        final boolean nativeReserve;
        int seeds, fertility, cover, orbit, seconds, batches;
        boolean certified, vote, protect, storm;

        Plot(BlockPos site, UUID owner, boolean nativeReserve) {
            this.site = site.immutable();
            this.owner = owner;
            this.nativeReserve = nativeReserve;
        }

        int stage() {
            if (certified) return 3;
            if (orbit > 0) return 2;
            return seeds > 0 ? 1 : 0;
        }

        void read(CompoundTag tag) {
            nextVisit = tag.getLong("NextVisit");
            seeds = Mth.clamp(tag.getInt("Seeds"), 0, 8);
            fertility = Mth.clamp(tag.getInt("Fertility"), 0, 100);
            cover = Mth.clamp(tag.getInt("Cover"), 0, 100);
            orbit = Mth.clamp(tag.getInt("Orbit"), 0, ORBIT);
            seconds = Mth.clamp(tag.getInt("Seconds"), 0, CYCLE);
            certified = tag.getBoolean("Certified") && seconds == (nativeReserve ? RESERVE : CYCLE);
            vote = certified && !nativeReserve && tag.getBoolean("Vote");
            protect = tag.getBoolean("Protected");
            storm = tag.getBoolean("Storm");
            batches = Mth.clamp(tag.getInt("Batches"), 0, MAX_BATCHES);
        }

        CompoundTag write() {
            var tag = new CompoundTag();
            tag.putLong("Site", site.asLong());
            tag.putLong("NextVisit", nextVisit);
            tag.putUUID("Owner", owner);
            tag.putBoolean("Native", nativeReserve);
            tag.putBoolean("Certified", certified);
            tag.putBoolean("Vote", vote);
            tag.putBoolean("Protected", protect);
            tag.putBoolean("Storm", storm);
            tag.putInt("Seeds", seeds);
            tag.putInt("Fertility", fertility);
            tag.putInt("Cover", cover);
            tag.putInt("Orbit", orbit);
            tag.putInt("Seconds", seconds);
            tag.putInt("Batches", batches);
            return tag;
        }
    }

    final Map<Long, Plot> plots = new LinkedHashMap<>();
    boolean enabled, paused;
    int baseline, elapsed, cursor;
    long lastTick = Long.MIN_VALUE;

    Plot at(BlockPos pos) { return plots.get(key(pos)); }

    void read(CompoundTag tag) {
        enabled = tag.getBoolean("Enabled");
        paused = tag.getBoolean("Paused");
        baseline = Mth.clamp(tag.getInt("Baseline"), 0, 100);
        elapsed = Mth.clamp(tag.getInt("Elapsed"), 0, 59);
        var list = tag.getList("Plots", Tag.TAG_COMPOUND);
        for (int index = 0; index < list.size() && plots.size() < MAX_PLOTS; index++) {
            var entry = list.getCompound(index);
            if (!entry.hasUUID("Owner")) continue;
            var plot = new Plot(BlockPos.of(entry.getLong("Site")), entry.getUUID("Owner"), entry.getBoolean("Native"));
            plot.read(entry);
            plots.putIfAbsent(key(plot.site), plot);
        }
    }

    CompoundTag write(CompoundTag tag) {
        tag.putBoolean("Enabled", enabled);
        tag.putBoolean("Paused", paused);
        tag.putInt("Baseline", baseline);
        tag.putInt("Elapsed", elapsed);
        var list = new ListTag();
        for (var plot : plots.values()) list.add(plot.write());
        tag.put("Plots", list);
        return tag;
    }
}
