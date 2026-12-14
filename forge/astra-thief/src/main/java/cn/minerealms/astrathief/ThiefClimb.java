package cn.minerealms.astrathief;

import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

final class ThiefClimb {
    static final int MAX_JUMP_DOWN = 10;
    private static final int MAX_HEIGHT = 16;
    private static final int STALL_TICKS = 12;
    private static final double RISE_SPEED = 0.38;
    private static final double DESCENT_SPEED = 0.56;
    private static final double LIP_CLEARANCE = 0.04;
    private final BlockPos base;
    private final Direction wallSide;
    private final BlockPos top;
    private int deadline;
    private boolean gripping;
    private boolean mounting;
    @Nullable private BlockPos landing;
    private boolean startsOnLedge;
    private boolean descending;
    @Nullable private Vec3 movementCheckpoint;
    private int movementPhase;
    private int stalledAt;

    record Approach(ThiefClimb climb, @Nullable Path path) {}

    private ThiefClimb(BlockPos base, Direction wallSide, BlockPos top, int deadline) {
        this.base = base;
        this.wallSide = wallSide;
        this.top = top;
        this.deadline = deadline;
    }

    @Nullable static ThiefClimb find(ServerLevel level, ThiefEntity thief, BlockPos base, Direction side) {
        var wall = base.relative(side);
        if (!level.hasChunkAt(base) || !level.hasChunkAt(wall)) return null;
        int height = 0;
        while (height < MAX_HEIGHT && face(level, wall.above(height), side.getOpposite())) {
            if (!clear(level, base.above(height))) return null;
            height++;
        }
        var top = wall.above(height);
        if (height == 0 || !clear(level, base.above(height)) || !clear(level, base.above(height + 1))
                || !walkableTop(level, top)) return null;
        return new ThiefClimb(base.immutable(), side, top, thief.tickCount + 40 + height * 4);
    }

    BlockPos top() {
        return top;
    }

    BlockPos base() {
        return base;
    }

    @Nullable BlockPos landing() {
        return landing;
    }

    int deadline() {
        return deadline;
    }

    void allowApproachTime(int ticks) {
        deadline += ticks;
    }

    ThiefClimb crossingTo(BlockPos ground) {
        landing = ground.immutable();
        deadline += 16 + 4 * (top.getY() - ground.getY());
        deadline += 6 * (Math.abs(top.getX() - ground.getX()) + Math.abs(top.getZ() - ground.getZ()));
        return this;
    }

    @Nullable static ThiefClimb downFromLedge(ServerLevel level, ThiefEntity thief, BlockPos crest, Direction outward) {
        var column = crest.relative(outward);
        if (!ThiefClimb.walkableTop(level, crest) || !level.hasChunkAt(column)
                || !clear(level, column) || !clear(level, column.above())) return null;
        boolean continuousFace = true;
        for (int y = crest.getY() - 1; y > level.getMinBuildHeight(); y--) {
            int drop = crest.getY() - y;
            var feet = column.atY(y);
            continuousFace &= face(level, crest.atY(y), outward);
            if (!clear(level, feet) || drop > MAX_JUMP_DOWN && !continuousFace) return null;
            if (!walkableTop(level, feet)) continue;
            var descent = new ThiefClimb(crest.immutable(), outward, crest.immutable(), thief.tickCount + 30);
            descent.startsOnLedge = true;
            return descent.crossingTo(feet);
        }
        return null;
    }

    @Nullable static ThiefClimb fromLedge(ServerLevel level, ThiefEntity thief, BlockPos top, Direction side) {
        var outside = top.relative(side.getOpposite());
        if (!level.hasChunkAt(outside) || !clear(level, outside) || !clear(level, outside.above())) return null;
        for (int height = 1; height <= MAX_HEIGHT; height++) {
            var base = outside.below(height);
            if (!clear(level, base) || !face(level, top.below(height), side.getOpposite())) return null;
            var floor = base.below();
            var state = level.getBlockState(floor);
            if (state.getFluidState().isEmpty() && !state.is(Blocks.MAGMA_BLOCK)
                    && state.isFaceSturdy(level, floor, Direction.UP)) {
                return new ThiefClimb(base, side, top, thief.tickCount + 40 + height * 4);
            }
        }
        return null;
    }

