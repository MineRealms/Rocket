package cn.minerealms.ImmersiveAstra.station.interior;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Temporary, invisible passenger mount anchored to the chair at its seat cushion. */
abstract class HabitatSeatBase extends Entity {
    private static final double SEAT_Y = 7.0 / 16;
    // The vanilla rider model's hips sit 12 model pixels above its origin.
    private static final double HIP_OFFSET = 12.0 / 16;
    private Vec3 entry;

    HabitatSeatBase(EntityType<?> type, Level level) {
        super(type, level);
        setNoGravity(true);
        noPhysics = true;
    }

    static boolean sit(ServerLevel level, BlockState state, BlockPos chair, Player player) {
        var facing = state.getValue(HabitatFurniture.FACING);
        if (!level.getEntitiesOfClass(HabitatSeatBase.class, new AABB(chair), mount -> mount.blockPosition().equals(chair)).isEmpty()
                || findExit(level, chair, facing, player) == null) return false;
        HabitatSeatBase mount = new HabitatSeat(HabitatFurnitureRegistration.SEAT.get(), level);
        double back = -1.0 / 16;
        mount.moveTo(chair.getX() + 0.5 + facing.getStepX() * back, chair.getY() + SEAT_Y,
                chair.getZ() + 0.5 + facing.getStepZ() * back, facing.toYRot(), 0);
        mount.entry = player.position();
        if (!level.addFreshEntity(mount)) return false;
        if (player.startRiding(mount, true)) return true;
        mount.discard();
        return false;
    }

    @Override protected boolean canAddPassenger(Entity entity) {
        return entity instanceof Player && !isVehicle();
    }

    @Override protected void addPassenger(Entity rider) {
        super.addPassenger(rider);
        rider.setYRot(getYRot());
        rider.setYHeadRot(getYRot());
        rider.setYBodyRot(getYRot());
    }

    @Override public void tick() {
        super.tick();
        if (!level().isClientSide) {
            var state = level().getBlockState(blockPosition());
            if (!isVehicle() || !state.is(HabitatFurnitureRegistration.CHAIR.get())
                    || state.getValue(HabitatFurniture.FACING) != getDirection()) {
                ejectPassengers();
                discard();
            }
        }
    }

    @Override protected void positionRider(Entity rider, MoveFunction move) {
        if (hasPassenger(rider)) {
            move.accept(rider, getX(), getY() - HIP_OFFSET, getZ());
            rider.fallDistance = 0;
        }
    }

    @Override public Vec3 getDismountLocationForPassenger(LivingEntity rider) {
        BlockPos chair = blockPosition();
        Vec3 safe = findExit(level(), chair, getDirection(), rider);
        if (safe != null) return safe;
        if (entry != null && !BlockPos.containing(entry).equals(chair)
                && level().hasChunkAt(BlockPos.containing(entry))
                && level().getWorldBorder().isWithinBounds(BlockPos.containing(entry))
                && DismountHelper.canDismountTo(level(), entry, rider, net.minecraft.world.entity.Pose.STANDING)) return entry;
        return super.getDismountLocationForPassenger(rider);
    }

    private static Vec3 findExit(Level level, BlockPos chair, Direction facing, LivingEntity rider) {
        for (int dy : new int[] {0, 1, -1}) {
            for (int[] offset : DismountHelper.offsetsForDirection(facing)) {
                var cell = chair.offset(offset[0], dy, offset[1]);
                if (!level.hasChunkAt(cell) || !level.getWorldBorder().isWithinBounds(cell)) continue;
                var safe = DismountHelper.findSafeDismountLocation(rider.getType(), level, cell, true);
                if (safe != null) return safe;
            }
        }
        var above = chair.above();
        return DismountHelper.findSafeDismountLocation(rider.getType(), level, above, true);
    }

    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
}
