package cn.minerealms.ImmersiveAstra.hv;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** A single-seat vessel with IV thaumic and starlight drive channels. */
public final class AlfheimSkiff extends Entity {
    static final float WIDTH = 1.6f;
    static final float HEIGHT = .8f;
    private static final int MAX_CHARGES = 2;
    private UUID pilot;
    private int charges;

    public AlfheimSkiff(EntityType<? extends AlfheimSkiff> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    @Override protected void defineSynchedData() {}
    @Override public boolean isPickable() { return true; }
    @Override protected boolean canAddPassenger(Entity rider) {
        return getPassengers().isEmpty() && rider instanceof Player player && (level().isClientSide || owns(player));
    }
    @Override protected void positionRider(Entity rider, MoveFunction move) {
        if (hasPassenger(rider)) move.accept(rider, getX(), getY() + .55, getZ());
    }
    @Override public boolean isInvulnerableTo(net.minecraft.world.damagesource.DamageSource source) { return true; }
    @Override public boolean isPushable() { return false; }
    @Override public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getAddEntityPacket() {
        return net.minecraftforge.network.NetworkHooks.getEntitySpawningPacket(this);
    }

    private boolean owns(Player player) { return player.getUUID().equals(pilot); }

    boolean canPilot(ServerPlayer player) {
        return owns(player) && !isRemoved() && player.getVehicle() == this && getFirstPassenger() == player;
    }

    boolean charged() { return charges > 0; }

    @Override public InteractionResult interact(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer rider)) return InteractionResult.SUCCESS;
        if (!owns(rider) || rider.isSpectator()) return result(rider, "owner");
        ItemStack stack = rider.getItemInHand(hand);
        if (stack.is(ArcaneContent.ALFHEIM_CHARGE.get())) {
            if (charges == MAX_CHARGES) return result(rider, "full");
            if (!rider.getAbilities().instabuild) stack.shrink(1);
            charges++;
            AlfheimTravel.message(rider, "charged", charges, MAX_CHARGES);
        } else if (rider.isShiftKeyDown()) {
            if (isVehicle()) return InteractionResult.FAIL;
            var packed = new ItemStack(ArcaneContent.ALFHEIM_SKIFF_ITEM.get());
            if (!rider.getInventory().add(packed)) return result(rider, "inventory");
            discard();
        } else {
            if (rider.isPassenger() || !rider.startRiding(this)) return InteractionResult.FAIL;
            AlfheimTravel.message(rider, "aboard", charges, MAX_CHARGES);
        }
        return InteractionResult.CONSUME;
    }

    private static InteractionResult result(ServerPlayer player, String key) {
        AlfheimTravel.message(player, key);
        return InteractionResult.FAIL;
    }

    AlfheimSkiff stageArrival(ServerLevel target, Vec3 location) {
        if (target.getEntity(getUUID()) != null || !charged()) return null;
        if (!(getType().create(target) instanceof AlfheimSkiff skiff)) return null;
        skiff.setUUID(getUUID());
        skiff.pilot = pilot;
        skiff.charges = charges - 1;
        skiff.moveTo(location.x, location.y, location.z, getYRot(), 0);
        return target.addFreshEntity(skiff) ? skiff : null;
    }

    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        if (pilot != null) tag.putUUID("Pilot", pilot);
        tag.putInt("Charges", charges);
    }

    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        pilot = tag.hasUUID("Pilot") ? tag.getUUID("Pilot") : null;
        charges = Math.max(0, Math.min(MAX_CHARGES, tag.getInt("Charges")));
    }

    public static final class Kit extends Item {
        public Kit() { super(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)); }

        @Override public InteractionResult useOn(UseOnContext context) {
            if (!(context.getPlayer() instanceof ServerPlayer player)) return InteractionResult.SUCCESS;
            if (!AlfheimTravel.availableDimension(player.serverLevel())) return result(player, "unavailable");
            if (!player.mayBuild() || player.isPassenger() || player.isSpectator()) return InteractionResult.FAIL;
            BlockPos feet = context.getClickedPos().relative(context.getClickedFace());
            Vec3 point = Vec3.atBottomCenterOf(feet);
            if (!player.serverLevel().mayInteract(player, feet) || !AlfheimLanding.safeSkiff(player.serverLevel(), player, point))
                return result(player, "room");
            var skiff = ArcaneContent.ALFHEIM_SKIFF.get().create(player.serverLevel());
            if (skiff == null) return InteractionResult.FAIL;
            skiff.pilot = player.getUUID();
            skiff.moveTo(point.x, point.y, point.z, player.getYRot(), 0);
            if (!player.serverLevel().addFreshEntity(skiff)) return InteractionResult.FAIL;
            if (!player.getAbilities().instabuild) context.getItemInHand().shrink(1);
            return InteractionResult.CONSUME;
        }
    }
}
