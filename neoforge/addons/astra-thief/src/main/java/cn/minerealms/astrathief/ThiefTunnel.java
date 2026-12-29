package cn.minerealms.astrathief;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/** A short, two-block-high approach. The theft goal still does all digging and inventory checks. */
final class ThiefTunnel {
    enum Action { WALK, DIG, REPLAN }
    record Step(Action action, BlockPos pos) {}
    private static final int LENGTH = 7;
    private final ArrayDeque<BlockPos> stops = new ArrayDeque<>();
    private final BlockPos box;
    private Path approach;
    private int moveUntil;
    private int cuts;
    private int digTicks;

    int ticks() { return digTicks + stops.size() * 5; }
    private BlockPos from;

    private ThiefTunnel(BlockPos box, BlockPos entrance) {
        this.box = box;
        stops.add(entrance);
    }

    @Nullable Path approach() { return approach; }

    @Nullable static ThiefTunnel plan(ServerLevel level, ThiefEntity thief, BlockPos box, int budget) {
        if (budget <= 0) return null;
        var start = thief.blockPosition();
        Map<BlockPos, ThiefTunnel> entries = new HashMap<>();
        // Work outward from the box. Each approach either stays level or descends
        // one block at a time, leaving a staircase the thief can walk back up.
        for (var side : Direction.Plane.HORIZONTAL) {
            for (int length = 2; length <= LENGTH; length++) {
                for (int rise = 0; rise <= length; rise++) {
                    var entrance = box.relative(side, length).above(rise);
                    if (!ThiefClimb.walkableTop(level, entrance)) continue;
                    var path = new ThiefTunnel(box, entrance);
                    for (int distance = length - 1; distance > 0; distance--) {
                        int y = Math.min(distance, rise);
                        if (!path.extend(level, box.relative(side, distance).above(y), budget)) break;
                    }
                    if (path.stops.size() != length || path.cuts == 0) continue;
                    if (rise > 0 && !path.canClear(level, box.above(), budget)) continue;
                    if (entrance.equals(start)) return path;
                    entries.put(entrance, path);
                    break;
                }
            }
        }
        if (!entries.isEmpty()) {
            var route = thief.pathToStorage(entries.keySet(), box);
            if (route != null && route.canReach()) {
                var path = entries.get(route.getTarget());
                if (path != null) {
                    path.approach = route;
                    path.moveUntil = thief.tickCount + route.getNodeCount() * 6 + 40;
                    return path;
                }
            }
        }
        // A barrier may be nowhere near either end of the route.
        var passage = acrossBarrier(level, thief, box, budget);
        return passage != null ? passage : exit(level, start, box, budget);
    }

    @Nullable static ThiefTunnel shortcut(ServerLevel level, ThiefEntity thief, BlockPos box, int budget, Path detour) {
        var start = thief.blockPosition();
        if (budget <= 0 || box.getY() != start.getY()
                || box.getX() != start.getX() && box.getZ() != start.getZ()
                || detour.getNodeCount() < start.distManhattan(box) + 8) return null;
        var path = acrossBarrier(level, thief, box, budget);
        if (path == null) return null;
        // Only replace an already working route if the entire stretch after the cut is clear.
        var end = path.stops.getLast();
        var side = Direction.getNearest(box.getX() - end.getX(), 0, box.getZ() - end.getZ());
        int remaining = end.distManhattan(box);
        for (int i = 1; i < remaining; i++) {
            var p = end.relative(side, i);
            if (!supported(level, p) || !open(level, p) || !open(level, p.above())) return null;
        }
        int approach = path.approach == null ? 0 : path.approach.getNodeCount();
        int estimate = (approach + remaining) * 4 + path.ticks();
        return estimate + 6 < detour.getNodeCount() * 4 ? path : null;
    }

    @Nullable private static ThiefTunnel acrossBarrier(ServerLevel level, ThiefEntity thief, BlockPos box, int budget) {
        var start = thief.blockPosition();
        var delta = box.subtract(start);
        if (Math.abs(delta.getY()) > ThiefTheftGoal.HOOK_RADIUS) return null;
        var direction = Direction.getNearest(delta.getX(), 0, delta.getZ());
        if (direction.getAxis().isVertical()) return null;
        int distance = Math.abs(direction.getAxis().choose(delta.getX(), 0, delta.getZ()));
        for (int i = 1; i < distance; i++) {
            var p = start.relative(direction, i);
            if (!supported(level, p)) return null;
            if (open(level, p) && open(level, p.above())) continue;
            var entry = p.relative(direction.getOpposite());
            var path = new ThiefTunnel(box, entry);
            if (!entry.equals(start)) {
                path.approach = thief.pathToStorage(Set.of(entry), box);
                if (path.approach == null || !path.approach.canReach()) return null;
                path.moveUntil = thief.tickCount + path.approach.getNodeCount() * 6 + 40;
            }
            for (int j = i; j < distance; j++) {
                var next = start.relative(direction, j);
                if (!path.extend(level, next, budget)) return null;
                if (next.distSqr(box) == 1 || open(level, next) && open(level, next.above())) return path;
            }
            break;
        }
        return null;
    }

