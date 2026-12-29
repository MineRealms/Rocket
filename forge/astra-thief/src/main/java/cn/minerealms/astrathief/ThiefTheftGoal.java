package cn.minerealms.astrathief;

import cn.minerealms.astrathief.storage.NpcStorageLids;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;

final class ThiefTheftGoal extends Goal {
    private static final int DROP_RADIUS = 7;
    private static final int PATH_BUDGET = 2;
    private static final int BOX_INSPECTION_BUDGET = 18;
    private static final int LEDGE_SEARCH_BUDGET = 184;
    private static final int WALL_SEARCH_SIZE = 32;
    private static final int SEARCH_TICKS = 12;
    private static final int ROUTE_CHECK_TICKS = 12;
    private static final int MAX_ROUTE_RETRIES = 2;
    private static final int REVISIT_TICKS = 160;
    private static final int FAILED_REVISIT_TICKS = 40;
    private static final int EMPTY_REVISIT_TICKS = 40;
    private static final int BLOCKED_REVISIT_TICKS = 60;
    private static final int RUMMAGE_TICKS = 8;
    private static final int MAX_ACCESS_CUTS = 18;
    private static final int PROBE_DISTANCE = 3;
    private static final double REACH = 2.6;
    static final int HOOK_RADIUS = 2;
    private static final double APPROACH_SPEED = 1.05;

    private enum BoxSearch { FOUND, MORE_TO_CHECK, NONE }
    private record BoxCandidate(BlockPos pos, int valuableSlots) {}
    private record Plan(@Nullable Path route, @Nullable ThiefClimb climb, @Nullable ThiefScaffold scaffold,
                        @Nullable ThiefTunnel tunnel, @Nullable ThiefSwim swim, boolean breach) {
        static final Plan READY = new Plan(null, null, null, null, null, false);

        int ticks() {
            return (route == null ? 0 : route.getNodeCount() * 4)
                    + (climb == null ? 0 : 4 * climb.base().distManhattan(climb.top()))
                    + (scaffold == null ? 0 : scaffold.workTicks())
                    + (tunnel == null ? 0 : tunnel.ticks()) + (swim == null ? 0 : swim.ticks())
                    + (breach ? 15 : 0);
        }
    }
    private record Dig(BlockPos pos, BlockState state, int start, int duration, boolean chest) {}

    private final ThiefEntity thief;
    private final Map<BlockPos, Integer> visitedBoxes = new HashMap<>();
    private final Set<BlockPos> failedAscentBases = new HashSet<>();
    private final ArrayDeque<BoxCandidate> queuedBoxes = new ArrayDeque<>();
    private Iterator<BlockPos> boxSweep = Collections.emptyIterator();
    private int nextSearch;
    private int deadline;
    private int stealAfter = -1;
    private int nextRouteCheck;
    private int routeRetries;
    private Vec3 lastRoutePosition = Vec3.ZERO;
    @Nullable private ItemEntity loot;
    @Nullable private BlockPos targetBox;
    @Nullable private Dig digging;
    @Nullable private Path route;
    @Nullable private ThiefClimb climb;
    @Nullable private ThiefScaffold scaffold;
    private boolean breachPlanned;
    @Nullable private ThiefTunnel tunnel;
    @Nullable private ThiefSwim swim;
    private int accessCuts;
    private boolean finished;
    private boolean lookingForMore;
    private boolean boxLooted;

