package cn.minerealms.ImmersiveAstra.environment;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

final class RoomData extends SavedData {
    final HabitatRooms rooms = new HabitatRooms(this::setDirty);

    static HabitatRooms of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(RoomData::new, (tag, provider) -> load(tag)), "ia_rooms").rooms;
    }

    private static RoomData load(CompoundTag tag) {
        var result = new RoomData();
        result.rooms.load(tag);
        return result;
    }

    @Override public CompoundTag save(CompoundTag tag, net.minecraft.core.HolderLookup.Provider provider) {
        return rooms.save(tag);
    }
}
