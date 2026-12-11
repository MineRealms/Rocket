package cn.minerealms.ImmersiveAstra.bandfolk;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.IPlantable;
import net.minecraftforge.common.PlantType;
import net.minecraftforge.event.ForgeEventFactory;

public final class ZombieRaidGoal extends Goal {
    private static final int DOOR_TICKS = 65;
    private static final int PLANK_TICKS = 90;
    private static final int CROP_TICKS = 8;
    private static final TagKey<Block> CROPS = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(Bandfolk.ID, "zombie_crops"));
    private final Zombie zombie;
    private BlockPos target;
    private int nextSearch;
    private int breakTicks;
    private int breakingTicks;
    private int stage = -1;

    public ZombieRaidGoal(Zombie zombie) {
        this.zombie = zombie;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override public boolean canUse() {
        if (zombie.tickCount < nextSearch || !(zombie.level() instanceof ServerLevel level) || zombie.isInWaterOrBubble()) return false;
        nextSearch = zombie.tickCount + 15 + zombie.getRandom().nextInt(15);
        if (!ForgeEventFactory.getMobGriefingEvent(level, zombie)) return false;
        var quarry = quarry();
        if (quarry != null) {
            BlockPos obstacle = obstruction(level, quarry);
            if (obstacle == null || !inReach(level, obstacle)) return false;
            int time = breakTime(level, obstacle);
            return time >= DOOR_TICKS && choose(obstacle, time);
        }
        Vec3 forward = Vec3.directionFromRotation(0, zombie.getYHeadRot());
        for (BlockPos pos : BlockPos.withinManhattan(zombie.blockPosition(), 2, 1, 2)) {
            Vec3 offset = Vec3.atCenterOf(pos).subtract(zombie.position()).multiply(1, 0, 1);
            BlockPos base = doorBase(level, pos);
            int time = breakTime(level, base);
            if (time == 0 || !inReach(level, base)) continue;
            if (time == CROP_TICKS || forward.dot(offset) >= 0.5 * offset.horizontalDistance()) return choose(base, time);
        }
        return false;
    }

    private boolean choose(BlockPos pos, int time) {
        target = pos.immutable();
        breakTicks = time;
        return true;
    }

    @Override public void start() {
        breakingTicks = 0;
        zombie.getNavigation().stop();
    }

    @Override public boolean canContinueToUse() {
        return target != null && breakingTicks < breakTicks && canKeepBreaking((ServerLevel)zombie.level());
    }

    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override public void tick() {
        if (breakingTicks >= breakTicks) return;
        var level = (ServerLevel)zombie.level();
        var center = Vec3.atCenterOf(target);
        zombie.getLookControl().setLookAt(center.x, center.y, center.z);
        if (breakingTicks++ % 10 == 0) zombie.swing(InteractionHand.MAIN_HAND);
        int progress = Math.min(9, breakingTicks * 10 / breakTicks);
        if (breakTicks != CROP_TICKS && progress != stage) {
            level.destroyBlockProgress(zombie.getId(), target, progress);
            stage = progress;
        }
        if (breakingTicks >= breakTicks) {
            if (canKeepBreaking(level) && ForgeEventFactory.getMobGriefingEvent(level, zombie)
                    && level.destroyBlock(target, true, zombie) && breakTicks == PLANK_TICKS)
                ZombieBuiltPlanks.forget(level, target);
            clearCracks(level);
        }
    }

    @Override public void stop() {
        clearCracks((ServerLevel)zombie.level());
        target = null;
    }

    private void clearCracks(ServerLevel level) {
        if (stage == -1) return;
        level.destroyBlockProgress(zombie.getId(), target, -1);
        stage = -1;
    }

    private LivingEntity quarry() {
        var target = zombie.getTarget();
        return target != null && target.isAlive() ? target : null;
    }

    private boolean canKeepBreaking(ServerLevel level) {
        if (zombie.isInWaterOrBubble() || breakTime(level, target) != breakTicks || !inReach(level, target)) return false;
        var quarry = quarry();
        return quarry == null || breakTicks >= DOOR_TICKS && target.equals(obstruction(level, quarry));
    }

    private BlockPos obstruction(ServerLevel level, LivingEntity quarry) {
        if (zombie.distanceToSqr(quarry) > 144) return null;
        var hit = level.clip(new ClipContext(zombie.getEyePosition(), quarry.getEyePosition(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, zombie));
        return hit.getType() == HitResult.Type.BLOCK ? doorBase(level, hit.getBlockPos()) : null;
    }

    private boolean inReach(ServerLevel level, BlockPos pos) {
        var shape = level.getBlockState(pos).getShape(level, pos);
        Vec3 center = shape.isEmpty() ? Vec3.atCenterOf(pos) : Vec3.atLowerCornerOf(pos).add(shape.bounds().getCenter());
        if (zombie.distanceToSqr(center) > 2.25 * 2.25) return false;
        var hit = level.clip(new ClipContext(zombie.getEyePosition(), center,
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, zombie));
        return hit.getType() == HitResult.Type.MISS || doorBase(level, hit.getBlockPos()).equals(pos);
    }

    private static BlockPos doorBase(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return pos;
        var state = level.getBlockState(pos);
        return state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
    }

    private static int breakTime(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return 0;
        BlockState state = level.getBlockState(pos);
        if (state.hasBlockEntity() && ZombieChestOwnership.raidTarget(level, pos)) return 50;
        if (state.is(BlockTags.WOODEN_DOORS) && state.getBlock() instanceof DoorBlock && !state.getValue(DoorBlock.OPEN))
            return DOOR_TICKS;
        if (state.is(BlockTags.PLANKS) && ZombieBuiltPlanks.belongsToSettlement(level, pos)) return PLANK_TICKS;
        return isCrop(level, pos, state) ? CROP_TICKS : 0;
    }

    static boolean isCrop(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.isAir() || state.getBlock() instanceof ChestBlock || state.getDestroySpeed(level, pos) < 0) return false;
        return state.is(BlockTags.CROPS) || state.is(CROPS)
                || state.getBlock() instanceof IPlantable plant && plant.getPlantType(level, pos) == PlantType.CROP;
    }

    public static void trampleCrop(Zombie zombie, ServerLevel level) {
        BlockPos pos = zombie.blockPosition();
        if (zombie.getY() - pos.getY() > 0.75) pos = pos.above();
        if (level.hasChunkAt(pos) && isCrop(level, pos, level.getBlockState(pos))
                && ForgeEventFactory.getMobGriefingEvent(level, zombie))
            level.destroyBlock(pos, true, zombie);
    }
}
