package cn.minerealms.ImmersiveAstra.hv;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.network.NetworkHooks;

/** Visual pad anchor; the GT structure and hatches remain real blocks. */
public final class HvPadEntity extends Entity {
    private static final EntityDataAccessor<CompoundTag> STATE=SynchedEntityData.defineId(HvPadEntity.class,EntityDataSerializers.COMPOUND_TAG);
    public HvPadEntity(EntityType<? extends HvPadEntity> type,Level level){super(type,level);setNoGravity(true);noPhysics=true;}
    @Override protected void defineSynchedData(){entityData.define(STATE,new CompoundTag());}
    public void configure(HvVehicle vehicle,BlockPos controller,float yaw){CompoundTag t=new CompoundTag();t.putString("Vehicle",vehicle.name());t.putLong("Controller",controller.asLong());t.putBoolean("Active",true);t.putFloat("Yaw",yaw);entityData.set(STATE,t);}
    public void retract(boolean value){CompoundTag t=state().copy();t.putBoolean("Retract",value);entityData.set(STATE,t);}
    public void activate(boolean value){CompoundTag t=state().copy();t.putBoolean("Active",value);entityData.set(STATE,t);if(!value){cn.minerealms.ImmersiveAstra.launch.SiteMasks.remove(level(),getUUID());cn.minerealms.ImmersiveAstra.launch.physics.LaunchCollisions.remove(this);}}
    public CompoundTag state(){return entityData.get(STATE);}
    public HvVehicle vehicle(){return state().getString("Vehicle").equals("C20")?HvVehicle.C20:state().getString("Vehicle").equals("L10")?HvVehicle.L10:HvVehicle.P01;}
    @Override public void tick(){
        super.tick();HvMeshData.pad(this);
        boolean fitted=state().getBoolean("Active")&&HvMeshData.padReady(this,vehicle());
        boolean changed=fitted?cn.minerealms.ImmersiveAstra.launch.SiteMasks.activateHv(level(),getUUID(),BlockPos.of(state().getLong("Controller")),net.minecraft.core.Direction.fromYRot(state().getFloat("Yaw")),vehicle())
                :cn.minerealms.ImmersiveAstra.launch.SiteMasks.remove(level(),getUUID());
        if(changed&&level().isClientSide){
            BlockPos origin=BlockPos.of(state().getLong("Controller"));level().sendBlockUpdated(origin,level().getBlockState(origin),level().getBlockState(origin),8);
            // Rebuild only this foundation's render chunks after its mask changes.
            ClientRebuild.request(level(),origin,vehicle().foundationWidth());
        }
    }
    @Override public void remove(RemovalReason reason){cn.minerealms.ImmersiveAstra.launch.SiteMasks.remove(level(),getUUID());cn.minerealms.ImmersiveAstra.launch.physics.LaunchCollisions.remove(this);super.remove(reason);}
    private static final class ClientRebuild {
        static void request(Level level,BlockPos controller,int width){
            if(level.isClientSide)net.minecraft.client.Minecraft.getInstance().levelRenderer.setBlocksDirty(controller.getX()-width,controller.getY()-2,controller.getZ()-width,controller.getX()+width,controller.getY()+5,controller.getZ()+width);
        }
    }
    @Override public boolean isPickable(){return false;}
    @Override public boolean isInvulnerableTo(net.minecraft.world.damagesource.DamageSource source){return true;}
    @Override public AABB getBoundingBoxForCulling(){return new AABB(position().add(-18,0,-18),position().add(18,60,18));}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(){return NetworkHooks.getEntitySpawningPacket(this);}
    @Override protected void addAdditionalSaveData(CompoundTag tag){tag.put("State",state().copy());}
    @Override protected void readAdditionalSaveData(CompoundTag tag){entityData.set(STATE,tag.getCompound("State"));}
}
