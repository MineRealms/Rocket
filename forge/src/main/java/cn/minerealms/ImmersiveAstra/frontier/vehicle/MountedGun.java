package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

/** Manually operated emplacement. The kit has no handheld firing action. */
public final class MountedGun extends Entity {
    private long readyAt;
    private int firingUntil = -1, nextHint;

    public MountedGun(EntityType<? extends MountedGun> type, Level level) {
        super(type, level);
        blocksBuilding = true;
        setNoGravity(true);
    }

    boolean antiAir() { return getType() == ArmoredVehicles.AA_GUN.get(); }
    private boolean supported() {
        var below = blockPosition().below();
        return level().getBlockState(below).isFaceSturdy(level(), below, Direction.UP);
    }
    @Override protected void defineSynchedData() {}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
    @Override public boolean isPickable() { return !isRemoved(); }
    @Override public boolean canBeCollidedWith() { return !isRemoved(); }
    @Override public PushReaction getPistonPushReaction() { return PushReaction.IGNORE; }
    @Override protected boolean canAddPassenger(Entity rider) { return !isVehicle() && rider instanceof Player; }
    @Override protected void positionRider(Entity rider, MoveFunction move) {
        if (!hasPassenger(rider)) return;
        Vec3 seat = position().subtract(Vec3.directionFromRotation(0, rider.getYRot()).scale(.34));
        move.accept(rider, seat.x, seat.y + .02, seat.z);
    }
    @Override protected void removePassenger(Entity rider) {
        firingUntil = -1;
        super.removePassenger(rider);
    }

    @Override public ItemStack getPickResult() {
        var stack = new ItemStack((antiAir() ? ArmoredVehicles.AA_KIT : ArmoredVehicles.FIELD_KIT).get());
        if (readyAt > level().getGameTime()) addAdditionalSaveData(stack.getOrCreateTag());
        return stack;
    }

    @Override public InteractionResult interact(Player player, InteractionHand hand) {
        if (isRemoved() || player.isSpectator() || isVehicle() || hand != InteractionHand.MAIN_HAND)
            return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (player.isShiftKeyDown() && player.getMainHandItem().isEmpty()) {
            if (!player.mayBuild() || !level().mayInteract(player, blockPosition())) return InteractionResult.FAIL;
            var kit = getPickResult();
            discard();
            if (!player.addItem(kit)) player.drop(kit, false);
        } else {
            if (!player.startRiding(this)) return InteractionResult.FAIL;
            player.stopUsingItem();
            player.displayClientMessage(hint(antiAir()), true);
        }
        return InteractionResult.CONSUME;
    }

    static boolean inArc(boolean antiAir, float pitch) {
        if (!Float.isFinite(pitch) || Math.abs(pitch) > 90) return false;
        return antiAir ? pitch < -45 : pitch >= -45;
    }

    static Component hint(boolean aa) {
        return Component.translatable(aa ? "gun.immersiveastra.aa" : "gun.immersiveastra.field");
    }

    void controls(ServerPlayer player, int flags) {
        if (getFirstPassenger() != player || !player.isAlive() || player.isSpectator()) return;
        firingUntil = (flags & Aircraft.FIRE) != 0 ? tickCount + 10 : -1;
    }

    @Override public void tick() {
        super.tick();
        setDeltaMovement(Vec3.ZERO);
        if (!(level() instanceof ServerLevel level)) return;
        if (!supported()) {
            if (level.getGameRules().getBoolean(GameRules.RULE_DOENTITYDROPS)) spawnAtLocation(getPickResult());
            discard();
            return;
        }
        if (!(getFirstPassenger() instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()) return;
        setYRot(player.getYRot());
        float pitch = player.getXRot();
        setXRot(antiAir() ? Mth.clamp(pitch, -90, -45) : Mth.clamp(pitch, -45, 90));
        if (tickCount > firingUntil || level.getGameTime() < readyAt) return;
        if (!inArc(antiAir(), pitch)) {
            if (tickCount >= nextHint) {
                player.displayClientMessage(hint(antiAir()), true);
                nextHint = tickCount + 15;
            }
            return;
        }
        readyAt = level.getGameTime() + 4;
        int damage = antiAir() ? 38 + random.nextInt(8) : 18;
        AirWeapons.shoot(level, this, player, player.getLookAngle(), antiAir() ? 128 : 64, damage);
        level.gameEvent(GameEvent.PROJECTILE_SHOOT, player.position(), GameEvent.Context.of(player));
    }

    @Override protected void addAdditionalSaveData(CompoundTag tag) { tag.putLong("WeaponReady", readyAt); }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        readyAt = Math.min(level().getGameTime() + 4, tag.getLong("WeaponReady"));
    }

    static final class Kit extends Item {
        private final boolean aa;
        Kit(boolean aa) { super(new Properties().stacksTo(1)); this.aa = aa; }

        @Override public InteractionResult useOn(UseOnContext context) {
            var player = context.getPlayer();
            var pad = context.getClickedPos().above();
            var stack = context.getItemInHand();
            if (player == null || player.isSpectator() || context.getClickedFace() != Direction.UP
                    || !player.mayUseItemAt(pad, Direction.UP, stack) || !context.getLevel().mayInteract(player, pad))
                return InteractionResult.FAIL;
            if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
            var gun = (aa ? ArmoredVehicles.AA_GUN : ArmoredVehicles.FIELD_GUN).get().create(level);
            if (gun == null) return InteractionResult.FAIL;
            gun.moveTo(pad, player.getYRot(), aa ? -60 : 0);
            if (stack.hasTag()) gun.readAdditionalSaveData(stack.getTag());
            var box = gun.getBoundingBox();
            if (!gun.supported() || !level.getWorldBorder().isWithinBounds(box) || !level.noCollision(gun, box)
                    || !level.isUnobstructed(gun) || !level.addFreshEntity(gun)) return InteractionResult.FAIL;
            if (!player.getAbilities().instabuild) stack.shrink(1);
            return InteractionResult.CONSUME;
        }

        @Override public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flags) {
            lines.add(hint(aa));
            lines.add(Component.translatable("gun.immersiveastra.deploy"));
        }
    }
}
