package cn.minerealms.ImmersiveAstra.lunar;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkHooks;

/** The expended landing stage remains at the landing site; it carries no reusable fuel. */
public final class LunarDescentStage extends Entity {
    public LunarDescentStage(EntityType<? extends LunarDescentStage> type,Level level){super(type,level);setNoGravity(true);noPhysics=true;}
    @Override protected void defineSynchedData(){}
    @Override public void tick(){super.tick();LunarMeshData.collision(this,false,true,false);}
    @Override public boolean isPickable(){return true;}
    @Override public boolean isInvulnerableTo(net.minecraft.world.damagesource.DamageSource source){return true;}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(){return NetworkHooks.getEntitySpawningPacket(this);}
    @Override protected void addAdditionalSaveData(CompoundTag t){}
    @Override protected void readAdditionalSaveData(CompoundTag t){}
}
