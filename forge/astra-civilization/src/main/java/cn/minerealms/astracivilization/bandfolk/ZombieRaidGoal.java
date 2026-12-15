package cn.minerealms.astracivilization.bandfolk;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.IPlantable;
import net.minecraftforge.common.PlantType;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;

public final class ZombieRaidGoal extends Goal {
    private static final int LOST_SIGHT_TICKS = 40;
    private enum RaidBlock {
        CHEST(1, 20), DOOR(1, 24), PLANK(2, 32), CROP(2, 4);

        final int priority, ticks;
        RaidBlock(int priority, int ticks) {
            this.priority = priority;
            this.ticks = ticks;
        }
    }
    private static final TagKey<Block> CROPS = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(Bandfolk.ID, "zombie_crops"));
    private final Zombie zombie;
    private BlockPos target;
    private RaidBlock material;
    private Block targetBlock;
    private Path approach;
    private int approachDeadline;
    private LivingEntity focus;
    private int lastSeen;
    private int nextSearch;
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
            var hit = obstruction(level, quarry);
            if (hit == null) return false;
            BlockPos obstacle = doorBase(level, hit.getBlockPos());
            RaidBlock kind = raidBlock(level, obstacle);
            if (inReach(level, obstacle)) return choose(level, obstacle, kind);
            if (kind != RaidBlock.DOOR) return false;
            Direction side = hit.getDirection();
            if (!side.getAxis().isHorizontal()) {
                var towardZombie = zombie.position().subtract(Vec3.atCenterOf(obstacle));
                side = Direction.getNearest(towardZombie.x, 0, towardZombie.z);
            }
            var navigation = zombie.getNavigation();
            BlockPos stand = obstacle.relative(side);
            var path = navigation.createPath(stand, 0);
            if ((path == null || !path.canReach()) && hit.getBlockPos().getY() > obstacle.getY())
                path = navigation.createPath(stand.above(), 0);
            if (path == null || !path.canReach()) return false;
            approach = path;
            return choose(level, obstacle, kind);
        }
        Vec3 forward = Vec3.directionFromRotation(0, zombie.getYHeadRot());
        BlockPos best = null;
        RaidBlock bestKind = null;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (BlockPos pos : BlockPos.withinManhattan(zombie.blockPosition(), 2, 1, 2)) {
            Vec3 offset = Vec3.atCenterOf(pos).subtract(zombie.position()).multiply(1, 0, 1);
            if (forward.dot(offset) < 0.5 * offset.horizontalDistance()) continue;
            BlockPos base = doorBase(level, pos);
            RaidBlock kind = raidBlock(level, base);
            if (kind == null || kind.priority == 1 && ZombieChestOwnership.newlyPlaced(level, base)) continue;
            double distance = base.distToCenterSqr(zombie.position());
            if (bestKind != null && (kind.priority > bestKind.priority
                    || kind.priority == bestKind.priority && distance >= bestDistance)) continue;
            if (!inReach(level, base)) continue;
            best = base.immutable();
            bestKind = kind;
            bestDistance = distance;
        }
        return best != null && choose(level, best, bestKind);
    }

    private boolean choose(ServerLevel level, BlockPos pos, RaidBlock kind) {
        target = pos.immutable();
        targetBlock = level.getBlockState(target).getBlock();
        material = kind;
        return true;
    }

    @Override public void start() {
        breakingTicks = 0;
        if (approach == null) {
            zombie.getNavigation().stop();
            return;
        }
        approachDeadline = zombie.tickCount + 80;
        zombie.getNavigation().moveTo(approach, 1.15);
    }

    @Override public boolean canContinueToUse() {
        if (target == null || breakingTicks >= material.ticks) return false;
        var level = (ServerLevel)zombie.level();
        if (!targetStillPresent(level)) return false;
        return inReach(level, target) || approach != null && quarry() != null
                && zombie.tickCount < approachDeadline && !zombie.getNavigation().isDone();
    }

    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override public void tick() {
        if (breakingTicks >= material.ticks) return;
        var level = (ServerLevel)zombie.level();
        var center = Vec3.atCenterOf(target);
        zombie.getLookControl().setLookAt(center.x, center.y, center.z);
        if (approach != null) {
            if (!inReach(level, target)) return;
            zombie.getNavigation().stop();
            approach = null;
        }
        if (breakingTicks++ % 10 == 0) zombie.swing(InteractionHand.MAIN_HAND);
        int progress = Math.min(9, breakingTicks * 10 / material.ticks);
        if (material != RaidBlock.CROP && progress != stage) {
            level.destroyBlockProgress(zombie.getId(), target, progress);
            stage = progress;
        }
        if (breakingTicks >= material.ticks) {
            if (targetStillPresent(level) && inReach(level, target) && ForgeEventFactory.getMobGriefingEvent(level, zombie)
                    && level.destroyBlock(target, true, zombie)) {
                if (material == RaidBlock.PLANK) ZombieBuiltPlanks.forget(level, target);
                if (focus != null && focus == quarry()) lastSeen = zombie.tickCount;
            }
            nextSearch = zombie.tickCount + 2;
            clearCracks(level);
        }
    }

    @Override public void stop() {
        clearCracks((ServerLevel)zombie.level());
        if (approach != null) zombie.getNavigation().stop();
        approach = null;
        target = null;
    }

    private void clearCracks(ServerLevel level) {
        if (stage == -1) return;
        level.destroyBlockProgress(zombie.getId(), target, -1);
        stage = -1;
    }

    private LivingEntity quarry() {
        var victim = zombie.getTarget();
        return validQuarry(victim) ? victim : null;
    }

    private boolean validQuarry(LivingEntity victim) {
        if (victim == null || !victim.isAlive() || victim.level() != zombie.level() || !zombie.canAttack(victim)
                || victim instanceof Player player && (player.isCreative() || player.isSpectator())) return false;
        double range = zombie.getAttributeValue(Attributes.FOLLOW_RANGE);
        return zombie.distanceToSqr(victim) <= range * range;
    }

    private LivingEntity recordQuarry() {
        var victim = quarry();
        if (victim != focus) {
            focus = victim;
            lastSeen = zombie.tickCount;
        }
        return victim;
    }

    public void trackTarget() {
        var victim = recordQuarry();
        if (victim == null) {
            if (zombie.getTarget() != null) stopPursuit();
            return;
        }
        if ((zombie.tickCount + zombie.getId()) % 4 == 0 && zombie.hasLineOfSight(victim)) lastSeen = zombie.tickCount;
        if (zombie.tickCount - lastSeen >= LOST_SIGHT_TICKS && !canContinueToUse()) {
            if (zombie.hasLineOfSight(victim)) lastSeen = zombie.tickCount;
            else stopPursuit();
        }
    }

    private void stopPursuit() {
        // A running vanilla target goal otherwise restores its cached target on its next tick.
        zombie.targetSelector.getRunningGoals().filter(goal -> goal.getFlags().contains(Flag.TARGET))
                .forEach(WrappedGoal::stop);
        if (zombie.getTarget() != null) zombie.setTarget(null);
    }

    static void keepCurrentTarget(LivingChangeTargetEvent event) {
        if (!(event.getEntity() instanceof Zombie zombie) || zombie instanceof ZombifiedPiglin
                || !(zombie.level() instanceof ServerLevel) || zombie.isNoAi()
                || zombie.getPersistentData().getLong("immersiveastra:mind_control_until") > zombie.level().getGameTime()
                || event.getNewTarget() == zombie.getTarget()) return;
        for (var wrapped : zombie.goalSelector.getAvailableGoals()) {
            if (wrapped.getGoal() instanceof ZombieRaidGoal raid
                    && (event.getNewTarget() != null && wrapped.isRunning() && raid.canContinueToUse()
                    || raid.recordQuarry() != null && zombie.tickCount - raid.lastSeen < LOST_SIGHT_TICKS)) {
                event.setCanceled(true);
                return;
            }
        }
    }

    private boolean targetStillPresent(ServerLevel level) {
        return !zombie.isInWaterOrBubble() && level.hasChunkAt(target)
                && level.getBlockState(target).is(targetBlock) && raidBlock(level, target) == material;
    }

    private BlockHitResult obstruction(ServerLevel level, LivingEntity quarry) {
        if (zombie.distanceToSqr(quarry) > 144) return null;
        var hit = level.clip(new ClipContext(zombie.getEyePosition(), quarry.getEyePosition(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, zombie));
        if (hit.getType() == HitResult.Type.BLOCK) {
            var kind = raidBlock(level, doorBase(level, hit.getBlockPos()));
            if (kind != null && kind != RaidBlock.CROP) return hit;
        }
        // Eyes can see past a short doorway while the body still collides with the door.
        var body = level.clip(new ClipContext(zombie.position().add(0, zombie.getBbHeight() * 0.25, 0),
                quarry.position().add(0, quarry.getBbHeight() * 0.25, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, zombie));
        return body.getType() == HitResult.Type.BLOCK && raidBlock(level, doorBase(level, body.getBlockPos())) == RaidBlock.DOOR
                ? body : null;
    }

    private static Vec3 torso(LivingEntity entity) {
        return entity.position().add(0, entity.getBbHeight() * 0.5, 0);
    }

    private boolean inReach(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        var shape = state.getShape(level, pos);
        Vec3 center = shape.isEmpty() ? Vec3.atCenterOf(pos) : Vec3.atLowerCornerOf(pos).add(shape.bounds().getCenter());
        boolean nearBase = zombie.distanceToSqr(center) <= 2.25 * 2.25;
        if (nearBase && touchesBlock(level, pos, zombie.getEyePosition(), center)) return true;
        if (!state.is(BlockTags.WOODEN_DOORS)) return false;
        var body = torso(zombie);
        if (nearBase && touchesBlock(level, pos, body, center)) return true;
        var upper = center.add(0, 1, 0);
        return level.getBlockState(pos.above()).is(state.getBlock()) && body.distanceToSqr(upper) <= 2.25 * 2.25
                && (touchesBlock(level, pos, body, upper) || touchesBlock(level, pos, zombie.getEyePosition(), upper));
    }

    private boolean touchesBlock(ServerLevel level, BlockPos pos, Vec3 from, Vec3 to) {
        var hit = level.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, zombie));
        return hit.getType() == HitResult.Type.MISS || doorBase(level, hit.getBlockPos()).equals(pos);
    }

    private static BlockPos doorBase(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return pos;
        var state = level.getBlockState(pos);
        return state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
    }

    private static RaidBlock raidBlock(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return null;
        BlockState state = level.getBlockState(pos);
        if (state.hasBlockEntity() && ZombieChestOwnership.raidTarget(level, pos)) return RaidBlock.CHEST;
        if (state.is(BlockTags.WOODEN_DOORS) && state.getBlock() instanceof DoorBlock && !state.getValue(DoorBlock.OPEN))
            return RaidBlock.DOOR;
        if (state.is(BlockTags.PLANKS) && ZombieBuiltPlanks.belongsToSettlement(level, pos)) return RaidBlock.PLANK;
        return isCrop(level, pos, state) ? RaidBlock.CROP : null;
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
