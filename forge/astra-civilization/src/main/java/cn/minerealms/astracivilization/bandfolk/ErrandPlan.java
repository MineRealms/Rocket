package cn.minerealms.astracivilization.bandfolk;

import java.util.*;

/** Immutable planning inputs. Only the executor may read or change the level. */
final class ErrandPlan {
    enum Goal { SAFETY, EAT, DELIVER, ROUTINE }
    enum Reason { NONE, EMPTY, LOCKED, DOOR, BLOCKED, FULL, BAG_FULL, RESERVED, GONE, DENIED,
        NO_HELPER, STALE, FIRE, HUNGRY, TIMEOUT, CANCELLED, MISMATCH, WRONG_ORDER, NO_ROUTE }

    static Goal choose(int hunger, boolean fire, int loyalty, boolean likesHauling,
                       boolean carrying, long remaining, Goal previous) {
        if (fire) return Goal.SAFETY;
        // HandRecovery can consume food for hunger at 80. Below that, keep working.
        int need = hunger >= 80 ? 200 : hunger / 3;
        int delivery = 28 + loyalty / 4 + (likesHauling ? 10 : 0) + (carrying ? 35 : 0)
                + (remaining < 1200 ? 20 : 0);
        int routine = previous == Goal.ROUTINE ? 32 : 25;
        // Hysteresis keeps a commitment stable when urgency changes by a few points.
        if (previous == Goal.DELIVER) delivery += 8;
        if (previous == Goal.EAT && hunger >= 80) need += 8;
        if (need > delivery) return Goal.EAT;
        return delivery >= routine ? Goal.DELIVER : Goal.ROUTINE;
    }

    // In the predicted state, an unverified source might contain stock. The executor never assumes it does.
    private static final int AT_SOURCE = 1, VERIFIED = 2, CARRY = 4, AT_DEST = 8, DONE = 16;
    enum Action {
        APPROACH(0, AT_SOURCE, 1), VERIFY(AT_SOURCE, VERIFIED, 2), TAKE(VERIFIED, CARRY, 2),
        TRANSPORT(CARRY, AT_DEST, 1), DEPOSIT(AT_DEST, DONE, 2),
        ASK(0, 0, 6), DELEGATE(0, 0, 14), WAIT(0, 0, 20), ESCAPE(0, 0, 1);

        final int requires, adds, ticks;
        Action(int requires, int adds, int ticks) {
            this.requires = requires;
            this.adds = adds;
            this.ticks = ticks;
        }
        boolean applies(int facts) {
            return adds != 0 && (facts & requires) == requires && (facts & adds) == 0
                    && !((facts & CARRY) != 0 && (this == APPROACH || this == VERIFY));
        }
    }

    record Result(Action action, Reason reason, boolean changed, int moved) {
        static Result fail(Action action, Reason reason) { return new Result(action, reason, false, 0); }
        static Result ok(Action action, int moved) { return new Result(action, Reason.NONE, true, moved); }
    }

    record Option(long source, long destination, boolean here, boolean checked, boolean atDestination,
                  boolean carrying, double approach, double transport, double uncertainty) {}
    record Plan(Action first, long source, long destination, double cost) {}
    private record Node(int facts, Action first, double cost) {}

    static Plan best(List<Option> choices, boolean canAsk, boolean canDelegate) {
        Plan best = null;
        for (var option : choices) {
            Plan plan = search(option);
            if (plan != null && (best == null || plan.cost < best.cost)) best = plan;
        }
        if (canAsk && (best == null || best.cost > 28 && choices.stream().allMatch(c -> c.uncertainty > 0)))
            return new Plan(Action.ASK, 0, 0, Action.ASK.ticks);
        if (best == null && canDelegate) return new Plan(Action.DELEGATE, 0, 0, Action.DELEGATE.ticks);
        return best == null ? new Plan(Action.WAIT, 0, 0, Action.WAIT.ticks) : best;
    }

    private static final Action[] STEPS = {Action.APPROACH, Action.VERIFY, Action.TAKE, Action.TRANSPORT, Action.DEPOSIT};

    private static Plan search(Option option) {
        int start = option.carrying ? CARRY | (option.atDestination ? AT_DEST : 0)
                : option.here ? AT_SOURCE | (option.checked ? VERIFIED : 0) : 0;
        var open = new PriorityQueue<Node>(Comparator.comparingDouble(Node::cost));
        open.add(new Node(start, null, option.uncertainty));
        int visited = 0;
        while (!open.isEmpty()) {
            var n = open.remove();
            if ((n.facts & DONE) != 0) return new Plan(n.first, option.source, option.destination, n.cost);
            if ((visited & (1 << n.facts)) != 0) continue;
            visited |= 1 << n.facts;
            for (Action action : STEPS) {
                if (!action.applies(n.facts)) continue;
                double cost = action.ticks;
                if (action == Action.APPROACH) cost += option.approach;
                if (action == Action.TRANSPORT) cost += option.transport;
                open.add(new Node(n.facts | action.adds, n.first == null ? action : n.first, n.cost + cost));
            }
        }
        return null;
    }

    static double routeCost(double distance, int reached, int blocked, long ticks, long age) {
        double estimate = distance * 3;
        int trials = reached + blocked;
        if (trials == 0 || age >= 24000) return estimate;
        double recent = Math.max(0, 1 - age / 24000.0);
        return estimate + recent * (50.0 * blocked / trials + 0.25 * (ticks / (double) trials - estimate));
    }

    private ErrandPlan() {}
}
