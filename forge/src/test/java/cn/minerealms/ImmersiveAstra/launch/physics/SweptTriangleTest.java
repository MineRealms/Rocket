package cn.minerealms.ImmersiveAstra.launch.physics;

import cn.minerealms.ImmersiveAstra.launch.physics.SweptBox.V;

import java.util.List;

public final class SweptTriangleTest {
    private static final V HALF = new V(.25, .25, .25);
    private static final SweptTriangle DECK = new SweptTriangle(new V(0, 0, 0), new V(4, 0, 0), new V(0, 0, 4), "deck");

    public static void main(String[] args) {
        catchesAPlayerCrossingADeckInOneTick();
        leavesTheEmptyCornerOfTheFaceBoundsOpen();
        doesNotStopWalkingAlongTheSurface();
        catchesHorizontalMotionOnEitherSideOfAShell();
        System.out.println("Elevator mesh collision: four continuous sweep scenarios passed");
    }

    private static void catchesAPlayerCrossingADeckInOneTick() {
        var result = SweptBox.clip(new V(1, 2, 1), HALF, new V(0, -4, 0), List.of(DECK));
        require(Math.abs(result.delta().y() + 1.75) < 1e-6 && result.support().normal().y() == 1,
                "Downward sweep should land on the deck");
    }

    private static void leavesTheEmptyCornerOfTheFaceBoundsOpen() {
        require(DECK.sweep(new V(3.5, 2, 3.5), HALF, new V(0, -4, 0)) == null,
                "Empty corner must not stop movement");
        require(DECK.penetration(new V(3.5, 0, 3.5), HALF) == null, "Empty corner must not count as a surface");
    }

    private static void doesNotStopWalkingAlongTheSurface() {
        var motion = new V(2, 0, 0);
        require(motion.equals(SweptBox.clip(new V(.5, .25, .5), HALF, motion, List.of(DECK)).delta()),
                "Motion along the deck should stay tangential");
    }

    private static void catchesHorizontalMotionOnEitherSideOfAShell() {
        var wall = new SweptTriangle(new V(0, 0, 0), new V(0, 4, 0), new V(0, 0, 4), "wall");
        var outside = wall.sweep(new V(-2, 1, 1), HALF, new V(4, 0, 0));
        var inside = wall.sweep(new V(2, 1, 1), HALF, new V(-4, 0, 0));
        require(outside != null && inside != null && Math.abs(outside.time() - .4375) < 1e-9
                && Math.abs(inside.time() - .4375) < 1e-9, "Walls should stop movement from either side");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
