package cn.minerealms.ImmersiveAstra.launch;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Tombstones distinguish a destroyed vehicle from one in an unloaded chunk. */
public final class RetiredVehicles extends SavedData {
    private final Set<UUID> retired=new HashSet<>();
    public static RetiredVehicles get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(RetiredVehicles::load,RetiredVehicles::new,"immersiveastra_retired_vehicles");
    }
    private static RetiredVehicles load(CompoundTag tag) {
        var data=new RetiredVehicles();
        for(var value:tag.getList("Vehicles",8)) {
            try { data.retired.add(UUID.fromString(value.getAsString())); } catch(IllegalArgumentException ignored) {}
        }
        return data;
    }
    public boolean contains(UUID id) { return retired.contains(id); }
    public void retire(UUID id) { if(retired.add(id))setDirty(); }
    public void forget(UUID id) { if(retired.remove(id))setDirty(); }
    @Override public CompoundTag save(CompoundTag tag) {
        ListTag ids=new ListTag();for(UUID id:retired)ids.add(StringTag.valueOf(id.toString()));
        tag.put("Vehicles",ids);return tag;
    }
}
