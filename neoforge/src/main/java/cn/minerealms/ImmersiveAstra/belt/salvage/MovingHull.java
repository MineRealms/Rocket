package cn.minerealms.ImmersiveAstra.belt.salvage;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

public final class MovingHull extends MovingBase {
    public MovingHull(EntityType<?> type,Level level){super(type,level);}
    @Override protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder){
        builder.define(DATA,new net.minecraft.nbt.CompoundTag());
        builder.define(ROTATION,0);
    }
    @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int count){
        receive(x,y,z,count);
    }
}