    @Nullable static Approach reachable(ThiefEntity thief, Map<BlockPos, ThiefClimb> choices) {
        return reachable(thief, choices, targets -> thief.getNavigation().createPath(targets, 0));
    }

    @Nullable static Approach reachable(ThiefEntity thief, Map<BlockPos, ThiefClimb> choices,
                                        Function<Set<BlockPos>, Path> findPath) {
        var current = choices.get(thief.blockPosition());
        if (current != null) return new Approach(current, null);
        if (choices.isEmpty()) return null;
        var path = findPath.apply(choices.keySet());
        if (path == null || !path.canReach()) return null;
        var climb = choices.get(path.getTarget());
        return climb == null ? null : new Approach(climb, path);
    }

    boolean reachedTop(ThiefEntity thief) {
        var feet = thief.position();
        var center = Vec3.atBottomCenterOf(top);
        return feet.y >= center.y && feet.subtract(center).horizontalDistanceSqr() < 0.025;
    }

    boolean completed(ThiefEntity thief) {
        if (landing == null) return reachedTop(thief);
        var offset = thief.position().subtract(Vec3.atBottomCenterOf(landing));
        return Math.abs(offset.y) < .16 && offset.horizontalDistanceSqr() < .04;
    }

    boolean tick(ServerLevel level, ThiefEntity thief, double approachSpeed) {
        if (thief.tickCount >= deadline || !walkableTop(level, top) || completed(thief) || hasStalled(thief)) return false;
        if (landing != null && (descending || reachedTop(thief))) {
            if (!descending) thief.getNavigation().stop();
            descending = true;
            return descend(level, thief, landing);
        }
        if (startsOnLedge) {
            if (!thief.getNavigation().isDone()) return true;
            var offset = Vec3.atBottomCenterOf(top).subtract(thief.position());
            return Math.abs(offset.y) < .35 && align(level, thief, offset);
        }
        var feet = thief.position();
        var center = Vec3.atBottomCenterOf(top);

        var edge = Vec3.atBottomCenterOf(base).relative(wallSide, 0.49 - thief.getBbWidth() / 2);
        if (!gripping) {
            var offset = edge.subtract(feet);
            if (Math.abs(offset.y) > 0.8 || offset.horizontalDistanceSqr() > 0.45
                    || thief.getBlockX() != base.getX() || thief.getBlockZ() != base.getZ()) {
                if (!thief.getNavigation().isDone()) return true;
                return Math.abs(offset.y) < .35 && align(level, thief, offset);
            }
            thief.getNavigation().stop();
            thief.getMoveControl().setWantedPosition(feet.x, feet.y, feet.z, 0);
            thief.setYRot(wallSide.toYRot());
            if (offset.horizontalDistanceSqr() > 0.0225) {
                guide(thief, offset, thief.getDeltaMovement().y);
                return true;
            }
            gripping = true;
        }
        if (!mounting && feet.y < center.y
                && !face(level, base.relative(wallSide).atY(thief.getBlockY()), wallSide.getOpposite())) return false;
        mounting |= feet.y >= center.y + LIP_CLEARANCE;
        var aim = mounting ? center : edge;
        double rise = mounting && feet.y >= center.y ? 0.02
                : Math.min(RISE_SPEED, center.y + LIP_CLEARANCE - feet.y + 0.015);
        thief.climbing(true);
        thief.setYRot(wallSide.toYRot());
        thief.fallDistance = 0;
        guide(thief, aim.subtract(feet), rise);
        return true;
    }

