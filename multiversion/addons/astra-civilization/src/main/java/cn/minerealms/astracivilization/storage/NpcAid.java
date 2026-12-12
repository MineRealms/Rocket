package cn.minerealms.astracivilization.storage;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class NpcAid<T extends Mob> {
    private static final double REACH_SQUARED = 2.75 * 2.75;
    private static final double APPROACH_REACH_SQUARED = 2.35 * 2.35;
    private static final int ROUTE_BUDGET = 4;
    private static final int RETRY_TICKS = 65;
    private final T carer;
    private final Class<T> type;
    private final Function<T, NpcAid<T>> aidOf;
    private final Map<UUID, Retry> retries = new HashMap<>();
    private NpcAid<T> patient;
    private UUID reservedBy;
    private long reservedUntil;
    private long nextSearch;
    private long routeDeadline;
    private Path route;
    private BlockPos routedPatientPos;

    private record Retry(BlockPos carerPos, BlockPos patientPos, long until) {}

    public NpcAid(T carer, Class<T> type, Function<T, NpcAid<T>> aidOf) {
        this.carer = carer;
        this.type = type;
        this.aidOf = aidOf;
    }

    public T select(ServerLevel level, boolean canWalk, Predicate<T> eligible) {
        long now = level.getGameTime();
        double radius = canWalk ? 8 : 2.75;
        if (patient != null) {
            T current = patient.carer;
            if (carer.getUUID().equals(patient.reservedBy) && current.isAlive() && current.level() == level
                    && carer.distanceToSqr(current) <= radius * radius && eligible.test(current)) {
                patient.reservedUntil = now + 45;
                return current;
            }
            stop();
        }
        if (now < nextSearch) return null;
        nextSearch = now + 30 + (carer.getId() & 15);
        retries.values().removeIf(retry -> retry.until() <= now);
        // Ground navigation cannot plan while the helper is briefly airborne, including on spawn.
        boolean canPlan = canWalk && (carer.onGround() || carer.isInWater());
        var candidates = level.getEntitiesOfClass(type, carer.getBoundingBox().inflate(radius, 3, radius),
                other -> other != carer && other.isAlive() && carer.distanceToSqr(other) <= radius * radius
                        && eligible.test(other) && aidOf.apply(other).reservedUntil <= now);
        var chosen = candidates.stream()
                .filter(other -> inReach(other) || canPlan && !wasUnreachable(other))
                .sorted(Comparator.comparingDouble((T other) -> other.getHealth() / other.getMaxHealth())
                        .thenComparingDouble(carer::distanceToSqr))
                .limit(ROUTE_BUDGET)
                .filter(other -> canReachPatient(level, other))
                .findFirst().orElse(null);
        if (chosen == null) return null;
        patient = aidOf.apply(chosen);
        patient.reservedBy = carer.getUUID();
        patient.reservedUntil = now + 45;
        return chosen;
    }

    public boolean inReach(T target) {
        return carer.distanceToSqr(target) <= REACH_SQUARED && carer.hasLineOfSight(target);
    }

    public boolean assigned() {
        return patient != null;
    }

    public boolean approach(ServerLevel level, T target, boolean canWalk) {
        if (!canWalk) return false;
        var navigation = carer.getNavigation();
        if (route != null && route == navigation.getPath() && !route.isDone()
                && level.getGameTime() < routeDeadline && routedPatientPos.equals(target.blockPosition())) return true;
        if (route != null && route == navigation.getPath()) navigation.stop();
        route = treatmentPath(level, target);
        if (route == null || !navigation.moveTo(route, 0.87)) {
            rememberUnreachable(level, target);
            return false;
        }
        routedPatientPos = target.blockPosition();
        routeDeadline = level.getGameTime() + 80;
        return true;
    }

    private boolean canReachPatient(ServerLevel level, T target) {
        if (inReach(target) || treatmentPath(level, target) != null) return true;
        rememberUnreachable(level, target);
        return false;
    }

    private boolean wasUnreachable(T target) {
        var retry = retries.get(target.getUUID());
        return retry != null && retry.carerPos().distSqr(carer.blockPosition()) < 4
                && retry.patientPos().distSqr(target.blockPosition()) < 4;
    }

    private void rememberUnreachable(ServerLevel level, T target) {
        retries.put(target.getUUID(), new Retry(carer.blockPosition(), target.blockPosition(),
                level.getGameTime() + RETRY_TICKS));
    }

    private Path treatmentPath(ServerLevel level, T target) {
        var navigation = carer.getNavigation();
        var direct = navigation.createPath(target, 0);
        if (direct != null && direct.canReach() && !direct.isDone()) return direct;

        var center = target.blockPosition();
        Set<BlockPos> closeStands = new HashSet<>();
        Set<BlockPos> stands = new HashSet<>();
        var targetEyes = target.getEyePosition();
        for (var stand : BlockPos.betweenClosed(center.offset(-2, -1, -2), center.offset(2, 1, 2))) {
            if (!level.hasChunkAt(stand)) continue;
            var feet = Vec3.atBottomCenterOf(stand);
            if (feet.distanceToSqr(target.position()) > APPROACH_REACH_SQUARED) continue;
            var floor = stand.below();
            if (level.getBlockState(floor).getCollisionShape(level, floor).isEmpty()) continue;
            var body = carer.getBoundingBox().move(feet.subtract(carer.position()));
            if (level.getBlockCollisions(carer, body).iterator().hasNext()) continue;
            var sight = level.clip(new ClipContext(feet.add(0, carer.getEyeHeight(), 0), targetEyes,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, carer));
            if (sight.getType() == HitResult.Type.MISS) {
                var candidates = feet.distanceToSqr(target.position()) <= 1.75 * 1.75 ? closeStands : stands;
                candidates.add(stand.immutable());
            }
        }
        var close = pathToStand(closeStands);
        return close == null ? pathToStand(stands) : close;
    }

    private Path pathToStand(Set<BlockPos> stands) {
        if (stands.isEmpty()) return null;
        var candidate = carer.getNavigation().createPath(stands, 0);
        return candidate != null && candidate.canReach() && !candidate.isDone() ? candidate : null;
    }

    public void stop() {
        if (route != null && route == carer.getNavigation().getPath()) carer.getNavigation().stop();
        route = null;
        routedPatientPos = null;
        if (patient != null && carer.getUUID().equals(patient.reservedBy)) {
            patient.reservedBy = null;
            patient.reservedUntil = 0;
        }
        patient = null;
    }
}
