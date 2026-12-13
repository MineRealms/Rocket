package cn.minerealms.astrathief;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.ForgeEventFactory;

final class ThiefScaffold {
    static final int CAPACITY = 16;
    private static final int LANDING_RADIUS = 6;
    private static final int JUMP_TIMEOUT = 18;
    private final BlockPos base;
    private final BlockPos top;
    private int jumpStarted = -1;
    private int placed;

    record Approach(ThiefScaffold scaffold, @Nullable Path path) {}

    private ThiefScaffold(BlockPos base, BlockPos top) {
        this.base = base;
        this.top = top;
    }

    @Nullable static Approach plan(ServerLevel level, ThiefEntity thief, BlockPos box, Set<BlockPos> tried) {
        if (thief.scaffoldBlocks() == 0) return null;
        Map<BlockPos, ThiefScaffold> bases = new HashMap<>();
        for (var candidate : BlockPos.withinManhattan(box, LANDING_RADIUS, 1, LANDING_RADIUS)) {
            if (candidate.distManhattan(box) > LANDING_RADIUS || candidate.getY() < thief.getBlockY()
                    || !level.hasChunkAt(candidate) || !open(level, candidate) || !open(level, candidate.above())
                    || !usefulLanding(level, thief, box, candidate)) continue;
            var base = findBase(level, candidate, thief.scaffoldBlocks(), thief.getBlockY());
            if (base != null && !tried.contains(base)) bases.putIfAbsent(base, new ThiefScaffold(base, candidate.immutable()));
        }
        var current = bases.get(thief.blockPosition());
        if (current != null) return new Approach(current, null);
        var path = thief.pathToStorage(bases.keySet(), box);
        if (path == null || !path.canReach()) return null;
        var scaffold = bases.get(path.getTarget());
        return scaffold == null ? null : new Approach(scaffold, path);
    }

    private static boolean usefulLanding(ServerLevel level, ThiefEntity thief, BlockPos box, BlockPos landing) {
        var feet = Vec3.atBottomCenterOf(landing);
        if (box.closerToCenterThan(feet, ThiefTheftGoal.REACH)
                && ThiefStorage.visibleForTheft(thief, level, feet, box)) return true;
        // The edge of a mushroom cap can be farther from its chest than the thief's arm.
        for (var side : Direction.Plane.HORIZONTAL) {
            var ledge = landing.relative(side);
            if (ledge.distSqr(box) > LANDING_RADIUS * LANDING_RADIUS || !ThiefClimb.walkableTop(level, ledge)) continue;
            if (ThiefStorage.visibleForTheft(thief, level, Vec3.atBottomCenterOf(ledge), box)) return true;
        }
        return false;
    }

    @Nullable private static BlockPos findBase(ServerLevel level, BlockPos top, int supply, int startY) {
        for (int drop = 1; drop <= supply; drop++) {
            var foot = top.below(drop);
            if (!canPlace(level, foot) || foot.getY() < startY - 3) return null;
            if (ThiefClimb.walkableTop(level, foot)) return foot;
        }
        return null;
    }

    boolean completed(ThiefEntity thief) {
        return base.getY() + placed == top.getY() && thief.onGround() && thief.getBlockY() >= top.getY();
    }

    BlockPos base() {
        return base;
    }

    int workTicks() {
        return (top.getY() - base.getY()) * (JUMP_TIMEOUT + 4) + 20;
    }

    boolean tick(ServerLevel level, ThiefEntity thief) {
        if (base.getY() + placed == top.getY()) return !thief.onGround();
        if (placed == 0 && !thief.getNavigation().isDone()) return true;
        var next = base.above(placed);
        var offset = Vec3.atBottomCenterOf(next).subtract(thief.position());
        if (offset.horizontalDistanceSqr() > .64 || !canPlace(level, next)
                || !open(level, next.above()) || !open(level, next.above(2))) return false;
        var velocity = thief.getDeltaMovement();
        thief.setDeltaMovement(Mth.clamp(offset.x, -.12, .12), velocity.y, Mth.clamp(offset.z, -.12, .12));
        if (jumpStarted < 0 && thief.onGround() && Math.abs(offset.y) < .16 && offset.horizontalDistanceSqr() < .01) {
            jumpStarted = thief.tickCount;
            thief.getJumpControl().jump();
        }
        if (jumpStarted < 0) return Math.abs(offset.y) < 1.5;
        if (thief.tickCount - jumpStarted > JUMP_TIMEOUT) return false;
        if (-offset.y < 1.01 || offset.horizontalDistanceSqr() > .04) return true;
        if (!place(level, thief, next)) return false;
        placed++;
        jumpStarted = -1;
        thief.swing(InteractionHand.MAIN_HAND);
        return true;
    }

    private static boolean open(ServerLevel level, BlockPos pos) {
        return !level.isOutsideBuildHeight(pos) && level.getBlockState(pos).isAir();
    }

    private static boolean canPlace(ServerLevel level, BlockPos pos) {
        return open(level, pos) && !ThiefStorage.protectedLand(level, pos);
    }

    private static boolean place(ServerLevel level, ThiefEntity thief, BlockPos pos) {
        var dirt = Blocks.DIRT.defaultBlockState();
        var support = pos.below();
        if (thief.scaffoldBlocks() == 0 || !canPlace(level, pos) || !ForgeEventFactory.getMobGriefingEvent(level, thief)
                || !level.getBlockState(support).isFaceSturdy(level, support, Direction.UP)
                || !level.isUnobstructed(dirt, pos, CollisionContext.empty())) return false;
        var previous = BlockSnapshot.create(level.dimension(), level, pos);
        if (!level.setBlockAndUpdate(pos, dirt)) return false;
        if (ForgeEventFactory.onBlockPlace(thief, previous, Direction.UP)) {
            previous.restore(true, false);
            return false;
        }
        thief.useScaffoldBlock();
        return true;
    }
}
