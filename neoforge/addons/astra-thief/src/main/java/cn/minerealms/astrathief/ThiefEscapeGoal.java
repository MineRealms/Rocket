package cn.minerealms.astrathief;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.event.EventHooks;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class ThiefEscapeGoal extends Goal {
    private static final double FLEE_SPEED = 1.35;
    private static final int REPLAN_TICKS = 12;
    private static final int SHELTER_REPLAN_TICKS = 24;
    private static final int FAILED_LEDGE_RETRY_TICKS = 80;
    private static final int STALLED_ROUTE_RETRY_TICKS = 80;
    private static final double MIN_LOOT_DISTANCE_SQUARED = 100;
    private static final double REFUGE_RADIUS = 50;
    private static final int[] ESCAPE_HEIGHTS = {0, 1, -1, 2, -2};
    private static final int[] SHELTER_RADII = {4, 8, 12, 16, 20};
    private final ThiefEntity thief;
    private final PathNavigation navigation;
    private final Map<BlockPos, Integer> failedLedges = new HashMap<>();
    private final Map<BlockPos, Integer> stalledRoutes = new HashMap<>();
    private int nextPlan;
    private int nextClimbCheck;
    @Nullable private Vec3 lastThreat;
    @Nullable private BlockPos darkTarget;
    @Nullable private Vec3 lastRoutePosition;
    private int lastRouteNode, checksWithoutProgress, nextRefugeCheck;
    private boolean injurySheltered;
    private List<Vec3> people = List.of();
    private boolean seekingShelter;
    @Nullable private ThiefClimb climb;
    @Nullable private Dig dig;
    @Nullable private ThiefTunnel breakout;
    @Nullable private ThiefSwim swim;
    private int nextSwimPlan;
    private int nextBurialCheck, breakoutDeadline;

    ThiefEscapeGoal(ThiefEntity thief) {
        this.thief = thief;
        navigation = thief.getNavigation();
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    static ItemStack woodTool(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.isAir() || state.is(BlockTags.DOORS) || state.hasBlockEntity() || ThiefStorage.protectedBlock(state)
                || ThiefStorage.protectedLand(level, pos) || !state.getFluidState().isEmpty()
                || state.getDestroySpeed(level, pos) < 0) return ItemStack.EMPTY;
        var item = state.is(BlockTags.MINEABLE_WITH_PICKAXE) ? Items.WOODEN_PICKAXE
                : state.is(BlockTags.MINEABLE_WITH_AXE) ? Items.WOODEN_AXE
                : state.is(BlockTags.MINEABLE_WITH_SHOVEL) ? Items.WOODEN_SHOVEL : Items.AIR;
        if (item == Items.AIR) return ItemStack.EMPTY;
        var tool = new ItemStack(item);
        return ThiefMining.harvestable(state, tool) ? tool : ItemStack.EMPTY;
    }

    @Override public boolean canUse() {
        if (breakout != null) return true;
        var danger = thief.danger();
        if (thief.tickCount >= nextBurialCheck && thief.onGround() && thief.level() instanceof ServerLevel level) {
            nextBurialCheck = thief.tickCount + 15;
            if (EventHooks.canEntityGrief(level, thief)) {
                breakout = ThiefTunnel.trapped(level, thief, danger == null ? thief.getDirection() : awayDirection(danger));
                if (breakout != null) {
                    breakoutDeadline = thief.tickCount + 320;
                    return true;
                }
            }
        }
        if (danger != null || thief.lootEscapeOrigin() != null) return true;
        if (!thief.injured()) {
            injurySheltered = false;
            return false;
        }
        if (!injurySheltered) return true;
        if (thief.tickCount < nextRefugeCheck || !(thief.level() instanceof ServerLevel level)) return false;
        nextRefugeCheck = thief.tickCount + 40;
        injurySheltered = nearestPerson(thief.position(), nearbyPeople(level)) >= REFUGE_RADIUS * REFUGE_RADIUS;
        return !injurySheltered;
    }

    @Override public boolean canContinueToUse() {
        return climb != null || canUse();
    }

    @Override public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override public void start() {
        navigation.stop();
        if (thief.lootEscapeOrigin() == null && thief.carryingUnsettledLoot()) thief.retreatWithLoot();
        thief.setSprinting(true);
        nextPlan = 0;
        nextClimbCheck = 0;
        checksWithoutProgress = 0;
    }

    @Override public void stop() {
        navigation.stop();
        thief.setSprinting(false);
        thief.swimTo(null);
        swim = null;
        nextSwimPlan = 0;
        climb = null;
        ThiefClimb.release(thief);
        finishDig();
        breakout = null;
        lastThreat = null;
        darkTarget = null;
        lastRoutePosition = null;
        seekingShelter = false;
        failedLedges.clear();
        stalledRoutes.clear();
    }

    @Override public void tick() {
        if (!(thief.level() instanceof ServerLevel level)) return;
        if (breakout != null) {
            if (thief.tickCount < breakoutDeadline && EventHooks.canEntityGrief(level, thief)) {
                if (dig != null) { digTick(level); return; }
                var step = breakout.next(level, thief);
                if (step.action() == ThiefTunnel.Action.WALK) return;
                if (step.action() == ThiefTunnel.Action.DIG && startDig(level, step.pos())) return;
            }
            finishDig();
            breakout = null;
            nextBurialCheck = thief.tickCount + 40;
            nextPlan = 0;
            return;
        }
        if (climb != null) {
            if (climb.tick(level, thief, FLEE_SPEED)) return;
            if (!climb.completed(thief)) failedLedges.put(climb.base(), thief.tickCount + FAILED_LEDGE_RETRY_TICKS);
            climb = null;
            ThiefClimb.release(thief);
            nextPlan = thief.tickCount;
        }
        var threat = thief.danger();
        var theft = thief.lootEscapeOrigin();
        if (threat == null && theft == null && !thief.injured()) {
            finishDig();
            return;
        }
        boolean seekDarkness = threat == null;
        boolean timeToPlan = thief.tickCount >= nextPlan || seekingShelter != seekDarkness;
        if (timeToPlan) {
            people = nearbyPeople(level);
            if (seekDarkness && nearestPerson(thief.position(), people) >= REFUGE_RADIUS * REFUGE_RADIUS
                    && (theft == null || outsideTheftSite(thief.position(), theft) && darkAt(level, thief.blockPosition()))
                    && (walkable(level, thief.blockPosition())
                            || swim == null && ThiefSwim.atSurface(level, thief.blockPosition()))) {
                if (theft != null) thief.reachLootShelter();
                injurySheltered = thief.injured();
                nextRefugeCheck = thief.tickCount + 40;
                navigation.stop();
                finishDig();
                return;
            }
        }
        Vec3 reference = threat;
        if (reference == null) {
            reference = people.stream().min(Comparator.comparingDouble(thief.position()::distanceToSqr))
                    .orElse(theft == null ? thief.position().subtract(Vec3.atLowerCornerOf(thief.getDirection().getNormal()))
                            : Vec3.atBottomCenterOf(theft));
        }
        if (dig != null) {
            digTick(level);
            return;
        }
        var web = ThiefMining.tanglingWeb(level, thief.blockPosition());
        if (web != null && EventHooks.canEntityGrief(level, thief) && startDig(level, web)) return;
        if (thief.isInWater() || swim != null) {
            if (swim == null && thief.tickCount >= nextSwimPlan) {
                swim = ThiefSwim.escape(level, thief, reference);
                nextSwimPlan = thief.tickCount + 20;
            }
            if (swim != null) {
                nextPlan = thief.tickCount + REPLAN_TICKS;
                seekingShelter = seekDarkness;
                if (swim.tick(level, thief)) return;
                swim = null;
                nextPlan = 0;
                // Re-evaluate safety before starting another leg, especially in open water.
                return;
            }
        }
        var direction = awayDirection(reference);
        if (thief.horizontalCollision && thief.tickCount >= nextClimbCheck) {
            nextClimbCheck = thief.tickCount + REPLAN_TICKS;
            if (planClimb(level, direction, reference, false)) return;
        }
        boolean changedMode = seekingShelter != seekDarkness;
        if (!changedMode && thief.tickCount < nextPlan) return;
        nextPlan = thief.tickCount + (seekDarkness ? SHELTER_REPLAN_TICKS : REPLAN_TICKS);
        var activeRoute = navigation.getPath();
        if (!changedMode && !navigation.isDone() && activeRoute != null && lastThreat != null
                && lastThreat.distanceToSqr(reference) < 9 && (darkTarget == null || darkAt(level, darkTarget))) {
            var position = thief.position();
            if (lastRoutePosition == null || lastRoutePosition.distanceToSqr(position) >= .2
                    || activeRoute.getNextNodeIndex() > lastRouteNode) {
                lastRoutePosition = position;
                lastRouteNode = activeRoute.getNextNodeIndex();
                checksWithoutProgress = 0;
                return;
            }
            if (++checksWithoutProgress < 2) return;
            stalledRoutes.put(activeRoute.getTarget(), thief.tickCount + STALLED_ROUTE_RETRY_TICKS);
            navigation.stop();
        }
        if (changedMode) stalledRoutes.clear();
        else stalledRoutes.values().removeIf(until -> until <= thief.tickCount);
        seekingShelter = seekDarkness;
        lastThreat = reference;

        Path best = seekDarkness ? pickRefugeRoute(level, reference, theft) : null;
        darkTarget = best == null ? null : best.getTarget();
        if (best == null) best = pickGroundRoute(level, reference, seekDarkness);
        if (best != null) {
            navigation.moveTo(best, FLEE_SPEED);
            lastRoutePosition = thief.position();
            lastRouteNode = best.getNextNodeIndex();
            checksWithoutProgress = 0;
        } else if (navigation.isDone() || changedMode) {
            navigation.stop();
            if (!planDescent(level, direction, reference) && !planClimb(level, direction, reference, true))
                planDig(level, direction);
        }
    }

    private Path pickRefugeRoute(ServerLevel level, Vec3 reference, @Nullable BlockPos theft) {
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
                    if (!walkable(level, pos)) continue;
                    double clearance = nearestPerson(feet, people);
                    double here = nearestPerson(origin, people);
                    if (clearance < REFUGE_RADIUS * REFUGE_RADIUS && clearance <= here + 4) continue;
                    boolean safe = clearance >= REFUGE_RADIUS * REFUGE_RADIUS
                            && (theft == null || outsideTheftSite(feet, theft) && darkAt(level, pos));
                    double distance = Math.min(REFUGE_RADIUS * REFUGE_RADIUS, clearance);
                    double away = Math.min(400, feet.distanceToSqr(reference));
                    options.add(new Destination(pos, (safe ? 6000 : 0) + distance + away * .25
                            - feet.distanceToSqr(origin) * (safe ? 1 : .32) - Math.abs(height) * 8.0));
                    break;
                }
            }
        }
        return firstReachable(options, 6);
    }

    private List<Vec3> nearbyPeople(ServerLevel level) {
        return level.getEntitiesOfClass(LivingEntity.class,
                thief.getBoundingBox().inflate(REFUGE_RADIUS + 24),
                candidate -> candidate.isAlive() && ThiefEntity.civilian(candidate))
                .stream().map(LivingEntity::position).toList();
    }

    static double nearestPerson(Vec3 pos, List<Vec3> people) {
        double best = Double.POSITIVE_INFINITY;
        for (var person : people) best = Math.min(best, pos.distanceToSqr(person));
        return best;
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
            for (int turn : new int[]{0, -45, 45, -90, 90, -135, 135}) {
                double angle = heading + Math.toRadians(turn);
                var base = BlockPos.containing(origin.x + radius * Math.cos(angle), origin.y,
                        origin.z + radius * Math.sin(angle));
                for (int height : ESCAPE_HEIGHTS) {
                    var pos = base.above(height);
                    double distance = Vec3.atBottomCenterOf(pos).distanceToSqr(threat);
                    if (distance <= currentDistance || !walkable(level, pos)) continue;
                    double lightingPenalty = preferDarkness ? 12.0 * level.getBrightness(LightLayer.BLOCK, pos) : 0;
                    var sight = level.clip(new ClipContext(threat.add(0, 1.6, 0), Vec3.atBottomCenterOf(pos).add(0, 1, 0),
                            ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, thief));
                    double cover = sight.getType() == HitResult.Type.BLOCK ? 35 : 0;
                    options.add(new Destination(pos, distance + cover - radius * 2.0 - Math.abs(height) * 8.0 - lightingPenalty));
                    break;
                }
            }
        }
        return firstReachable(options, 4);
    }

    private Path firstReachable(List<Destination> options, int budget) {
        options.sort(Comparator.comparingDouble(Destination::score).reversed());
        var nearby = options.stream().filter(option -> !stalledRoutes.containsKey(option.pos())).limit(budget).toList();
        for (var candidate : nearby) {
            var path = navigation.createPath(candidate.pos(), 0);
            if (path != null && path.canReach()) return path;
        }
        return null;
    }

    private Direction awayDirection(Vec3 threat) {
        Vec3 away = thief.position().subtract(threat);
        return away.horizontalDistanceSqr() < 1e-4 ? thief.getDirection() : Direction.getNearest(away.x, 0, away.z);
    }

    private boolean planDescent(ServerLevel level, Direction away, Vec3 threat) {
        if (!thief.onGround()) return false;
        var from = thief.blockPosition();
        double currentDistance = thief.position().distanceToSqr(threat);
        Map<BlockPos, ThiefClimb> exits = new HashMap<>();
        var directions = new Direction[]{away, away.getClockWise(), away.getCounterClockWise()};
        for (var crest : BlockPos.withinManhattan(from, 2, 1, 2)) {
            if (retryBlocked(crest) || !ThiefClimb.walkableTop(level, crest)) continue;
            for (var direction : directions) {
                var descent = ThiefClimb.downFromLedge(level, thief, crest, direction);
                if (descent != null && descent.landing().distToCenterSqr(threat) > currentDistance) {
                    exits.put(crest.immutable(), descent);
                    break;
                }
            }
        }
        var selected = ThiefClimb.reachable(thief, exits);
        if (selected == null || selected.path() != null && !navigation.moveTo(selected.path(), FLEE_SPEED)) return false;
        climb = selected.climb();
        if (selected.path() != null) climb.allowApproachTime(selected.path().getNodeCount() * 6);
        return true;
    }

    private boolean retryBlocked(BlockPos ledge) {
        return failedLedges.getOrDefault(ledge, 0) > thief.tickCount;
    }

    private boolean planClimb(ServerLevel level, Direction direction, Vec3 threat, boolean searchNearby) {
        failedLedges.values().removeIf(until -> until <= thief.tickCount);
        BlockPos foot = thief.blockPosition();
        for (Direction face : new Direction[]{direction, direction.getClockWise(), direction.getCounterClockWise()}) {
            var candidate = escapeClimb(level, foot, face, threat);
            if (candidate == null) continue;
            navigation.stop();
            climb = candidate;
            climb.tick(level, thief, FLEE_SPEED);
            return true;
        }
        if (!searchNearby) return false;
        Map<BlockPos, ThiefClimb> candidates = new HashMap<>();
        for (var base : BlockPos.withinManhattan(foot, 3, 1, 3)) {
            if (base.equals(foot) || base.distSqr(foot) > 10 || !ThiefClimb.walkableTop(level, base)
                    || Vec3.atBottomCenterOf(base).distanceToSqr(threat) + 4 < thief.position().distanceToSqr(threat)) continue;
            for (var side : Direction.Plane.HORIZONTAL) {
                var candidate = escapeClimb(level, base, side, threat);
                if (candidate != null) candidates.putIfAbsent(candidate.base(), candidate);
            }
        }
        var approach = ThiefClimb.reachable(thief, candidates);
        if (approach == null || approach.path() == null || !navigation.moveTo(approach.path(), FLEE_SPEED)) return false;
        climb = approach.climb();
        return true;
    }

    @Nullable private ThiefClimb escapeClimb(ServerLevel level, BlockPos base, Direction side, Vec3 threat) {
        if (retryBlocked(base)) return null;
        var candidate = ThiefClimb.find(level, thief, base, side);
        return candidate != null && walkable(level, candidate.top(), side.getOpposite())
                && Vec3.atBottomCenterOf(candidate.top()).distanceToSqr(threat) > thief.position().distanceToSqr(threat)
                ? candidate : null;
    }

    private void planDig(ServerLevel level, Direction direction) {
        if (!EventHooks.canEntityGrief(level, thief)) return;
        var forward = thief.blockPosition().relative(direction);
        if (!level.hasChunkAt(forward) || !sturdy(level, forward.below(), Direction.UP)) return;
        startDig(level, level.getBlockState(forward).isAir() ? forward.above() : forward);
    }

    private boolean startDig(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        var tool = ThiefMining.tool(level, pos, state);
        if (tool.isEmpty() || !ThiefStorage.visible(thief, level, pos)
                || !pos.closerToCenterThan(thief.position(), 2.5)) return false;
        navigation.stop();
        int duration = ThiefMining.ticks(level, pos, state, tool);
        dig = new Dig(pos, state, thief.tickCount, duration);
        thief.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        return true;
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
            var tool = ThiefMining.tool(level, pos, dig.state());
            if (!tool.isEmpty() && EventHooks.canEntityGrief(level, thief)
                    && dig.state().canEntityDestroy(level, pos, thief)
                    && level.destroyBlock(pos, false, thief)) {
                if (ThiefMining.harvestable(dig.state(), tool)) Block.dropResources(dig.state(), level, pos, null, thief, tool);
            } else if (breakout != null) breakoutDeadline = thief.tickCount;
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
    private record Dig(BlockPos pos, BlockState state, int started, int duration) {}
}
