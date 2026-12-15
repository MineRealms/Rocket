package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

/** Uses vanilla ground navigation while keeping routine routes on stairs and supported paths. */
final class HandNavigation extends GroundPathNavigation {
    private static final double MAX_STEP_DOWN = 1.25;
    private Node lastNode;
    private Node intendedNode;
    private double groundedY;
    private BlockPos failedFrom;
    private BlockPos failedTo;
    private long retryStepAt;

    HandNavigation(Mob mob, Level level) {
        super(mob, level);
    }

    @Override protected PathFinder createPathFinder(int maxNodes) {
        nodeEvaluator = new WalkNodeEvaluator() {
            @Override public int getNeighbors(Node[] neighbors, Node from) {
                int found = super.getNeighbors(neighbors, from);
                int accepted = 0;
                double floor = Double.NaN;
                for (int i = 0; i < found; i++) {
                    var candidate = neighbors[i];
                    var destination = candidate.asBlockPos();
                    if (from.y > candidate.y) {
                        if (Double.isNaN(floor)) floor = getFloorLevel(from.asBlockPos());
                        if (floor - getFloorLevel(destination) > MAX_STEP_DOWN) continue;
                    }
                    if (HandNavigation.this.level.getGameTime() < retryStepAt && destination.equals(failedTo)
                            && from.asBlockPos().equals(failedFrom)) continue;
                    neighbors[accepted++] = candidate;
                }
                return accepted;
            }
        };
        nodeEvaluator.setCanPassDoors(true);
        nodeEvaluator.setCanOpenDoors(true);
        return new PathFinder(nodeEvaluator, maxNodes);
    }

    @Override protected void followThePath() {
        var next = path.getNextNode();
        var previous = path.getPreviousNode();
        int following = path.getNextNodeIndex() + 1;
        boolean changesHeight = (previous != null && previous.y != next.y)
                || (following < path.getNodeCount() && path.getNode(following).y != next.y);
        if (!changesHeight) {
            super.followThePath();
            return;
        }

        // Center on the tread before advancing around a corner or onto the next flight.
        var step = path.getNextEntityPos(mob);
        if (Math.abs(mob.getX() - step.x) < .27 && Math.abs(mob.getZ() - step.z) < .27
                && Math.abs(mob.getY() - getGroundY(step)) < .65) path.advance();
        doStuckDetection(getTempMobPos());
    }

    @Override public void tick() {
        if (!isDone() && lastNode != null && !mob.onGround() && !mob.isInWater()
                && groundedY - mob.getY() > MAX_STEP_DOWN && mob.getDeltaMovement().y < 0) {
            failedFrom = lastNode.asBlockPos();
            failedTo = intendedNode.asBlockPos();
            retryStepAt = level.getGameTime() + 160;
            stop();
        }
        super.tick();
        if (isDone() || mob.isInWater() || mob.isPassenger()) {
            lastNode = null;
            intendedNode = null;
        } else if (mob.onGround()) {
            lastNode = path.getPreviousNode();
            intendedNode = path.getNextNode();
            groundedY = mob.getY();
        }
    }
}
