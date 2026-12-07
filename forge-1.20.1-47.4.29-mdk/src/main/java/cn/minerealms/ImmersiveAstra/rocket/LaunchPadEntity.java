package cn.minerealms.ImmersiveAstra.rocket;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.network.NetworkHooks;

import java.util.UUID;

public class LaunchPadEntity extends Entity {
    private static final EntityDataAccessor<Boolean> RELEASED = SynchedEntityData.defineId(LaunchPadEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> ELEVATOR = SynchedEntityData.defineId(LaunchPadEntity.class, EntityDataSerializers.FLOAT);
    private UUID rocketId;
    public LaunchPadEntity(EntityType<? extends LaunchPadEntity> type, Level level) { super(type, level); noCulling=true; }
    @Override protected void defineSynchedData() { entityData.define(RELEASED,false);entityData.define(ELEVATOR,8.1f); }
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }
    @Override public boolean isPickable() { return true; }
    @Override public boolean isNoGravity() { return true; }
    @Override public AABB getBoundingBoxForCulling() { return new AABB(getX()-40,getY(),getZ()-40,getX()+40,getY()+140,getZ()+40); }
    public boolean released() { return entityData.get(RELEASED); }
    public float elevatorY(){return entityData.get(ELEVATOR);}
    @Override protected boolean canAddPassenger(Entity entity){return !released()&&entity instanceof Player&&getPassengers().isEmpty();}
    @Override protected void positionRider(Entity passenger,MoveFunction move){if(hasPassenger(passenger)){move.accept(passenger,getX()+22,getY()+elevatorY()+.15,getZ()+2);passenger.fallDistance=0;}}
    public void attach(RocketEntity rocket) { rocketId=rocket.getUUID(); }
    @Override public void tick() {
        super.tick();
        if (!level().isClientSide && rocketId!=null) {
            Entity entity=((net.minecraft.server.level.ServerLevel)level()).getEntity(rocketId);
            if(entity instanceof RocketEntity rocket){
                entityData.set(RELEASED,rocket.phase()!=MissionPhase.PAD && rocket.phase()!=MissionPhase.COUNTDOWN);
                if(getFirstPassenger() instanceof Player player){
                    entityData.set(ELEVATOR,Math.min(119.15f,elevatorY()+.35f));
                    if(elevatorY()>=119.15f)rocket.board(player);
                }else entityData.set(ELEVATOR,Math.max(8.1f,elevatorY()-.5f));
            }
        }
    }
    @Override public InteractionResult interact(Player player, InteractionHand hand) {
        if(!level().isClientSide && rocketId!=null) {
            player.startRiding(this,true);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }
    @Override protected void addAdditionalSaveData(CompoundTag t) { if(rocketId!=null)t.putUUID("Rocket",rocketId); t.putBoolean("Released",released());t.putFloat("ElevatorY",elevatorY()); }
    @Override protected void readAdditionalSaveData(CompoundTag t) { rocketId=t.hasUUID("Rocket")?t.getUUID("Rocket"):null; entityData.set(RELEASED,t.getBoolean("Released"));entityData.set(ELEVATOR,t.contains("ElevatorY")?t.getFloat("ElevatorY"):8.1f); }
}
