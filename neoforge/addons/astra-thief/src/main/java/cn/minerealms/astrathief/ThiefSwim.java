package cn.minerealms.astrathief;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.PriorityQueue;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/** Bounded three-dimensional search, including the transition from a bank into water. */
final class ThiefSwim {
    private static final int NODE_BUDGET = 1024;
    private static final int MAX_DROP = ThiefClimb.MAX_JUMP_DOWN;
    private static final Direction[] SIDES = Direction.values();
    private record Node(BlockPos pos, int cost, int estimate, @Nullable Node previous) {}
    private final ArrayDeque<BlockPos> steps = new ArrayDeque<>();
    private int stepDeadline;
    @Nullable private BlockPos lastStep;
    @Nullable private ThiefClimb bankClimb;
    private int climbTicks;
    @Nullable private Path bankPath;
    private int bankDeadline;

    @Nullable Path bankPath() { return bankPath; }

    private ThiefSwim(Node end) {
        for (var n = end; n.previous() != null; n = n.previous()) {
            steps.addFirst(n.pos());
            var from = n.previous().pos();
            if (n.pos().getY() > from.getY() && !n.pos().atY(from.getY()).equals(from))
                climbTicks += 12 + (n.pos().getY() - from.getY()) * 4;
            lastStep = from;
        }
    }

    int ticks() { return steps.size() * 5 + climbTicks; }

    // A vault and its approach can both be dry, separated by a moat, stream or submerged passage.
    // Sample at most one column per block. Do not run the 3-D search for ordinary land routes.
    private static boolean crossesWater(ServerLevel level, BlockPos start, BlockPos box) {
        int dx = box.getX() - start.getX(), dz = box.getZ() - start.getZ();
        int steps = Math.max(Math.abs(dx), Math.abs(dz));
        for (int i = 0; i < steps; i++) {
            var p = start.offset(Math.round((float)dx * i / steps),
                    Math.round((float)(box.getY() - start.getY()) * i / steps), Math.round((float)dz * i / steps));
            if (wet(level, p) || waterBelow(level, p) != null) return true;
        }
        return false;
    }

    // Only look down a clear column. A pool under a solid path is not a river crossing.
    @Nullable private static BlockPos waterBelow(ServerLevel level, BlockPos edge) {
        for (int depth = 1; depth <= MAX_DROP + 1; depth++) {
            var p = edge.below(depth);
            if (!clear(level, p)) break;
            if (wet(level, p)) return p;
        }
        return null;
    }

    @Nullable static ThiefSwim approach(ServerLevel level, ThiefEntity thief, BlockPos box) {
        boolean wetBox = wet(level, box) || wet(level, box.above()) || wet(level, box.north())
                || wet(level, box.south()) || wet(level, box.west()) || wet(level, box.east());
        if (!thief.isInWater() && !wetBox && !crossesWater(level, thief.blockPosition(), box)) return null;
        if (!thief.isInWater() && wetBox && !wet(level, thief.blockPosition().below())) {
            var dive = fromBank(level, thief, box);
            if (dive != null) return dive;
        }
        return search(level, thief, box, null);
    }

    // Search backwards through connected water. Dry terrain (stairs, doors and hills)
    // belongs to ground navigation, not to the six-direction swimming graph.
    @Nullable private static ThiefSwim fromBank(ServerLevel level, ThiefEntity thief, BlockPos box) {
        var start = thief.blockPosition();
        var pending = new PriorityQueue<>(Comparator.comparingInt(Node::estimate)
                .thenComparing(Comparator.comparingInt(Node::cost).reversed()));
        var costs = new HashMap<BlockPos, Integer>();
        int r = ThiefTheftGoal.HOOK_RADIUS;
        for (var p : BlockPos.withinManhattan(box, r, r, r)) {
            if (!wet(level, p) || !clear(level, p)
                    || !ThiefStorage.visibleForTheft(thief, level, Vec3.atBottomCenterOf(p), box)) continue;
            var end = p.immutable();
            pending.add(new Node(end, 0, end.distManhattan(start), null));
            costs.put(end, 0);
        }
        var entries = new HashMap<BlockPos, Node>();
        for (int n = 0; n < NODE_BUDGET && !pending.isEmpty() && entries.size() < 12; n++) {
            var node = pending.remove();
            var p = node.pos();
            if (costs.get(p) < node.cost()) continue;
            if (!wet(level, p.above())) {
                // The launch ledge may be well above the surface. Check headroom for the
                // entire descent; never enter through a roof, shelf or closed ice sheet.
                for (int height = 1; height <= MAX_DROP + 1; height++) {
                    var edge = p.above(height);
                    if (!clear(level, edge) || wet(level, edge)) break;
                    for (var side : Direction.Plane.HORIZONTAL) {
                        var bank = edge.relative(side);
                        if (!ThiefClimb.walkableTop(level, bank)) continue;
                        entries.putIfAbsent(bank, node);
                        if (bank.equals(start)) return new ThiefSwim(node, null);
                    }
                }
            }
            for (var side : SIDES) {
                var next = p.relative(side);
                int cost = node.cost() + 1;
                if (costs.getOrDefault(next, Integer.MAX_VALUE) <= cost
                        || !wet(level, next) || !clear(level, next)) continue;
                costs.put(next, cost);
                pending.add(new Node(next, cost, cost + next.distManhattan(start), node));
            }
        }
        if (entries.isEmpty()) return null;
        var path = thief.pathToStorage(entries.keySet(), box);
        if (path == null || !path.canReach()) return null;
        var entry = entries.get(path.getTarget());
        return entry == null ? null : new ThiefSwim(entry, path);
    }