    private boolean descend(ServerLevel level, ThiefEntity thief, BlockPos ground) {
        if (!walkableTop(level, ground)) return false;
        var feet = thief.position();
        var offset = Vec3.atBottomCenterOf(ground).subtract(feet);
        boolean crossingCrest = feet.y >= top.getY() && offset.horizontalDistanceSqr() > .025;
        boolean jumpDown = top.getY() - ground.getY() <= MAX_JUMP_DOWN;
        var next = ground.atY(Math.max(ground.getY(), Mth.floor(feet.y - DESCENT_SPEED)));
        if (!crossingCrest && (!clear(level, next) || !clear(level, next.above()))) return false;
        if (jumpDown) {
            thief.climbing(false);
            guide(thief, offset, thief.getDeltaMovement().y, .34);
        } else {
            if (!crossingCrest && !face(level, next.relative(wallSide.getOpposite()), wallSide)) return false;
            thief.slideDownWall(!crossingCrest);
            thief.setYRot(wallSide.getOpposite().toYRot());
            thief.fallDistance = 0;
            guide(thief, offset, crossingCrest ? .018 : Math.max(-DESCENT_SPEED, offset.y), .28);
        }
        return true;
    }

    private boolean hasStalled(ThiefEntity thief) {
        var feet = thief.position();
        int phase = descending ? (feet.y >= top.getY() ? 3 : 4) : gripping ? (mounting ? 2 : 1) : 0;
        boolean advancing = movementCheckpoint == null || phase != movementPhase;
        if (!advancing) {
            advancing = switch (phase) {
                case 1 -> feet.y - movementCheckpoint.y >= .15;
                case 2, 3 -> {
                    var goal = Vec3.atBottomCenterOf(phase == 2 ? top : landing);
                    yield movementCheckpoint.subtract(goal).horizontalDistance()
                            - feet.subtract(goal).horizontalDistance() >= .15;
                }
                case 4 -> movementCheckpoint.y - feet.y >= .15;
                default -> feet.distanceToSqr(movementCheckpoint) >= .04;
            };
        }
        if (advancing) {
            movementCheckpoint = feet;
            movementPhase = phase;
            stalledAt = thief.tickCount;
        }
        return thief.tickCount - stalledAt >= STALL_TICKS;
    }

    private static boolean align(ServerLevel level, ThiefEntity thief, Vec3 offset) {
        if (offset.horizontalDistanceSqr() > 1.44) return false;
        var step = new Vec3(Mth.clamp(offset.x, -.23, .23), 0, Mth.clamp(offset.z, -.23, .23));
        if (!level.noCollision(thief, thief.getBoundingBox().move(step))) return false;
        guide(thief, offset, thief.getDeltaMovement().y);
        return true;
    }

    private static void guide(ThiefEntity thief, Vec3 offset, double rise) {
        guide(thief, offset, rise, .23);
    }

    private static void guide(ThiefEntity thief, Vec3 offset, double vertical, double horizontalLimit) {
        thief.setDeltaMovement(Mth.clamp(offset.x, -horizontalLimit, horizontalLimit),
                vertical, Mth.clamp(offset.z, -horizontalLimit, horizontalLimit));
    }

    static void release(ThiefEntity thief) {
        if (thief.climbing()) {
            thief.climbing(false);
            thief.setDeltaMovement(0, Math.min(0, thief.getDeltaMovement().y), 0);
        }
    }

    static boolean walkableTop(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && clear(level, pos) && clear(level, pos.above())
                && !level.getBlockState(pos.below()).is(Blocks.MAGMA_BLOCK) && face(level, pos.below(), Direction.UP);
    }

    private static boolean clear(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        return state.getFluidState().isEmpty() && !state.is(BlockTags.FIRE) && !state.is(Blocks.POWDER_SNOW)
                && state.getCollisionShape(level, pos).isEmpty();
    }

    private static boolean face(ServerLevel level, BlockPos pos, Direction side) {
        return level.getBlockState(pos).isFaceSturdy(level, pos, side);
    }
}
