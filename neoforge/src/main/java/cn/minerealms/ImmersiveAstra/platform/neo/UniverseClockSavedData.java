package cn.minerealms.ImmersiveAstra.platform.neo;

import cn.minerealms.ImmersiveAstra.core.celestial.UniverseClock;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** Stored once in the overworld, shared by all surface/orbit dimensions. */
public final class UniverseClockSavedData extends SavedData {
    private final UniverseClock clock;
    private String definitionsHash = "";

    private UniverseClockSavedData() { clock = new UniverseClock(); }
    private UniverseClockSavedData(CompoundTag tag) {
        if (tag.getInt("Schema") != 1) throw new IllegalStateException("Unsupported universe clock schema");
        clock = new UniverseClock(new UniverseClock.Snapshot(tag.getUUID("Id"), tag.getLong("Revision"),
                tag.getLong("Ticks"), tag.getDouble("OffsetSecondsTT"), tag.getBoolean("Paused")));
        definitionsHash = tag.getString("DefinitionsHash");
        if (!definitionsHash.matches("[0-9a-f]{64}")) throw new IllegalStateException("Invalid saved celestial hash");
    }

    public static UniverseClockSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(UniverseClockSavedData::new, (tag, registries) -> new UniverseClockSavedData(tag)), "immersiveastra_universe");
    }
    public UniverseClock clock() { return clock; }
    public void bind(String hash) {
        if (!definitionsHash.isEmpty() && !definitionsHash.equals(hash))
            throw new IllegalStateException("Celestial definitions changed; explicit world migration required");
        if (!definitionsHash.equals(hash)) { definitionsHash = hash; setDirty(); }
    }
    public void advanceTick() {
        if (!clock.snapshot().paused()) { clock.advanceTick(); setDirty(); }
    }
    public void setSeconds(double seconds) { clock.setSeconds(seconds); setDirty(); }
    public void pause(boolean value) { clock.pause(value); setDirty(); }

    @Override public CompoundTag save(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        UniverseClock.Snapshot state = clock.snapshot();
        tag.putInt("Schema", 1); tag.putUUID("Id", state.id()); tag.putLong("Revision", state.revision());
        tag.putLong("Ticks", state.ticks()); tag.putDouble("OffsetSecondsTT", state.offsetSeconds());
        tag.putBoolean("Paused", state.paused()); tag.putString("DefinitionsHash", definitionsHash);
        return tag;
    }
}