    private ThiefSwim(Node entry, @Nullable Path approach) {
        bankPath = approach;
        steps.add(entry.pos().above());
        for (var n = entry; n != null; n = n.previous()) steps.addLast(n.pos());
    }

    @Nullable static ThiefSwim escape(ServerLevel level, ThiefEntity thief, Vec3 danger) {
        return search(level, thief, null, danger);
    }

    @Nullable private static ThiefSwim search(ServerLevel level, ThiefEntity thief, @Nullable BlockPos box,
                                               @Nullable Vec3 danger) {
        var start = thief.blockPosition();
        var pending = new PriorityQueue<>(Comparator.comparingInt(Node::estimate)
                .thenComparing(Comparator.comparingInt(Node::cost).reversed()));
        var costs = new HashMap<BlockPos, Integer>();
        pending.add(new Node(start, 0, 0, null));
        costs.put(start, 0);
        Node surface = null;
        double bestSurface = Double.NEGATIVE_INFINITY;
        for (int count = 0; !pending.isEmpty() && count < NODE_BUDGET; count++) {
            var current = pending.remove();
            var p = current.pos();
            if (costs.get(p) < current.cost()) continue;
            if (box != null) {
                if (ThiefTheftGoal.inHookRange(p, box)
                        && ThiefStorage.visibleForTheft(thief, level, Vec3.atBottomCenterOf(p), box))
                    return new ThiefSwim(current);
            } else if (!wet(level, p.above())) {
                if (!wet(level, p) && !wet(level, p.below())) return new ThiefSwim(current);
                // No shore in a bounded search (open ocean). Make progress horizontally,
                // rather than bobbing above the stolen chest and repeatedly finding the same cell.
                if (wet(level, p) && !p.equals(start)) {
                    double away = Math.sqrt(p.distToCenterSqr(danger)) - .25 * current.cost();
                    if (away > bestSurface) {
                        bestSurface = away;
                        surface = current;
                    }
                }
            }
            for (var side : SIDES) {
                var next = p.relative(side);
                int cost = current.cost() + 1;
                if (costs.getOrDefault(next, Integer.MAX_VALUE) <= cost) continue;
                if (!clear(level, next)) {
                    // Climb out at the waterline. On a terraced approach allow one-block
                    // rises only, leaving tall dry walls to the ordinary climbing planner.
                    if (side.getAxis().isVertical() || wet(level, p) || !level.hasChunkAt(next)) continue;
                    if (!wet(level, p.below()) && !ThiefClimb.walkableTop(level, next.above())) continue;
                    var climb = ThiefClimb.find(level, thief, p, side);
                    if (climb == null) continue;
                    next = climb.top();
                    cost += next.getY() - p.getY() + 2;
                    if (costs.getOrDefault(next, Integer.MAX_VALUE) <= cost) continue;
                }
                boolean water = wet(level, next);
                if (side.getAxis().isVertical() && !water && !wet(level, p)) continue;
                var floor = next.below();
                if (!water && wet(level, floor) && !wet(level, p) && wet(level, p.below())) continue;
                if (!water && !wet(level, floor) && !level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) {
                    // Step out from a ledge, then fall into the river. Mid-air cells are
                    // never walkable nodes and cannot be used to cross holes.
                    if (side.getAxis().isVertical() || wet(level, p) || wet(level, p.below())) continue;
                    if (ThiefClimb.walkableTop(level, floor)) {
                        next = floor;
                    } else {
                        var entry = waterBelow(level, next);
                        if (entry == null || !clear(level, entry.above())) continue;
                        next = entry.above();
                    }
                    cost += p.getY() - next.getY();
                    if (costs.getOrDefault(next, Integer.MAX_VALUE) <= cost) continue;
                }
                int score;
                if (box != null) {
                    // With a fixed node budget, a wide river can exhaust the search on
                    // parallel underwater lanes before it pays for the last few shore climbs.
                    int remaining = Math.max(0, Math.abs(next.getX() - box.getX()) - ThiefTheftGoal.HOOK_RADIUS)
                            + Math.max(0, Math.abs(next.getY() - box.getY()) - ThiefTheftGoal.HOOK_RADIUS)
                            + Math.max(0, Math.abs(next.getZ() - box.getZ()) - ThiefTheftGoal.HOOK_RADIUS);
                    score = 2 * cost + 3 * remaining;
                } else {
                    // Climb to air first, then prefer a bank away from the pursuer.
                    score = 2 * cost - 2 * (next.getY() - start.getY())
                            - (int)Math.sqrt(next.distToCenterSqr(danger));
                }
                costs.put(next, cost);
                pending.add(new Node(next, cost, score, current));
            }
        }
        return surface == null ? null : new ThiefSwim(surface);
    }

