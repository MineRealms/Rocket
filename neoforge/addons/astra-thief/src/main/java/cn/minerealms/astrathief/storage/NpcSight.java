package cn.minerealms.astrathief.storage;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

public final class NpcSight {
    public static final int VIEW_RANGE = 32;
    private static final double SIDE_LIMIT = Math.tan(Math.toRadians(60));
    private static final double UPPER_LIMIT = Math.tan(Math.toRadians(50));
    private static final double LOWER_LIMIT = Math.tan(Math.toRadians(70));

    public static boolean isFacing(LivingEntity watcher, Vec3 point) {
        if (watcher.isSleeping()) return false;
        var offset = point.subtract(watcher.getEyePosition());
        if (offset.lengthSqr() < 1.0E-6) return true;
        var forward = Vec3.directionFromRotation(watcher.getXRot(), watcher.getYHeadRot());
        var horizontal = Vec3.directionFromRotation(0, watcher.getYHeadRot());
        var right = new Vec3(-horizontal.z, 0, horizontal.x);
        double depth = offset.dot(forward);
        if (depth <= 0 || Math.abs(offset.dot(right)) > depth * SIDE_LIMIT) return false;
        double elevation = offset.dot(right.cross(forward));
        return elevation <= depth * UPPER_LIMIT && elevation >= -depth * LOWER_LIMIT;
    }

    static boolean canLookUpAt(LivingEntity watcher, Vec3 point) {
        if (watcher.isSleeping()) return false;
        var offset = point.subtract(watcher.getEyePosition());
        if (offset.y <= 0) return false;
        if (offset.horizontalDistanceSqr() < .25) return true;
        var forward = Vec3.directionFromRotation(0, watcher.getYHeadRot());
        double depth = offset.dot(forward);
        var right = new Vec3(-forward.z, 0, forward.x);
        return depth > 0 && Math.abs(offset.dot(right)) <= depth * SIDE_LIMIT;
    }

    public static boolean spotsThief(LivingEntity watcher, LivingEntity thief) {
        double range = thief.isSprinting() ? 3.5 : 2.5;
        return watcher.distanceToSqr(thief) <= range * range
                && isFacing(watcher, thief.getEyePosition()) && watcher.hasLineOfSight(thief);
    }

    private NpcSight() {}
}
