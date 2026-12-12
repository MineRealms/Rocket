package cn.minerealms.astrathief;

import cn.minerealms.astrathief.storage.NpcStorageLids;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;

final class ThiefTheftGoal extends Goal {
    private static final int BOX_RADIUS = 8;
    private static final int DROP_RADIUS = 7;
    private static final int PATH_BUDGET = 8;
    private static final int REVISIT_TICKS = 160;
    private static final int RUMMAGE_TICKS = 8;
    private static final int BREAK_TICKS = 18;
    private static final double REACH = 2.6;

    private final ThiefEntity thief;
    private final Map<BlockPos, Integer> visitedBoxes = new HashMap<>();
    private int nextSearch;
    private int deadline;
    private int stealAfter = -1;
    @Nullable private ItemEntity loot;
    @Nullable private BlockPos targetBox;
    @Nullable private BlockPos digging;
    @Nullable private Path route;
    private boolean finished;

    ThiefTheftGoal(ThiefEntity thief) {
        this.thief = thief;
        nextSearch = thief.getId() & 15;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override public boolean canUse() {
        if (thief.tickCount < nextSearch || !thief.hasFreeSlot() || thief.danger() != null
                || !(thief.level() instanceof ServerLevel level)) return false;
        nextSearch = thief.tickCount + 30 + (thief.getId() & 7);
        if (!ForgeEventFactory.getMobGriefingEvent(level, thief)) return false;
        visitedBoxes.values().removeIf(until -> until <= thief.tickCount);
        return findBox(level) || findDrop(level);
    }

    private boolean findBox(ServerLevel level) {
        int pathsLeft = PATH_BUDGET;
        var navigation = thief.getNavigation();
        for (var pos : ThiefStorage.nearby(level, thief, BOX_RADIUS)) {
            if (visitedBoxes.containsKey(pos) || ThiefStorage.available(level, pos) == null) continue;
            if (canReach(level, pos)) {
                targetBox = pos;
                return true;
            }
            for (var direction : Direction.Plane.HORIZONTAL) {
                var stand = pos.relative(direction);
                if (!ThiefEscapeGoal.walkable(level, stand)) continue;
                if (pathsLeft-- <= 0) return false;
                var path = navigation.createPath(stand, 0);
                if (path != null && path.canReach()) {
                    targetBox = pos;
                    route = path;
                    return true;
                }
            }
            remember(pos);
        }
        return false;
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
        deadline = thief.tickCount + 110;
        if (route != null) thief.getNavigation().moveTo(route, 1.05);
        else thief.getNavigation().stop();
    }

    @Override public void stop() {
        if (targetBox != null) remember(targetBox);
        loot = null;
        targetBox = null;
        if (digging != null && thief.level() instanceof ServerLevel level) {
            level.destroyBlockProgress(thief.getId(), digging, -1);
            digging = null;
        }
        route = null;
        stealAfter = -1;
        thief.getNavigation().stop();
        nextSearch = thief.tickCount + 30;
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
                leftover.shrink(thief.keep(loot.getItem()));
                if (leftover.isEmpty()) loot.discard();
                else loot.setItem(leftover);
                finished = true;
            } else {
                finished = thief.getNavigation().isDone();
            }
        } else {
            finished = true;
        }
    }

    private void tryBox(ServerLevel level, BlockPos pos) {
        var look = Vec3.atCenterOf(pos);
        thief.getLookControl().setLookAt(look.x, look.y, look.z);
        if (!canReach(level, pos)) {
            finished = stealAfter >= 0 || thief.getNavigation().isDone();
            return;
        }
        if (stealAfter < 0) {
            beginSearch(level, pos);
            return;
        }
        if (thief.tickCount < stealAfter) {
            if (digging != null && thief.tickCount % 3 == 0) {
                level.destroyBlockProgress(thief.getId(), digging, (BREAK_TICKS - stealAfter + thief.tickCount) * 10 / BREAK_TICKS);
            }
            return;
        }
        var storage = ThiefStorage.available(level, pos);
        if (storage != null && ForgeEventFactory.getMobGriefingEvent(level, thief)
                && Objects.equals(digging, ThiefStorage.blockedHalf(level, pos))) {
            if (takeValuables(storage) && digging != null) level.destroyBlock(digging, true, thief);
        }
        finished = true;
    }

    private void beginSearch(ServerLevel level, BlockPos pos) {
        var storage = ThiefStorage.available(level, pos);
        if (storage == null || !ForgeEventFactory.getMobGriefingEvent(level, thief)) {
            finished = true;
            return;
        }
        thief.getNavigation().stop();
        var blocked = ThiefStorage.blockedHalf(level, pos);
        if (blocked == null) {
            NpcStorageLids.open(level, pos, thief);
            stealAfter = thief.tickCount + RUMMAGE_TICKS;
        } else if (blocked.closerToCenterThan(thief.position(), REACH) && hasValuables(storage)) {
            digging = blocked;
            thief.swing(InteractionHand.MAIN_HAND);
            level.destroyBlockProgress(thief.getId(), digging, 0);
            stealAfter = thief.tickCount + BREAK_TICKS;
        } else {
            finished = true;
        }
    }

    private static boolean hasValuables(Container storage) {
        for (int slot = 0; slot < storage.getContainerSize(); slot++) {
            if (ThiefValues.valuable(storage.getItem(slot))) return true;
        }
        return false;
    }

    private boolean takeValuables(Container storage) {
        boolean changed = false;
        for (int slot = 0; slot < storage.getContainerSize() && thief.hasFreeSlot(); slot++) {
            int quantity = thief.keep(storage.getItem(slot));
            if (quantity > 0) {
                storage.removeItem(slot, quantity);
                changed = true;
            }
        }
        if (changed) storage.setChanged();
        return changed;
    }

    private boolean canReach(ServerLevel level, BlockPos pos) {
        return pos.closerToCenterThan(thief.position(), REACH) && ThiefStorage.visible(thief, level, pos);
    }

    private void remember(BlockPos pos) {
        visitedBoxes.put(pos, thief.tickCount + REVISIT_TICKS);
    }

    private static boolean valid(ItemEntity item) {
        return item.isAlive() && !item.hasPickUpDelay() && ThiefValues.valuable(item.getItem());
    }
}