    static boolean atSurface(ServerLevel level, BlockPos p) {
        return wet(level, p) && !wet(level, p.above()) && clear(level, p);
    }

    private static boolean wet(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getFluidState(pos).is(FluidTags.WATER);
    }

    private static boolean clear(ServerLevel level, BlockPos feet) {
        if (!level.hasChunkAt(feet) || level.isOutsideBuildHeight(feet) || level.isOutsideBuildHeight(feet.above()))
            return false;
        for (int y = 0; y < 2; y++) {
            var p = feet.above(y);
            var state = level.getBlockState(p);
            if (state.is(BlockTags.FIRE) || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.COBWEB)
                    || !state.getCollisionShape(level, p).isEmpty()
                    || !state.getFluidState().isEmpty() && !state.getFluidState().is(FluidTags.WATER)) return false;
        }
        return !level.getBlockState(feet.below()).is(Blocks.MAGMA_BLOCK);
    }

    boolean tick(ServerLevel level, ThiefEntity thief) {
        if (bankPath != null) {
            if (bankDeadline == 0) bankDeadline = thief.tickCount + bankPath.getNodeCount() * 6 + 30;
            if (thief.position().distanceToSqr(Vec3.atBottomCenterOf(bankPath.getTarget())) > 1.1)
                return !thief.getNavigation().isDone() && thief.tickCount < bankDeadline;
            bankPath = null;
        }
        while (!steps.isEmpty()) {
            var p = steps.getFirst();
            if (lastStep != null && p.getY() > lastStep.getY() && !p.atY(lastStep.getY()).equals(lastStep)) {
                if (bankClimb == null) {
                    var side = Direction.fromDelta(p.getX() - lastStep.getX(), 0, p.getZ() - lastStep.getZ());
                    if (side == null) return false;
                    bankClimb = ThiefClimb.find(level, thief, lastStep, side);
                    if (bankClimb == null || !bankClimb.top().equals(p)) return false;
                    thief.swimTo(null);
                }
                if (bankClimb.tick(level, thief, 1.1)) return true;
                ThiefClimb.release(thief);
                if (!bankClimb.completed(thief)) return false;
                bankClimb = null;
                // The climb already reached the lip. Do not grip the previous riser
                // again while the thief settles onto the new tread.
                lastStep = steps.removeFirst();
                stepDeadline = 0;
                continue;
            }
            if (!clear(level, p)) return false;
            var target = Vec3.atBottomCenterOf(p);
            if (thief.position().distanceToSqr(target) < .07) {
                lastStep = steps.removeFirst();
                stepDeadline = 0;
                continue;
            }
            if (stepDeadline == 0) stepDeadline = thief.tickCount + 22 + Math.max(0, thief.getBlockY() - p.getY()) * 2;
            if (thief.tickCount >= stepDeadline) return false;
            thief.getNavigation().stop();
            thief.getLookControl().setLookAt(target.x, target.y + thief.getEyeHeight(), target.z);
            if (thief.isInWater() || wet(level, thief.blockPosition().below())) {
                // A diagonal stroke towards the exact floor height approaches it asymptotically.
                // Clear the collision edge before moving across it, even under a two-block ceiling.
                boolean landing = !wet(level, p) && !wet(level, p.below()) && thief.getY() < target.y;
                thief.swimTo(landing ? target.add(0, .06, 0) : target);
            } else if (thief.getY() > target.y + .4 && wet(level, p.below())) {
                // Steer over the lip without overshooting a narrow channel. Gravity and
                // collision still govern the actual fall, swimming starts upon contact.
                var delta = target.subtract(thief.position()).multiply(1, 0, 1);
                if (delta.lengthSqr() > .09) delta = delta.normalize().scale(.3);
                thief.setDeltaMovement(delta.x, thief.getDeltaMovement().y, delta.z);
            } else thief.getMoveControl().setWantedPosition(target.x, target.y, target.z, 1.1);
            return true;
        }
        return false;
    }
}
