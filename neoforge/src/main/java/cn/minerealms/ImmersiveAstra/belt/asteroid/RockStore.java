package cn.minerealms.ImmersiveAstra.belt.asteroid;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

final class RockStore extends SavedData {
    private static final String FILE="ia_asteroid_edits";
    final Asteroids.World field=new Asteroids.World(this::setDirty);
    static Asteroids.World get(ServerLevel level){
        return level.getDataStorage().computeIfAbsent(new Factory<>(RockStore::new,RockStore::load),FILE).field;
    }
    private static RockStore load(CompoundTag tag,net.minecraft.core.HolderLookup.Provider lookup){
        var store=new RockStore();store.field.load(tag);return store;
    }
    @Override public CompoundTag save(CompoundTag tag,net.minecraft.core.HolderLookup.Provider lookup){
        return field.save(tag);
    }
}
