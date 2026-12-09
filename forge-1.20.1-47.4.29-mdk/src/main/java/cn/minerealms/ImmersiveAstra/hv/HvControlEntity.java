package cn.minerealms.ImmersiveAstra.hv;

import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkHooks;

/** Pickable lift stations and cabin hatch; their geometry belongs to the parent mesh. */
public final class HvControlEntity extends Entity {
    private static final EntityDataAccessor<CompoundTag> DATA = SynchedEntityData.defineId(
            HvControlEntity.class, EntityDataSerializers.COMPOUND_TAG);

    public HvControlEntity(EntityType<? extends HvControlEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        setInvulnerable(true);
    }

    @Override
    protected void defineSynchedData() {
        CompoundTag data = new CompoundTag();
        data.putInt("ParentId", -1);
        data.putInt("Role", -1);
        entityData.define(DATA, data);
    }

    public void configure(Entity parent, int role) {
        CompoundTag data = new CompoundTag();
        data.putUUID("Parent", parent.getUUID());
        data.putInt("ParentId", parent.getId());
        data.putInt("Role", role);
        entityData.set(DATA, data);
        if (validParent(parent)) follow(parent);
    }

    @Nullable
    public UUID parentUuid() {
        CompoundTag data = entityData.get(DATA);
        return data.hasUUID("Parent") ? data.getUUID("Parent") : null;
    }

    public int role() {
        return entityData.get(DATA).getInt("Role");
    }

    private Entity parent() {
        UUID uuid = parentUuid();
        if (uuid == null) return null;
        Entity parent = level() instanceof ServerLevel server
                ? server.getEntity(uuid) : level().getEntity(entityData.get(DATA).getInt("ParentId"));
        return parent != null && uuid.equals(parent.getUUID()) ? parent : null;
    }

    private boolean validParent(Entity parent) {
        if (parent == null || !parent.isAlive()) return false;
        int role = role();
        if (role >= 0 && role <= 2 && parent instanceof HvPadEntity pad) {
            return pad.vehicle() == HvVehicle.C20 && pad.state().getBoolean("Active");
        }
        return role == 3 && parent instanceof HvRocketEntity rocket
                && rocket.vehicle() == HvVehicle.C20 && rocket.boardingOpen();
    }

    private void follow(Entity parent) {
        if (parent instanceof HvPadEntity pad) setPos(pad.controlPosition(role()));
        else if (parent instanceof HvRocketEntity rocket) setPos(rocket.hatchPosition());
    }

    @Override
    public void tick() {
        super.tick();
        Entity parent = parent();
        if (validParent(parent)) {
            if (!level().isClientSide && entityData.get(DATA).getInt("ParentId") != parent.getId()) {
                CompoundTag data = entityData.get(DATA).copy();
                data.putInt("ParentId", parent.getId());
                entityData.set(DATA, data);
            }
            follow(parent);
        } else if (!level().isClientSide && tickCount > 40) {
            discard();
        }
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || player.distanceToSqr(this) > 25
                || !isAlive() || !player.isAlive() || player.isSpectator() || player.isPassenger()) {
            return InteractionResult.PASS;
        }
        Entity parent = parent();
        if (!validParent(parent)) return InteractionResult.FAIL;
        if (level().isClientSide) return InteractionResult.sidedSuccess(true);
        boolean accepted = parent instanceof HvPadEntity pad
                ? pad.requestLift(player, role()) : ((HvRocketEntity) parent).board(player);
        if (!accepted && parent instanceof HvPadEntity) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("immersiveastra.ground.lift_blocked"), true);
        }
        return accepted ? InteractionResult.sidedSuccess(false) : InteractionResult.FAIL;
    }

    @Override public boolean isPickable() { return true; }
    @Override public boolean isNoGravity() { return true; }
    @Override public boolean isInvulnerableTo(DamageSource source) { return true; }
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
}
