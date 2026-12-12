package cn.minerealms.astrathief;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;

final class ThiefEscapeGoal extends Goal {
    private static final double FLEE_SPEED = 1.35;
    private static final int REPLAN_TICKS = 12;
    private static final int MAX_CLIMB_HEIGHT = 8;
    private static final int SHELTER_REPLAN_TICKS = 24;
    private static final double MIN_LOOT_DISTANCE_SQUARED = 100;
    private static final int[] ESCAPE_HEIGHTS = {0, 1, -1, 2, -2};
    private static final int[] SHELTER_RADII = {4, 8, 12, 16, 20};
    private final ThiefEntity thief;
    private final PathNavigation navigation;
    private int nextPlan;
    @Nullable private Vec3 lastThreat;
    @Nullable private BlockPos darkTarget;
    private boolean seekingShelter;
    @Nullable private Climb climb;
    @Nullable private Dig dig;

    ThiefEscapeGoal(ThiefEntity thief) {
        this.thief = thief;
        navigation = thief.getNavigation();
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override public boolean canUse() {
        return thief.danger() != null || thief.lootEscapeOrigin() != null;
    }

    @Override public boolean canContinueToUse() {
        return climb != null || !navigation.isDone() || canUse();
    }

    @Override public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override public void start() {
        navigation.stop();
        nextPlan = 0;
    }

    @Override public void stop() {
        navigation.stop();
        finishClimb();
        finishDig();
        lastThreat = null;
        darkTarget = null;
        seekingShelter = false;
    }

    @Override public void tick() {
        if (!(thief.level() instanceof ServerLevel level)) return;
        if (climb != null) {
            climbTick(level);
            return;
        }
        var threat = thief.danger();
        var theft = thief.lootEscapeOrigin();
        if (threat == null && theft == null) {
            finishDig();
            return;
        }
        boolean seekDarkness = threat == null;
        Vec3 reference = seekDarkness ? Vec3.atBottomCenterOf(theft) : threat;
        if (seekDarkness && outsideTheftSite(thief.position(), theft) && darkAt(level, thief.blockPosition())
                && walkable(level, thief.blockPosition())) {
            thief.reachLootShelter();
            navigation.stop();
            finishDig();
            return;
        }
        if (dig != null) {
            digTick(level);
            return;
        }
        boolean changedMode = seekingShelter != seekDarkness;
        if (!changedMode && thief.tickCount < nextPlan) return;
        if (!changedMode && !navigation.isDone() && lastThreat != null && lastThreat.distanceToSqr(reference) < 9
                && (darkTarget == null || darkAt(level, darkTarget))) return;
        nextPlan = thief.tickCount + (seekDarkness ? SHELTER_REPLAN_TICKS : REPLAN_TICKS);
        seekingShelter = seekDarkness;
        lastThreat = reference;

        Path best = seekDarkness ? pickDarkRoute(level, theft) : null;
        darkTarget = best == null ? null : best.getTarget();
        if (best == null) best = pickGroundRoute(level, reference, seekDarkness);
        if (best != null) {
            navigation.moveTo(best, FLEE_SPEED);
        } else if (navigation.isDone() || changedMode) {
            navigation.stop();
            var direction = awayDirection(reference);
            if (!planClimb(level, direction, reference)) planDig(level, direction);
        }
    }

    private Path pickDarkRoute(ServerLevel level, BlockPos theft) {
        Vec3 origin = thief.position();
        List<Destination> options = new ArrayList<>();
        for (int radius : SHELTER_RADII) {
            for (int sector = 0; sector < 8; sector++) {
                double angle = sector * Math.PI / 4;
                var base = BlockPos.containing(origin.x + radius * Math.cos(angle), origin.y,
                        origin.z + radius * Math.sin(angle));
                for (int height : ESCAPE_HEIGHTS) {
                    var pos = base.above(height);
                    var feet = Vec3.atBottomCenterOf(pos);
                    if (!outsideTheftSite(feet, theft) || !darkAt(level, pos) || !walkable(level, pos)) continue;
                    options.add(new Destination(pos, -feet.distanceToSqr(origin) - Math.abs(height) * 8.0));
                    break;
                }
            }
        }
        return firstReachable(options, 6);
    }

    private static boolean outsideTheftSite(Vec3 feet, BlockPos theft) {
        double dx = feet.x - (theft.getX() + 0.5);
        double dz = feet.z - (theft.getZ() + 0.5);
        return dx * dx + dz * dz >= MIN_LOOT_DISTANCE_SQUARED;
    }

    private static boolean darkAt(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getBrightness(LightLayer.BLOCK, pos) == 0
                && level.getBrightness(LightLayer.BLOCK, pos.above()) == 0;
    }

    private Path pickGroundRoute(ServerLevel level, Vec3 threat, boolean preferDarkness) {
        Vec3 origin = thief.position();
        double heading = Math.atan2(origin.z - threat.z, origin.x - threat.x);
        double currentDistance = origin.distanceToSqr(threat);
        List<Destination> options = new ArrayList<>();
        for (int radius : new int[]{5, 8, 11}) {
            for (int turn : new int[]{0, -45, 45, -90, 90}) {
                double angle = heading + Math.toRadians(turn);
                var base = BlockPos.containing(origin.x + radius * Math.cos(angle), origin.y,
                        origin.z + radius * Math.sin(angle));
                for (int height : ESCAPE_HEIGHTS) {
                    var pos = base.above(height);
                    double distance = Vec3.atBottomCenterOf(pos).distanceToSqr(threat);
                    if (distance <= currentDistance || !walkable(level, pos)) continue;
                    double lightingPenalty = preferDarkness ? 12.0 * level.getBrightness(LightLayer.BLOCK, pos) : 0;
                    options.add(new Destination(pos, distance - radius * 2.0 - Math.abs(height) * 8.0 - lightingPenalty));
                    break;
                }
            }
        }
        return firstReachable(options, 4);
    }

    private Path firstReachable(List<Destination> options, int budget) {
        options.sort(Comparator.comparingDouble(Destination::score).reversed());
        for (var candidate : options.stream().limit(budget).toList()) {
            var path = navigation.createPath(candidate.pos(), 0);
            if (path != null && path.canReach()) return path;
        }
        return null;
    }

    private Direction awayDirection(Vec3 threat) {
        Vec3 away = thief.position().subtract(threat);
        return away.horizontalDistanceSqr() < 1e-4 ? thief.getDirection() : Direction.getNearest(away.x, 0, away.z);
    }

    private boolean planClimb(ServerLevel level, Direction direction, Vec3 threat) {
        BlockPos foot = thief.blockPosition();
        for (Direction face : new Direction[]{direction, direction.getClockWise(), direction.getCounterClockWise()}) {
            BlockPos wall = foot.relative(face);
            if (!level.hasChunkAt(wall)) continue;
            int height = 0;
            while (height < MAX_CLIMB_HEIGHT && sturdy(level, wall.above(height), face.getOpposite())) height++;
            if (height == 0) continue;
            BlockPos top = wall.above(height);
            if (!walkable(level, top, face.getOpposite()) || Vec3.atBottomCenterOf(top).distanceToSqr(threat) <= thief.position().distanceToSqr(threat)) continue;
            climb = new Climb(face, wall, top, thief.tickCount + 15 + height * 9);
            return true;
        }
        return false;
    }

    private void climbTick(ServerLevel level) {
        if (climb == null) return;
        Vec3 top = Vec3.atBottomCenterOf(climb.top());
        if (thief.tickCount >= climb.until() || thief.position().distanceToSqr(top) < 0.5 || !walkable(level, climb.top(), climb.direction().getOpposite())) {
            finishClimb();
            return;
        }
        var side = climb.direction();
        thief.getMoveControl().setWantedPosition(top.x, top.y, top.z, FLEE_SPEED);
        if (thief.getY() >= top.y) {
            thief.climbing(false);
            return;
        }
        BlockPos wall = new BlockPos(climb.wall().getX(), thief.getBlockY(), climb.wall().getZ());
        boolean touching = thief.horizontalCollision && sturdy(level, wall, side.getOpposite());
        thief.climbing(touching);
        if (touching) {
            Vec3 movement = thief.getDeltaMovement();
            thief.setDeltaMovement(movement.x, Math.max(movement.y, 0.21), movement.z);
        }
    }

    private void finishClimb() {
        climb = null;
        thief.climbing(false);
    }

    private void planDig(ServerLevel level, Direction direction) {
        if (!ForgeEventFactory.getMobGriefingEvent(level, thief)) return;
        var forward = thief.blockPosition().relative(direction);
        if (!level.hasChunkAt(forward) || !sturdy(level, forward.below(), Direction.UP)) return;
        var pos = level.getBlockState(forward).isAir() ? forward.above() : forward;
        var state = level.getBlockState(pos);
        var tool = woodTool(level, pos, state);
        if (tool.isEmpty() || !ThiefStorage.visible(thief, level, pos)) return;
        int duration = Math.max(10, (int) Math.ceil(30 * state.getDestroySpeed(level, pos) / tool.getDestroySpeed(state)));
        dig = new Dig(pos, state, thief.tickCount, duration);
    }

    static ItemStack woodTool(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.isAir() || state.is(BlockTags.DOORS) || state.hasBlockEntity() || ThiefStorage.protectedBlock(state) || ThiefStorage.protectedLand(level, pos)
                || !state.getFluidState().isEmpty() || state.getDestroySpeed(level, pos) < 0) return ItemStack.EMPTY;
        var tool = state.is(BlockTags.MINEABLE_WITH_PICKAXE) ? Items.WOODEN_PICKAXE
                : state.is(BlockTags.MINEABLE_WITH_AXE) ? Items.WOODEN_AXE
                : state.is(BlockTags.MINEABLE_WITH_SHOVEL) ? Items.WOODEN_SHOVEL : Items.AIR;
        var stack = new ItemStack(tool);
        return !stack.isEmpty() && stack.isCorrectToolForDrops(state) ? stack : ItemStack.EMPTY;
    }

