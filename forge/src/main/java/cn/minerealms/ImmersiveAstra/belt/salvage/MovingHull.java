package cn.minerealms.ImmersiveAstra.belt.salvage;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

public final class MovingHull extends MovingBase {
    public MovingHull(EntityType<?> type,Level level){super(type,level);}
    @Override protected void defineSynchedData(){
        entityData.define(DATA,new net.minecraft.nbt.CompoundTag());
        entityData.define(ROTATION,0);
    }
    @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int count,boolean teleport){
        receive(x,y,z,count);
    }
    @Override public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getAddEntityPacket(){
        return net.minecraftforge.network.NetworkHooks.getEntitySpawningPacket(this);
    }
}
