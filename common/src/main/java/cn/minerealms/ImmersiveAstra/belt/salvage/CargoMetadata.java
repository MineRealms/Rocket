package cn.minerealms.ImmersiveAstra.belt.salvage;

import net.minecraft.nbt.CompoundTag;

/** A location's anti-theft grace deadline is not part of the inventory transported to a new location. */
public final class CargoMetadata {
    private CargoMetadata(){}
    public static final String GRACE="astrathief:placement_grace_until";

    public static CompoundTag portable(CompoundTag tag){
        removeDeadline(tag,"ForgeData");
        removeDeadline(tag,"NeoForgeData");
        return tag;
    }

    private static void removeDeadline(CompoundTag tag,String key){
        if(!tag.contains(key,10))return;
        var extra=tag.getCompound(key);
        if(extra.contains(GRACE,4))extra.remove(GRACE);
        if(extra.isEmpty())tag.remove(key);
    }
}