    ThiefTheftGoal(ThiefEntity thief) {
        this.thief = thief;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override public boolean canUse() {
        if (thief.tickCount < nextSearch || (!thief.onGround() && !thief.isInWater()) || !thief.hasFreeSlot() || thief.injured()
                || thief.lootEscapeOrigin() != null || thief.danger() != null
                || !(thief.level() instanceof ServerLevel level)) return false;
        nextSearch = thief.tickCount + SEARCH_TICKS + (thief.getId() & 7);
        if (!ForgeEventFactory.getMobGriefingEvent(level, thief)) {
            finishRaid();
            return false;
        }
        visitedBoxes.values().removeIf(until -> until <= thief.tickCount);
        var boxes = findBox(level);
        if (boxes == BoxSearch.MORE_TO_CHECK) {
            // Resume the same bounded iterator at the next goal-selector update.
            nextSearch = thief.tickCount + 3;
            return false;
        }
        if (boxes == BoxSearch.FOUND) return true;
        if (findDrop(level)) return true;
        finishRaid();
        return false;
    }

    private BoxSearch findBox(ServerLevel level) {
        int radius = ThiefConfig.chestRadius();
        var center = thief.blockPosition().getCenter();
        if (queuedBoxes.isEmpty()) inspectBoxes(level, radius, center);
        int pathsLeft = PATH_BUDGET;
        Plan best = null;
        int bestSlots = 0;
        int bestTime = Integer.MAX_VALUE;
        // Compare actual routes for equally stocked boxes, not just straight-line distance.
        while (!queuedBoxes.isEmpty() && pathsLeft > 0) {
            var choice = queuedBoxes.getFirst();
            if (choice.valuableSlots() < bestSlots) break;
            var pos = choice.pos();
            // Even the fastest unobstructed sprint cannot make a distant candidate competitive.
            if (best != null && (Math.sqrt(pos.distToCenterSqr(center)) - 4) * 2 >= bestTime) break;
            var storage = ThiefStorage.available(level, pos);
            if (!ThiefStorage.inRange(pos, center, radius) || storage == null || valuableSlots(storage) == 0) {
                queuedBoxes.removeFirst();
                continue;
            }
            queuedBoxes.removeFirst();
            pathsLeft--;
            var plan = canReach(level, pos) ? Plan.READY : planBoxApproach(level, pos);
            if (plan == null) {
                remember(pos, BLOCKED_REVISIT_TICKS);
                continue;
            }
            int time = plan.ticks() + (ThiefStorage.lidObstruction(level, pos) == null ? 0 : 12);
            if (time < bestTime) {
                best = plan;
                bestSlots = choice.valuableSlots();
                bestTime = time;
                targetBox = pos;
                if (time == 0) break;
            }
        }
        if (best != null) {
            apply(best);
            return BoxSearch.FOUND;
        }
        return !queuedBoxes.isEmpty() || boxSweep.hasNext() ? BoxSearch.MORE_TO_CHECK : BoxSearch.NONE;
    }

    private void inspectBoxes(ServerLevel level, int radius, Vec3 center) {
        // Keep the sweep moving across densely packed boxes even after nearby cooldowns expire.
        if (!boxSweep.hasNext()) boxSweep = ThiefStorage.nearby(level, thief, radius).iterator();
        var choices = new ArrayList<BoxCandidate>();
        for (int checked = 0; checked < BOX_INSPECTION_BUDGET && boxSweep.hasNext(); checked++) {
            var pos = boxSweep.next();
            if (visitedBoxes.containsKey(pos) || !ThiefStorage.inRange(pos, center, radius)) continue;
            var storage = ThiefStorage.available(level, pos);
            if (storage == null) continue;
            int count = valuableSlots(storage);
            if (count > 0) choices.add(new BoxCandidate(pos, count));
            else remember(pos, EMPTY_REVISIT_TICKS);
        }
        // Preserve the nearest-first order for equally worthwhile boxes.
        choices.sort(Comparator.comparingInt(BoxCandidate::valuableSlots).reversed());
        queuedBoxes.addAll(choices);
    }

    private void apply(Plan plan) {
        route = plan.route();
        // Vanilla createPath caches the *last probed* destination for recomputePath.
        // moveTo(Path) does not change that cache when an earlier option wins.
        if (route != null && !route.getTarget().equals(thief.getNavigation().getTargetPos())) {
            // An active patrol may otherwise be returned for the last cached target.
            thief.getNavigation().stop();
            route = thief.pathToStorage(Set.of(route.getTarget()), targetBox);
        }
        climb = plan.climb();
        scaffold = plan.scaffold();
        tunnel = plan.tunnel();
        swim = plan.swim();
        breachPlanned = plan.breach();
    }

    @Nullable private Plan planBoxApproach(ServerLevel level, BlockPos box) {
        var water = ThiefSwim.approach(level, thief, box);
        if (water != null) return new Plan(water.bankPath(), null, null, null, water, false);
        var stands = approachPositions(level, box);
        var nearby = new HashSet<>(stands);
        nearby.removeIf(stand -> stand.distSqr(box) > 2);
        var path = thief.pathToStorage(nearby, box);
        if ((path == null || !path.canReach()) && nearby.size() != stands.size()) path = thief.pathToStorage(stands, box);
        if (path != null && path.canReach()) {
            var shortcut = ThiefTunnel.shortcut(level, thief, box, MAX_ACCESS_CUTS - accessCuts, path);
            return shortcut == null ? new Plan(path, null, null, null, null, false)
                    : new Plan(shortcut.approach(), null, null, shortcut, null, false);
        }
        var approach = ThiefClimb.reachable(thief, climbBases(level, box, stands),
                targets -> thief.pathToStorage(targets, box));
        if (approach != null) {
            if (approach.path() != null) approach.climb().allowApproachTime(approachTicks(approach.path()));
            return new Plan(approach.path(), approach.climb(), null, null, null, false);
        }
        var build = ThiefScaffold.plan(level, thief, box, failedAscentBases);
        if (build != null) return new Plan(build.path(), null, build.scaffold(), null, null, false);
        if (!stands.isEmpty()) {
            var breach = planBreach(level, box);
            if (breach != null) return breach;
        }
        var passage = ThiefTunnel.plan(level, thief, box, MAX_ACCESS_CUTS - accessCuts);
        if (passage != null) return new Plan(passage.approach(), null, null, passage, null, false);
        return stands.isEmpty() ? planBreach(level, box) : null;
    }

    @Nullable private Plan planBreach(ServerLevel level, BlockPos box) {
        if (accessCuts >= MAX_ACCESS_CUTS) return null;
        var positions = new HashSet<BlockPos>();
        for (var stand : BlockPos.withinManhattan(box, 2, 1, 2)) {
            if (!ThiefClimb.walkableTop(level, stand)) continue;
            var feet = Vec3.atBottomCenterOf(stand);
            if (closeObstruction(level, box, feet) != null) positions.add(stand.immutable());
        }
        for (var side : Direction.Plane.HORIZONTAL) {
            for (int depth = 3; depth <= PROBE_DISTANCE + 2; depth++) {
                var outside = box.relative(side, depth);
                for (int height = -1; height <= 1; height++) {
                    var stand = outside.above(height);
                    if (ThiefClimb.walkableTop(level, stand)
                            && closeObstruction(level, box, Vec3.atBottomCenterOf(stand)) != null) positions.add(stand.immutable());
                }
            }
        }
        Path path = null;
        if (!positions.contains(thief.blockPosition())) {
            path = thief.pathToStorage(positions, box);
            if (path == null || !path.canReach()) return null;
        }
        return new Plan(path, null, null, null, null, true);
    }

    @Nullable private BlockPos closeObstruction(ServerLevel level, BlockPos box, Vec3 feet) {
        if (!box.closerToCenterThan(feet, REACH + PROBE_DISTANCE)) return null;
        var obstruction = clearableObstruction(level, box, feet.add(0, thief.getEyeHeight(), 0), Mth.floor(feet.y));
        if (obstruction != null) return obstruction;
        return clearableObstruction(level, box, ThiefStorage.lowerEyePosition(feet), Mth.floor(feet.y));
    }

    @Nullable private BlockPos clearableObstruction(ServerLevel level, BlockPos box, Vec3 eyes, int groundY) {
        var blocked = ThiefStorage.obstruction(thief, level, eyes, box);
        if (blocked == null || blocked.getY() < groundY || !blocked.closerToCenterThan(eyes, REACH)
                || ThiefMining.tool(level, blocked, level.getBlockState(blocked)).isEmpty()) return null;
        return blocked;
    }

    private Map<BlockPos, ThiefClimb> climbBases(ServerLevel level, BlockPos box, Set<BlockPos> stands) {
        var pending = new ArrayDeque<BlockPos>();
        var visited = new HashSet<BlockPos>();
        Map<BlockPos, ThiefClimb> bases = new HashMap<>();
        int wallSearchRange = ThiefConfig.chestRadius() + 2;
        for (var stand : stands) {
            if (ThiefClimb.walkableTop(level, stand)) {
                pending.add(stand);
                visited.add(stand);
            }
        }
        // Work back from the chest to reachable ledges and to the inside of freestanding walls.
        for (int checked = 0; checked < LEDGE_SEARCH_BUDGET && !pending.isEmpty(); checked++) {
            var top = pending.remove();
            for (var side : Direction.Plane.HORIZONTAL) {
                addClimbBase(bases, ThiefClimb.fromLedge(level, thief, top, side), wallSearchRange);
                if (thief.getBlockY() - top.getY() > ThiefClimb.MAX_JUMP_DOWN) {
                    var crest = top.relative(side).atY(thief.getBlockY());
                    for (int height = -1; height <= 1; height++) {
                        var descent = ThiefClimb.downFromLedge(level, thief, crest.above(height), side.getOpposite());
                        if (descent != null && top.equals(descent.landing())) addClimbBase(bases, descent, wallSearchRange);
                    }
                } else {
                    addClimbBase(bases, crossingFromOutside(level, top, side), wallSearchRange);
                }
                var neighbor = top.relative(side);
                for (int step = -1; step <= 1; step++) {
                    var ledge = neighbor.above(step);
                    if (inClimbSearch(ledge, box)
                            && !visited.contains(ledge) && ThiefClimb.walkableTop(level, ledge)) {
                        visited.add(ledge);
                        pending.add(ledge);
                    }
                }
            }
        }
        return bases;
    }

    private static boolean inClimbSearch(BlockPos ledge, BlockPos box) {
        int half = WALL_SEARCH_SIZE / 2;
        return ledge.getX() >= box.getX() - half && ledge.getX() < box.getX() + half
                && ledge.getY() >= box.getY() - half && ledge.getY() < box.getY() + half
                && ledge.getZ() >= box.getZ() - half && ledge.getZ() < box.getZ() + half;
    }

    @Nullable private ThiefClimb crossingFromOutside(ServerLevel level, BlockPos inside, Direction towardWall) {
        var insideFace = ThiefClimb.find(level, thief, inside, towardWall);
        if (insideFace == null) return null;
        var crest = insideFace.top();
        for (int width = 0; width < WALL_SEARCH_SIZE && ThiefClimb.walkableTop(level, crest); width++) {
            var outside = ThiefClimb.fromLedge(level, thief, crest, towardWall.getOpposite());
            if (outside != null) return outside.crossingTo(inside);
            crest = crest.relative(towardWall);
        }
        return null;
    }

    private void addClimbBase(Map<BlockPos, ThiefClimb> bases, @Nullable ThiefClimb ascent, int range) {
        if (ascent != null && !failedAscentBases.contains(ascent.base())
                && ThiefStorage.inRange(ascent.base(), thief.position().add(0, .5, 0), range)
                && Math.abs(ascent.base().getY() - thief.getBlockY()) <= 3) {
            bases.putIfAbsent(ascent.base(), ascent);
        }
    }

    private Set<BlockPos> approachPositions(ServerLevel level, BlockPos box) {
        Set<BlockPos> positions = new HashSet<>();
        for (var stand : BlockPos.withinManhattan(box, HOOK_RADIUS, HOOK_RADIUS, HOOK_RADIUS)) {
            if (!level.hasChunkAt(stand) || stand.equals(box)) continue;
            var feet = Vec3.atBottomCenterOf(stand);
            var floor = stand.below();
            if (level.getBlockState(floor).getCollisionShape(level, floor).isEmpty()) continue;
            if (level.noCollision(thief, thief.getBoundingBox().move(feet.subtract(thief.position())))
                    && ThiefStorage.visibleForTheft(thief, level, feet, box)) positions.add(stand.immutable());
        }
        return positions;
    }

    private boolean findDrop(ServerLevel level) {
        var navigation = thief.getNavigation();
        var drops = level.getEntitiesOfClass(ItemEntity.class, thief.getBoundingBox().inflate(DROP_RADIUS),
                candidate -> valid(candidate) && thief.hasLineOfSight(candidate));
        for (var item : drops.stream().sorted(Comparator.comparingDouble(thief::distanceToSqr)).limit(3).toList()) {
            if (item.distanceToSqr(thief) <= REACH * REACH) {
                loot = item;
                return true;
            }
            var path = navigation.createPath(item.blockPosition(), 0);
            if (path != null && path.canReach()) {
                loot = item;
                route = path;
                return true;
            }
        }
        return false;
    }

    @Override public boolean canContinueToUse() {
        return !finished && thief.tickCount < deadline && thief.danger() == null
                && (loot != null && valid(loot) || targetBox != null);
    }

    @Override public void start() {
        finished = false;
        deadline = thief.tickCount + 140 + (targetBox != null && route != null ? approachTicks(route) : 0);
        if (climb != null) deadline = Math.max(deadline, climb.deadline() + 60);
        allowApproachTime();
        nextRouteCheck = thief.tickCount + ROUTE_CHECK_TICKS;
        routeRetries = 0;
        lastRoutePosition = thief.position();
        boolean runningToBox = targetBox != null && (route != null || climb != null || scaffold != null || swim != null || tunnel != null);
        thief.setSprinting(runningToBox);
        if (route != null) thief.getNavigation().moveTo(route, APPROACH_SPEED);
        else thief.getNavigation().stop();
    }

    private static int approachTicks(Path path) {
        return path.getNodeCount() * 6;
    }

    @Override public void stop() {
        if (targetBox != null) remember(targetBox, boxLooted ? REVISIT_TICKS : FAILED_REVISIT_TICKS);
        boxLooted = false;
        loot = null;
        targetBox = null;
        if (thief.level() instanceof ServerLevel level) clearDig(level);
        route = null;
        climb = null;
        scaffold = null;
        tunnel = null;
        swim = null;
        thief.swimTo(null);
        breachPlanned = false;
        accessCuts = 0;
        failedAscentBases.clear();
        ThiefClimb.release(thief);
        stealAfter = -1;
        thief.setSprinting(false);
        thief.getNavigation().stop();
        nextSearch = thief.tickCount + (lookingForMore ? 3 : SEARCH_TICKS);
    }

    @Override public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override public void tick() {
        if (thief.danger() != null || !(thief.level() instanceof ServerLevel level)) {
            finished = true;
            return;
        }
        if (targetBox != null) {
            tryBox(level, targetBox);
        } else if (loot != null && valid(loot)) {
            thief.getLookControl().setLookAt(loot);
            if (loot.distanceToSqr(thief) <= REACH * REACH && thief.hasLineOfSight(loot)
                    && ForgeEventFactory.getMobGriefingEvent(level, thief)) {
                var leftover = loot.getItem().copy();
                int taken = thief.keep(loot.getItem());
                leftover.shrink(taken);
                if (leftover.isEmpty()) loot.discard();
                else loot.setItem(leftover);
                if (taken > 0) recordTheft();
                finished = true;
            } else {
                finished = thief.getNavigation().isDone();
            }
        } else {
            finished = true;
        }
    }

    private void tryBox(ServerLevel level, BlockPos pos) {
        if (thief.tickCount >= nextRouteCheck) {
            var storage = ThiefStorage.available(level, pos);
            if (storage == null || valuableSlots(storage) == 0) {
                remember(pos, EMPTY_REVISIT_TICKS);
                finished = true;
                return;
            }
            if (climb != null || scaffold != null || tunnel != null || swim != null || digging != null || stealAfter >= 0)
                nextRouteCheck = thief.tickCount + ROUTE_CHECK_TICKS;
        }
        if (climb != null) {
            if (climb.tick(level, thief, APPROACH_SPEED)) return;
            if (!climb.completed(thief)) failedAscentBases.add(climb.base());
            climb = null;
            ThiefClimb.release(thief);
            nextRouteCheck = thief.tickCount + 4;
        }
        if (scaffold != null) {
            if (scaffold.tick(level, thief)) return;
            if (!scaffold.completed(thief)) failedAscentBases.add(scaffold.base());
            scaffold = null;
            nextRouteCheck = thief.tickCount;
        }
        if (digging != null) {
            if (thief.isInWater()) thief.swimTo(thief.position());
            digTick(level, pos);
            return;
        }
        if (!canReach(level, pos)) {
            stealAfter = -1;
            var web = ThiefMining.tanglingWeb(level, thief.blockPosition());
            if (web != null && accessCuts < MAX_ACCESS_CUTS && startDig(level, web, false)) return;
            if (swim != null) {
                if (swim.tick(level, thief)) return;
                swim = null;
                nextRouteCheck = thief.tickCount;
            }
            if (tunnel != null) {
                var step = tunnel.next(level, thief);
                if (step.action() == ThiefTunnel.Action.WALK) return;
                if (step.action() == ThiefTunnel.Action.DIG && accessCuts < MAX_ACCESS_CUTS
                        && startDig(level, step.pos(), false)) return;
                tunnel = null;
                route = null;
                thief.getNavigation().stop();
                nextRouteCheck = thief.tickCount;
            }
            if (!tryBreach(level, pos)) checkBoxRoute(level, pos);
            return;
        }
        tunnel = null;
        swim = null;
        if (thief.isInWater()) thief.swimTo(thief.position());
        var look = Vec3.atCenterOf(pos);
        thief.getLookControl().setLookAt(look.x, look.y, look.z);
        if (stealAfter < 0) {
            beginSearch(level, pos);
            return;
        }
        if (thief.tickCount < stealAfter) return;
        if (ThiefStorage.lidObstruction(level, pos) != null) {
            stealAfter = -1;
            beginSearch(level, pos);
            return;
        }
        var storage = ThiefStorage.available(level, pos);
        if (storage != null && ForgeEventFactory.getMobGriefingEvent(level, thief)
                && takeValuables(storage)) {
            boxLooted = true;
            recordTheft();
        }
        finished = true;
    }

    private boolean tryBreach(ServerLevel level, BlockPos box) {
        if (!breachPlanned || accessCuts >= MAX_ACCESS_CUTS || !thief.getNavigation().isDone()) return false;
        var obstruction = closeObstruction(level, box, thief.position());
        return obstruction != null && startDig(level, obstruction, false);
    }

    private void checkBoxRoute(ServerLevel level, BlockPos pos) {
        if (thief.tickCount < nextRouteCheck) return;
        nextRouteCheck = thief.tickCount + ROUTE_CHECK_TICKS;
        var navigation = thief.getNavigation();
        var feet = thief.position();
        var activePath = navigation.getPath();
        boolean progressing = activePath != null && activePath.canReach() && !navigation.isDone()
                && feet.distanceToSqr(lastRoutePosition) > 0.36;
        lastRoutePosition = feet;
        if (progressing) {
            routeRetries = 0;
            return;
        }

        if (routeRetries++ >= MAX_ROUTE_RETRIES || ThiefStorage.available(level, pos) == null) {
            remember(pos, BLOCKED_REVISIT_TICKS);
            finished = true;
            return;
        }
        navigation.stop();
        route = null;
        breachPlanned = false;
        var plan = planBoxApproach(level, pos);
        if (plan != null) apply(plan);
        if (plan == null
                || (tunnel != null || breachPlanned) && accessCuts == 0 && queueEasierBox(level, pos)
                || route != null && !navigation.moveTo(route, APPROACH_SPEED)) {
            remember(pos, BLOCKED_REVISIT_TICKS);
            finished = true;
            return;
        }
        if (climb != null) deadline = Math.max(deadline, climb.deadline() + 60);
        allowApproachTime();
        thief.setSprinting(true);
    }

    // The old route just closed. Compare a few accessible alternatives once,
    // before paying for a tunnel. Never abandon a dig for fresh bait.
    private boolean queueEasierBox(ServerLevel level, BlockPos original) {
        int checks = BOX_INSPECTION_BUDGET;
        int paths = PATH_BUDGET;
        double distance = original.distToCenterSqr(thief.position());
        for (var p : ThiefStorage.nearby(level, thief, Math.min(12, ThiefConfig.chestRadius()))) {
            if (--checks < 0 || p.distToCenterSqr(thief.position()) >= distance) break;
            if (visitedBoxes.containsKey(p)) continue;
            var inventory = ThiefStorage.available(level, p);
            if (inventory == null || ThiefStorage.lidObstruction(level, p) != null) continue;
            int value = valuableSlots(inventory);
            if (value == 0) continue;
            if (!canReach(level, p)) {
                if (paths-- <= 0) break;
                var path = thief.pathToStorage(approachPositions(level, p), p);
                if (path == null || !path.canReach()) continue;
            }
            queuedBoxes.addFirst(new BoxCandidate(p, value));
            return true;
        }
        return false;
    }

    private void allowApproachTime() {
        int travel = route == null ? 0 : approachTicks(route);
        if (swim != null) deadline = Math.max(deadline, thief.tickCount + travel + swim.ticks() + 80);
        if (tunnel != null) deadline = Math.max(deadline, thief.tickCount + travel + tunnel.ticks() + 100);
        if (scaffold == null) return;
        deadline = Math.max(deadline, thief.tickCount + travel + scaffold.workTicks() + 60);
    }

    private void beginSearch(ServerLevel level, BlockPos pos) {
        var storage = ThiefStorage.available(level, pos);
        if (storage == null || !ForgeEventFactory.getMobGriefingEvent(level, thief)) {
            finished = true;
            return;
        }
        stopAtBox();
        var obstruction = ThiefStorage.lidObstruction(level, pos);
        if (obstruction == null) {
            NpcStorageLids.open(level, pos, thief);
            stealAfter = thief.tickCount + RUMMAGE_TICKS;
            return;
        }
        if (accessCuts < MAX_ACCESS_CUTS && startDig(level, obstruction, false)) return;
        var blocked = ThiefStorage.blockedHalf(level, pos);
        if (blocked == null || !startDig(level, blocked, true)) finished = true;
    }

    private void stopAtBox() {
        thief.getNavigation().stop();
        thief.setSprinting(false);
        thief.setDeltaMovement(0, thief.getDeltaMovement().y, 0);
    }

    private boolean startDig(ServerLevel level, BlockPos pos, boolean chest) {
        if (!level.hasChunkAt(pos) || !digReach(level, pos) || !ForgeEventFactory.getMobGriefingEvent(level, thief))
            return false;
        var state = level.getBlockState(pos);
        var tool = digTool(level, pos, state, chest);
        if (tool.isEmpty()) return false;
        int ticks = ThiefMining.ticks(level, pos, state, tool);
        stopAtBox();
        digging = new Dig(pos.immutable(), state, thief.tickCount, ticks, chest);
        thief.swing(InteractionHand.MAIN_HAND);
        level.destroyBlockProgress(thief.getId(), pos, 0);
        return true;
    }

    private boolean digReach(ServerLevel level, BlockPos pos) {
        var eyes = thief.getEyePosition();
        var lower = ThiefStorage.lowerEyePosition(thief.position());
        return pos.closerToCenterThan(eyes, REACH) && ThiefStorage.visibleFrom(thief, level, eyes, pos)
                || pos.closerToCenterThan(lower, REACH) && ThiefStorage.visibleFrom(thief, level, lower, pos);
    }

    private static ItemStack digTool(ServerLevel level, BlockPos pos, BlockState state, boolean chest) {
        if (!chest) return ThiefMining.tool(level, pos, state);
        return state.getBlock() instanceof ChestBlock && ThiefStorage.available(level, pos) != null
                && ThiefMining.breakable(level, pos, state) ? new ItemStack(Items.IRON_AXE) : ItemStack.EMPTY;
    }

    private void digTick(ServerLevel level, BlockPos box) {
        var dig = digging;
        if (!level.hasChunkAt(dig.pos()) || !level.hasChunkAt(box)
                || level.getBlockState(dig.pos()) != dig.state() || !digReach(level, dig.pos())) {
            clearDig(level);
            return;
        }
        var spot = dig.pos().getCenter();
        thief.getLookControl().setLookAt(spot.x, spot.y, spot.z);
        int elapsed = thief.tickCount - dig.start();
        if (elapsed < dig.duration()) {
            if (elapsed % 3 == 0) level.destroyBlockProgress(thief.getId(), dig.pos(), 10 * elapsed / dig.duration());
            return;
        }
        // Revalidate inventory before each change as well as on the periodic route check.
        var storage = ThiefStorage.available(level, box);
        if (storage == null || valuableSlots(storage) == 0) {
            finished = true;
            clearDig(level);
            return;
        }
        var tool = digTool(level, dig.pos(), dig.state(), dig.chest());
        if (!tool.isEmpty() && ForgeEventFactory.getMobGriefingEvent(level, thief)
                && dig.state().canEntityDestroy(level, dig.pos(), thief)
                && ForgeEventFactory.onEntityDestroyBlock(thief, dig.pos(), dig.state())) {
            if (dig.chest()) {
                if (dig.pos().equals(ThiefStorage.blockedHalf(level, box)) && takeValuables(storage)) {
                    level.destroyBlock(dig.pos(), true, thief);
                    boxLooted = true;
                    recordTheft();
                }
                finished = true;
            } else if (level.destroyBlock(dig.pos(), false, thief)) {
                if (ThiefMining.harvestable(dig.state(), tool)) Block.dropResources(dig.state(), level, dig.pos(), null, thief, tool);
                accessCuts++;
                // Progress bought another planning window, never a renewed digging allowance.
                routeRetries = 0;
                deadline = Math.max(deadline, thief.tickCount + 120);
                nextRouteCheck = thief.tickCount;
            } else finished = true;
        } else finished = true;
        clearDig(level);
    }

    private void clearDig(ServerLevel level) {
        if (digging != null) level.destroyBlockProgress(thief.getId(), digging.pos(), -1);
        digging = null;
    }

    private static int valuableSlots(ThiefStorage.Storage storage) {
        int count = 0;
        for (int slot = 0; slot < storage.slots(); slot++) {
            if (ThiefValues.valuable(storage.extract(slot, 1, true)) && ++count == ThiefEntity.THEFT_SLOTS) break;
        }
        return count;
    }

    private void recordTheft() {
        queuedBoxes.clear();
        boxSweep = Collections.emptyIterator();
        lookingForMore = thief.hasFreeSlot();
        if (!lookingForMore && thief.lootEscapeOrigin() == null) thief.retreatWithLoot();
    }

    private void finishRaid() {
        if (!lookingForMore) return;
        lookingForMore = false;
        if (thief.lootEscapeOrigin() == null) thief.retreatWithLoot();
    }

    private boolean takeValuables(ThiefStorage.Storage storage) {
        boolean changed = false;
        for (int slot = 0; slot < storage.slots() && thief.hasFreeSlot(); slot++) {
            int amount = thief.capacityFor(storage.extract(slot, 1, true));
            if (amount > 0 && thief.keep(storage.extract(slot, amount, false)) > 0) changed = true;
        }
        if (changed) storage.setChanged();
        return changed;
    }

    static boolean inHookRange(BlockPos feet, BlockPos box) {
        return ThiefStorage.inRange(box, feet.getCenter(), HOOK_RADIUS);
    }

    private boolean canReach(ServerLevel level, BlockPos pos) {
        if (!inHookRange(thief.blockPosition(), pos)
                || !ThiefStorage.visibleForTheft(thief, level, thief.position(), pos)) return false;
        var lid = ThiefStorage.lidObstruction(level, pos);
        return lid == null || digReach(level, lid) || digReach(level, pos);
    }

    private void remember(BlockPos pos, int ticks) {
        visitedBoxes.merge(pos, thief.tickCount + ticks, Math::max);
    }

    private static boolean valid(ItemEntity item) {
        return item.isAlive() && !item.hasPickUpDelay() && ThiefValues.valuable(item.getItem())
                && item.level() instanceof ServerLevel level && !ThiefExchange.protects(level, item.blockPosition());
    }
}
