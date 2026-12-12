package cn.minerealms.ImmersiveAstra.rocket;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkHooks;
import java.util.UUID;

/** Pickable doorway; the spacecraft's broad phase is not an interaction volume. */
public final class RocketHatchEntity extends Entity {
    private static final EntityDataAccessor<Integer> PARENT=SynchedEntityData.defineId(RocketHatchEntity.class,EntityDataSerializers.INT);
    private UUID parent;
    public RocketHatchEntity(EntityType<? extends RocketHatchEntity> type,Level level) { super(type,level); }
    @Override protected void defineSynchedData() { entityData.define(PARENT,-1); }
    public void follow(RocketEntity craft) { parent=craft.getUUID();entityData.set(PARENT,craft.getId());setPos(craft.localToWorld(RocketEntity.HATCH)); }
    @Override public boolean isPickable() { return true; }
    @Override public boolean isNoGravity() { return true; }
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }
    @Override public void tick() {
        super.tick();
        Entity entity=level() instanceof ServerLevel server&&parent!=null?server.getEntity(parent):level().getEntity(entityData.get(PARENT));
        if(entity instanceof RocketEntity craft&&!craft.isRemoved()&&(craft.phase()==MissionPhase.PAD||craft.phase()==MissionPhase.LANDED))follow(craft);
        else if(!level().isClientSide)discard();
    }
    @Override public InteractionResult interact(Player player,InteractionHand hand) {
        if(hand!=InteractionHand.MAIN_HAND||player.distanceToSqr(this)>25)return InteractionResult.PASS;
        if(level() instanceof ServerLevel server&&parent!=null&&server.getEntity(parent) instanceof RocketEntity craft)craft.board(player);
        return InteractionResult.sidedSuccess(level().isClientSide);
    }
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
}
