package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeLaw;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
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

/** Manually operated emplacement. The kit has no handheld firing action. */
public final class MountedGun extends Entity {
    // Positive elevation, negative Minecraft pitch. Low passes are covered by both weapons at 30–35°.
    static final int AA_MIN_ELEVATION = 30, FIELD_MAX_ELEVATION = 35;
    private static final EntityDataAccessor<Long> READY_AT = SynchedEntityData.defineId(MountedGun.class, EntityDataSerializers.LONG);
    private int firingUntil = -1, nextHint;
    private boolean leftBarrel;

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
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) { builder.define(READY_AT, 0L); }
    long readyAt() { return entityData.get(READY_AT); }
    int range() { return antiAir() ? AirWeapons.AA_RANGE : AirWeapons.FIELD_RANGE; }
    int pivot() { return antiAir() ? 24 : 22; }

    Vec3 nextMuzzle(Vec3 direction) {
        var tip = position().add(0, pivot() / 16.0, 0).add(direction.scale((antiAir() ? 44 : 37) / 16.0));
        if (!antiAir()) return tip;
        leftBarrel = !leftBarrel;
        return tip.add(Vec3.directionFromRotation(0, getYRot() + 90).scale((leftBarrel ? 5 : -5) / 16.0));
    }
    @Override public net.minecraft.world.phys.AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(1.7, 2.4, 1.7);
    }
    @Override public boolean isPickable() { return !isRemoved(); }
    @Override public boolean canBeCollidedWith() { return !isRemoved(); }
    @Override public PushReaction getPistonPushReaction() { return PushReaction.IGNORE; }
    @Override protected boolean canAddPassenger(Entity rider) { return !isVehicle() && (rider instanceof Player || !antiAir() && RebelCrew.operator(rider)); }
    @Override protected void positionRider(Entity rider, MoveFunction move) {
        if (!hasPassenger(rider)) return;
        Vec3 seat = position().subtract(Vec3.directionFromRotation(0, rider.getYRot()).scale(.96));
        move.accept(rider, seat.x, seat.y + .24, seat.z);
    }
    @Override protected void removePassenger(Entity rider) {
        firingUntil = -1;
        super.removePassenger(rider);
    }

    @Override public ItemStack getPickResult() {
        var stack = new ItemStack((antiAir() ? ArmoredVehicles.AA_KIT : ArmoredVehicles.FIELD_KIT).get());
        if (readyAt() > level().getGameTime()) net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, stack, this::addAdditionalSaveData);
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
        return antiAir ? -pitch >= AA_MIN_ELEVATION : -pitch <= FIELD_MAX_ELEVATION;
    }

    static Component hint(boolean aa) {
        return aa ? Component.translatable("gun.immersiveastra.aa", AA_MIN_ELEVATION, AirWeapons.AA_RANGE)
                : Component.translatable("gun.immersiveastra.field", FIELD_MAX_ELEVATION, AirWeapons.FIELD_RANGE);
    }

    private static Item ammo(boolean aa) {
        return (aa ? ArmoredVehicles.AA_ROUND : ArmoredVehicles.FIELD_ROUND).get();
    }

    static boolean consumeRound(Player player, boolean aa) {
        if (player.getAbilities().instabuild) return true;
        var item = ammo(aa);
        var bag = player.getInventory();
        var round = player.getOffhandItem();
        for (var stack : bag.items) {
            if (stack.is(item) && !stack.isEmpty()) {
                round = stack;
                break;
            }
        }
        if (round.isEmpty() || !round.is(item)) return false;
        round.shrink(1);
        bag.setChanged();
        return true;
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
        if (!antiAir() && getFirstPassenger() instanceof net.minecraft.world.entity.Mob gunner && RebelCrew.operator(gunner)) {
            if (level.getGameTime() >= readyAt() && tickCount % 4 == 0 && RebelCrew.fire(level, this, gunner))
                entityData.set(READY_AT, level.getGameTime() + AirWeapons.SHOT_TICKS);
            return;
        }
        if (!(getFirstPassenger() instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()) return;
        setYRot(player.getYRot());
        float pitch = player.getXRot();
        setXRot(antiAir() ? Mth.clamp(pitch, -90, -AA_MIN_ELEVATION)
                : Mth.clamp(pitch, -FIELD_MAX_ELEVATION, 90));
        if (tickCount > firingUntil || level.getGameTime() < readyAt()) return;
        if (!inArc(antiAir(), pitch)) {
            if (tickCount >= nextHint) {
                player.displayClientMessage(hint(antiAir()), true);
                nextHint = tickCount + 15;
            }
            return;
        }
        if (!consumeRound(player, antiAir())) {
            if (tickCount >= nextHint) {
                player.displayClientMessage(Component.translatable("gun.immersiveastra.empty",
                        ammo(antiAir()).getDescription()), true);
                nextHint = tickCount + 20;
            }
            return;
        }
        entityData.set(READY_AT, level.getGameTime() + AirWeapons.SHOT_TICKS);
        int damage = antiAir() ? 38 + random.nextInt(8) : AirWeapons.FIELD_DAMAGE;
        AirWeapons.shoot(level, this, player, player.getLookAngle(), range(), damage);
        level.gameEvent(GameEvent.PROJECTILE_SHOOT, player.position(), GameEvent.Context.of(player));
    }

    @Override protected void addAdditionalSaveData(CompoundTag tag) { tag.putLong("WeaponReady", readyAt()); }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        entityData.set(READY_AT, Math.min(level().getGameTime() + AirWeapons.SHOT_TICKS, tag.getLong("WeaponReady")));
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
            if (stack.has(net.minecraft.core.component.DataComponents.CUSTOM_DATA)) gun.readAdditionalSaveData(stack.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY).copyTag());
            var box = gun.getBoundingBox();
            if (ExchangeLaw.blockGunDeployment(level, player, context.getClickedPos(), box)
                    || !gun.supported() || !level.getWorldBorder().isWithinBounds(box) || !level.noCollision(gun, box)
                    || !level.isUnobstructed(gun) || !level.addFreshEntity(gun)) return InteractionResult.FAIL;
            if (!player.getAbilities().instabuild) stack.shrink(1);
            return InteractionResult.CONSUME;
        }

        @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flags) {
            lines.add(hint(aa));
            lines.add(Component.translatable("gun.immersiveastra.ammo", ammo(aa).getDescription()));
            lines.add(Component.translatable("gun.immersiveastra.deploy"));
        }
    }
}
