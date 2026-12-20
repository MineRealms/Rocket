package cn.minerealms.ImmersiveAstra.belt.asteroid;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

final class RockStore extends SavedData {
    private static final String FILE="ia_asteroid_edits";
    private boolean replayed;
    final Asteroids.World field=new Asteroids.World(this::setDirty);
    static Asteroids.World get(ServerLevel level){
        var store = level.getDataStorage().computeIfAbsent(new Factory<>(RockStore::new,RockStore::load),FILE);
        if (!store.replayed && level.dimension().equals(cn.minerealms.ImmersiveAstra.expedition.Expeditions.BELT)) {
            store.replayed = true;
            DebrisWork.replay(level, store.field);
        }
        return store.field;
    }
    private static RockStore load(CompoundTag tag,net.minecraft.core.HolderLookup.Provider lookup){
        var store=new RockStore();store.field.load(tag);return store;
    }
    @Override public CompoundTag save(CompoundTag tag,net.minecraft.core.HolderLookup.Provider lookup){
        return field.save(tag);
    }
}