    @Nullable static ThiefTunnel trapped(ServerLevel level, ThiefEntity thief, Direction preferred) {
        var feet = thief.blockPosition();
        // No target is needed to escape actual burial. An open door, a step up or a
        // clear side is a reason to leave movement to normal navigation.
        if (open(level, feet.above(2))) return null;
        for (var side : Direction.Plane.HORIZONTAL) {
            var p = feet.relative(side);
            if (!level.hasChunkAt(p) || level.getBlockState(p).is(BlockTags.WOODEN_DOORS)
                    || open(level, p.above()) && (open(level, p) || open(level, p.above(2)))) return null;
        }
        return exit(level, feet, feet.relative(preferred, LENGTH), 8);
    }

    @Nullable private static ThiefTunnel exit(ServerLevel level, BlockPos start, BlockPos box, int budget) {
        var preferred = Direction.getNearest(box.getX() - start.getX(), 0, box.getZ() - start.getZ());
        if (preferred.getAxis().isVertical()) preferred = Direction.NORTH;
        for (var side : List.of(preferred, preferred.getClockWise(), preferred.getCounterClockWise(), preferred.getOpposite())) {
            var path = new ThiefTunnel(box, start);
            for (int i = 1; i <= 4; i++) {
                var p = start.relative(side, i);
                if (ThiefClimb.walkableTop(level, p)) {
                    if (path.cuts > 0 && path.extend(level, p, budget)) return path;
                    break;
                }
                if (!path.extend(level, p, budget)) break;
            }
        }
        return null;
    }

    private static boolean supported(ServerLevel level, BlockPos feet) {
        if (!level.hasChunkAt(feet)) return false;
        var floor = feet.below();
        var state = level.getBlockState(floor);
        return state.getFluidState().isEmpty() && !state.is(Blocks.MAGMA_BLOCK)
                && state.isFaceSturdy(level, floor, Direction.UP);
    }

    private static boolean open(ServerLevel level, BlockPos p) {
        var state = level.getBlockState(p);
        return state.getFluidState().isEmpty() && !state.is(BlockTags.FIRE) && !state.is(Blocks.POWDER_SNOW) && !state.is(Blocks.COBWEB)
                && state.getCollisionShape(level, p).isEmpty();
    }

    private boolean canClear(ServerLevel level, BlockPos p, int budget) {
        if (open(level, p)) return true;
        if (++cuts > budget) return false;
        var state = level.getBlockState(p);
        var tool = ThiefMining.tool(level, p, state);
        if (tool.isEmpty()) return false;
        digTicks += ThiefMining.ticks(level, p, state, tool);
        return true;
    }

    private boolean extend(ServerLevel level, BlockPos feet, int budget) {
        if (!supported(level, feet)) return false;
        for (int y = stops.getLast().getY() + 1; y >= feet.getY(); y--)
            if (!canClear(level, feet.atY(y), budget)) return false;
        stops.add(feet);
        return true;
    }

    Step next(ServerLevel level, ThiefEntity thief) {
        var nav = thief.getNavigation();
        while (!stops.isEmpty()) {
            var target = stops.getFirst();
            if (!supported(level, target)) return new Step(Action.REPLAN, target);
            if (from == null && target.equals(thief.blockPosition())) {
                if (!open(level, target.above())) return new Step(Action.DIG, target.above());
                if (!open(level, target)) return new Step(Action.DIG, target);
            }
            if (from != null) {
                // Headroom first. Never mine the block under our own feet.
                for (int y = from.getY() + 1; y >= target.getY(); y--) {
                    var cut = target.atY(y);
                    if (!open(level, cut)) return new Step(Action.DIG, cut);
                }
            }
            var center = Vec3.atBottomCenterOf(target);
            if (thief.onGround() && center.distanceToSqr(thief.position()) < .32) {
                from = stops.removeFirst();
                nav.stop();
                moveUntil = 0;
                continue;
            }
            if (moveUntil == 0) moveUntil = thief.tickCount + 32;
            if (thief.tickCount >= moveUntil) return new Step(Action.REPLAN, target);
            if (nav.isDone()) {
                if (center.distanceToSqr(thief.position()) > 4) return new Step(Action.REPLAN, target);
                thief.getMoveControl().setWantedPosition(center.x, center.y, center.z, 1.0);
            }
            return new Step(Action.WALK, target);
        }
        if (from != null && from.getY() > box.getY() && from.distSqr(box) <= 2
                && !open(level, box.above())) return new Step(Action.DIG, box.above());
        return new Step(Action.REPLAN, box);
    }
}
