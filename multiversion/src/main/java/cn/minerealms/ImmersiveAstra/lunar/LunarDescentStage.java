package cn.minerealms.ImmersiveAstra.lunar;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/** The expended landing stage remains at the landing site; it carries no reusable fuel. */
public final class LunarDescentStage extends Entity {
    public LunarDescentStage(EntityType<? extends LunarDescentStage> type,Level level){super(type,level);setNoGravity(true);noPhysics=true;}
    @Override protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder){}
    @Override public void tick(){super.tick();}
    @Override public boolean isPickable(){return true;}
    @Override protected void addAdditionalSaveData(CompoundTag t){}
    @Override protected void readAdditionalSaveData(CompoundTag t){}
}
