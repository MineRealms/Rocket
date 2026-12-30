package cn.minerealms.ImmersiveAstra.belt.salvage;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Rigid transform about the fragment's local X axis. World-space envelopes are only
 * for broad phase. Use all five separating axes for AABB vs. tilted cuboid contact.
 */
final class RockPose {
    static final int QUARTER = 60;
    static final double RADIANS = Math.PI / (2.0 * QUARTER);
    private static final double EPS = 1e-8;
    final int phase;
    final double pivot;
    final AABB bounds;
    final List<AABB> boxes;
    final Hull hull;
    private final double cos, sin;

    RockPose(Hull hull, int radius, int phase) {
        this.hull = hull;
        this.phase = phase;
        pivot = radius + .5;
        cos = phase == QUARTER ? 0 : Math.cos(phase * RADIANS);
        sin = phase == QUARTER ? 1 : Math.sin(phase * RADIANS);
        if (phase == 0) {
            bounds = hull.bounds;
            boxes = hull.boxes;
            return;
        }
        var broad = new ArrayList<AABB>(hull.boxes.size());
        AABB all = null;
        for (var b : hull.boxes) {
            // The phase is always within a positive quarter revolution.
            var box = new AABB(b.minX, pivot + (b.minY - pivot) * cos - b.maxZ * sin,
                    (b.minY - pivot) * sin + b.minZ * cos, b.maxX,
                    pivot + (b.maxY - pivot) * cos - b.minZ * sin, (b.maxY - pivot) * sin + b.maxZ * cos);
            broad.add(box);
            all = all == null ? box : all.minmax(box);
        }
        boxes = List.copyOf(broad);
        bounds = all;
    }

    static RockPose of(SalvageBook.Row row) {
        var pose = row.view == null ? null : row.view.pose;
        if (pose != null && pose.hull == row.hull && pose.phase == row.spinPhase) return pose;
        return new RockPose(row.hull, row.naturalRadius, row.spinPhase);
    }

    Vec3 local(Vec3 point) {
        if (phase == 0) return point;
        double dy = point.y - pivot;
        return new Vec3(point.x, pivot + dy * cos + point.z * sin, point.z * cos - dy * sin);
    }

    Vec3 rotate(Vec3 point) {
        if (phase == 0) return point;
        double dy = point.y - pivot;
        return new Vec3(point.x, pivot + dy * cos - point.z * sin, dy * sin + point.z * cos);
    }

    double rayDistance(Vec3 origin, Vec3 start, Vec3 end) {
        var eye = local(start.subtract(origin));
        var stop = local(end.subtract(origin));
        var best = Double.POSITIVE_INFINITY;
        for (var local : hull.boxes) {
            var hit = local.clip(eye, stop);
            if (hit.isPresent()) best = Math.min(best, eye.distanceToSqr(hit.get()));
        }
        return best;
    }

    boolean intersects(Vec3 origin, AABB test) {
        if (phase == 0) return hull.intersects(origin, test);
        var b = test.move(-origin.x, -origin.y, -origin.z);
        if (!bounds.intersects(b)) return false;
        for (int i = 0; i < boxes.size(); i++) {
            if (!boxes.get(i).intersects(b)) continue;
            var local = hull.boxes.get(i);
            if (pivot + (b.minY - pivot) * cos + b.minZ * sin < local.maxY - EPS
                    && pivot + (b.maxY - pivot) * cos + b.maxZ * sin > local.minY + EPS
                    && b.minZ * cos - (b.maxY - pivot) * sin < local.maxZ - EPS
                    && b.maxZ * cos - (b.minY - pivot) * sin > local.minZ + EPS) return true;
        }
        return false;
    }

    // Intersect the allowed displacement intervals for each separating axis.
    // The two body-axis projections are essential near a sloping deck's edges.
    double clip(Vec3 origin, AABB box, Direction.Axis axis, double amount) {
        if (Math.abs(amount) < EPS) return amount;
        var b = box.move(-origin.x, -origin.y, -origin.z);
        double lowY = pivot + (b.minY - pivot) * cos + b.minZ * sin;
        double highY = pivot + (b.maxY - pivot) * cos + b.maxZ * sin;
        double lowZ = b.minZ * cos - (b.maxY - pivot) * sin;
        double highZ = b.maxZ * cos - (b.minY - pivot) * sin;
        for (int i = 0; i < boxes.size(); i++) {
            var a = boxes.get(i);
            var local = hull.boxes.get(i);
            if (axis != Direction.Axis.X && (b.maxX <= a.minX + EPS || b.minX >= a.maxX - EPS)
                    || axis != Direction.Axis.Y && (b.maxY <= a.minY + EPS || b.minY >= a.maxY - EPS)
                    || axis != Direction.Axis.Z && (b.maxZ <= a.minZ + EPS || b.minZ >= a.maxZ - EPS)) continue;
            double entry = a.min(axis) - b.max(axis);
            double exit = a.max(axis) - b.min(axis);
            if (phase != 0) {
                if (axis == Direction.Axis.X) {
                    if (lowY >= local.maxY - EPS || highY <= local.minY + EPS
                            || lowZ >= local.maxZ - EPS || highZ <= local.minZ + EPS) continue;
                } else {
                    double yScale = axis == Direction.Axis.Y ? cos : sin;
                    double zScale = axis == Direction.Axis.Y ? -sin : cos;
                    if (Math.abs(yScale) >= EPS && Math.abs(zScale) >= EPS) {
                        entry = Math.max(entry, (local.minY - highY) / yScale);
                        exit = Math.min(exit, (local.maxY - lowY) / yScale);
                        entry = Math.max(entry, (zScale > 0 ? local.minZ - highZ : local.maxZ - lowZ) / zScale);
                        exit = Math.min(exit, (zScale > 0 ? local.maxZ - lowZ : local.minZ - highZ) / zScale);
                    }
                }
            }
            if (exit <= entry + EPS) continue;
            if (amount > 0 && entry >= -EPS) amount = Math.min(amount, Math.max(0, entry));
            if (amount < 0 && exit <= EPS) amount = Math.max(amount, Math.min(0, exit));
        }
        return amount;
    }

    boolean supports(Vec3 origin, AABB feet) {
        return intersects(origin, feet.move(0, -.035, 0)) && !intersects(origin, feet.deflate(.00001));
    }

    /** Keep living entities upright. Follow the contact point and find the new height under the full footprint. */
    Vec3 carry(Vec3 origin, Vec3 at, AABB feet, RockPose next, int ticks) {
        double angle = ticks * RADIANS;
        double dz = (at.y - origin.y - pivot) * Math.sin(angle) + (at.z - origin.z) * (Math.cos(angle) - 1);
        double reach = Math.min(.75, .24 + .12 * ticks);
        double down = next.clip(origin, feet.move(0, reach, dz), Direction.Axis.Y, -2 * reach);
        Vec3 move = new Vec3(0, reach + down, dz);
        return next.supports(origin, feet.move(move)) ? move : null;
    }
}