    private void digTick(ServerLevel level) {
        if (dig == null) return;
        var pos = dig.pos();
        if (!pos.closerToCenterThan(thief.position(), 2.5) || !level.hasChunkAt(pos)
                || level.getBlockState(pos) != dig.state() || !ThiefStorage.visible(thief, level, pos)) {
            finishDig();
            return;
        }
        int elapsed = thief.tickCount - dig.started();
        if (elapsed >= dig.duration()) {
            var tool = woodTool(level, pos, dig.state());
            if (!tool.isEmpty() && ForgeEventFactory.getMobGriefingEvent(level, thief)
                    && level.destroyBlock(pos, false, thief)) {
                Block.dropResources(dig.state(), level, pos, null, thief, tool);
            }
            finishDig();
        } else if (elapsed % 4 == 0) {
            level.destroyBlockProgress(thief.getId(), pos, 10 * elapsed / dig.duration());
        }
    }

    private void finishDig() {
        if (dig != null && thief.level() instanceof ServerLevel level) {
            level.destroyBlockProgress(thief.getId(), dig.pos(), -1);
        }
        dig = null;
    }

    static boolean walkable(ServerLevel level, BlockPos pos) {
        return walkable(level, pos, null);
    }

    private static boolean walkable(ServerLevel level, BlockPos pos, @Nullable Direction ascentSide) {
        if (!level.hasChunkAt(pos) || !sturdy(level, pos.below(), Direction.UP)
                || !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                || !level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()) return false;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            var neighbor = pos.relative(direction);
            if (!level.hasChunkAt(neighbor) || hazard(level.getBlockState(neighbor)) || hazard(level.getBlockState(neighbor.below()))
                    || direction != ascentSide && !sturdy(level, neighbor, Direction.UP) && !sturdy(level, neighbor.below(), Direction.UP)
                    && !sturdy(level, neighbor.below(2), Direction.UP) && !sturdy(level, neighbor.below(3), Direction.UP)) return false;
        }
        return !hazard(level.getBlockState(pos)) && !hazard(level.getBlockState(pos.below()));
    }

    private static boolean sturdy(ServerLevel level, BlockPos pos, Direction face) {
        return level.getBlockState(pos).isFaceSturdy(level, pos, face);
    }

    private static boolean hazard(BlockState state) {
        return state.getFluidState().is(FluidTags.LAVA) || state.is(BlockTags.FIRE) || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.CACTUS) || state.is(Blocks.POWDER_SNOW);
    }

    private record Destination(BlockPos pos, double score) {}
    private record Climb(Direction direction, BlockPos wall, BlockPos top, int until) {}
    private record Dig(BlockPos pos, BlockState state, int started, int duration) {}
}
