package cn.minerealms.ImmersiveAstra.launch.physics;

import cn.minerealms.ImmersiveAstra.launch.physics.SweptBox.Hit;
import cn.minerealms.ImmersiveAstra.launch.physics.SweptBox.V;

import java.util.ArrayList;
import java.util.List;

/** Continuous separating-axis test for a player's AABB against one actual mesh face. */
public final class SweptTriangle implements SweptBox.Obstacle {
    private static final double EPSILON = 1e-8;
    private static final List<V> WORLD_AXES = List.of(new V(1, 0, 0), new V(0, 1, 0), new V(0, 0, 1));
    private record Projection(V axis, double min, double max) {}

    private final V origin;
    private final List<Projection> projections;
    private final Object owner;

    public SweptTriangle(V a, V b, V c, Object owner) {
        origin = a;
        this.owner = owner;
        V ab = b.sub(a), ac = c.sub(a);
        var axes = new ArrayList<>(WORLD_AXES);
        axes.add(ab.cross(ac));
        for (var edge : List.of(ab, c.sub(b), ac)) {
            for (var axis : WORLD_AXES) axes.add(axis.cross(edge));
        }
        projections = axes.stream().filter(axis -> axis.lengthSquared() > EPSILON * EPSILON)
                .map(axis -> axis.mul(1 / Math.sqrt(axis.lengthSquared())))
                .map(axis -> new Projection(axis, Math.min(0, Math.min(ab.dot(axis), ac.dot(axis))),
                        Math.max(0, Math.max(ab.dot(axis), ac.dot(axis))))).toList();
    }

    @Override
    public Hit sweep(V center, V half, V motion) {
        V relative = center.sub(origin);
        double enter = Double.NEGATIVE_INFINITY, exit = Double.POSITIVE_INFINITY;
        V normal = null;
        for (var p : projections) {
            double radius = radius(half, p.axis);
            double position = relative.dot(p.axis), speed = motion.dot(p.axis);
            double lo = p.min - radius, hi = p.max + radius;
            if (Math.abs(speed) < EPSILON) {
                if (position <= lo + EPSILON || position >= hi - EPSILON) return null;
                continue;
            }
            double start = (lo - position) / speed, end = (hi - position) / speed;
            double first = Math.min(start, end);
            if (first > enter) {
                enter = first;
                normal = speed > 0 ? p.axis.mul(-1) : p.axis;
            }
            exit = Math.min(exit, Math.max(start, end));
            if (enter > exit + EPSILON) return null;
        }
        // Existing intersections can move out, including after a teleport into a wall.
        if (normal == null || enter < -1e-6 || exit < 0 || enter > 1 || motion.dot(normal) >= -EPSILON) return null;
        return new Hit(Math.max(0, enter), normal, owner);
    }

    @Override
    public V penetration(V center, V half) {
        V relative = center.sub(origin), push = null;
        double least = Double.POSITIVE_INFINITY;
        for (var p : projections) {
            double radius = radius(half, p.axis), position = relative.dot(p.axis);
            double lower = position - p.min + radius, upper = p.max + radius - position;
            if (lower <= EPSILON || upper <= EPSILON) return null;
            double distance = Math.min(lower, upper);
            if (distance < least) {
                least = distance;
                push = p.axis.mul(lower < upper ? -distance : distance);
            }
        }
        return push;
    }

    private static double radius(V half, V axis) {
        return Math.abs(axis.x()) * half.x() + Math.abs(axis.y()) * half.y() + Math.abs(axis.z()) * half.z();
    }
}
