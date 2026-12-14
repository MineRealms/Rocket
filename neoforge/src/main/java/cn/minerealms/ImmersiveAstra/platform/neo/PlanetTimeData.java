package cn.minerealms.ImmersiveAstra.platform.neo;

import cn.minerealms.ImmersiveAstra.core.celestial.PlanetDayCycle;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

/** Dimension-local storage. Vanilla DerivedLevelData forwards the overworld calendar. */
public final class PlanetTimeData extends SavedData {
    private long time = -1;

    private PlanetTimeData() {}

    private PlanetTimeData(CompoundTag tag) {
        time = tag.getLong("dayTime");
    }

    public static PlanetTimeData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new Factory<>(PlanetTimeData::new, (tag, registries) -> new PlanetTimeData(tag)), "astra_planet_day");
    }

    public static long duration(Level level) {
        return level.dimensionType().hasFixedTime() ? 0 : PlanetDayCycle.duration(level.dimension().location().toString());
    }

    public long getOrInitialize(ServerLevel level) {
        if (time < 0) {
            set(PlanetDayCycle.initialTime(level.dimension().location().toString(), level.getServer().overworld().getDayTime()));
        }
        return time;
    }

    public void set(long value) {
        if (time != value) {
            time = value;
            setDirty();
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLong("dayTime", time);
        return tag;
    }

    public interface Access {
        PlanetTimeData astra$localCalendar();
    }
}
