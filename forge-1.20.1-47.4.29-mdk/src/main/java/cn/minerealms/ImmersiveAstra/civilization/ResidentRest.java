package cn.minerealms.ImmersiveAstra.civilization;

import java.util.EnumSet;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.pathfinder.Path;

public final class ResidentRest extends Goal {
    private final PathfinderMob resident;
    private final BooleanSupplier shouldRest;
    private final Consumer<BlockPos> bedClaimed;
    private BlockPos bed;
    private Path route;
    private long nextSearch;
    private long routeDeadline;

    public ResidentRest(PathfinderMob resident, BooleanSupplier shouldRest, Consumer<BlockPos> bedClaimed) {
        this.resident = resident;
        this.shouldRest = shouldRest;
        this.bedClaimed = bedClaimed;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    public static boolean night(Level level) {
        long time = Math.floorMod(level.getDayTime(), 24000L);
        return time >= 12500 && time < 23500;
    }

    @Override public boolean canUse() {
        if (!resident.hasRestriction() || !shouldRest.getAsBoolean()) return false;
        if (resident.isSleeping()) return true;
        if (!(resident.level() instanceof ServerLevel level) || level.getGameTime() < nextSearch) return false;
        nextSearch = level.getGameTime() + 40 + resident.getRandom().nextInt(20);
        var beds = level.getPoiManager().getInRange(type -> type.is(PoiTypes.HOME), resident.getRestrictCenter(),
                10, PoiManager.Occupancy.ANY)
                .map(poi -> poi.getPos())
                .filter(this::available)
                .sorted(java.util.Comparator.comparingDouble(pos -> pos.distToCenterSqr(resident.position())))
                .limit(4).toList();
        for (BlockPos candidate : beds) {
            boolean nearby = candidate.closerToCenterThan(resident.position(), 1.8);
            var path = nearby ? null : resident.getNavigation().createPath(candidate, 1);
            if (!nearby && (path == null || !path.canReach())) continue;
            bed = candidate;
            route = path;
            return true;
        }
        return false;
    }

    @Override public void start() {
        routeDeadline = resident.level().getGameTime() + 160;
        if (route != null) resident.getNavigation().moveTo(route, 0.85);
        else trySleep();
    }

    @Override public boolean canContinueToUse() {
        return shouldRest.getAsBoolean() && (resident.isSleeping() || bed != null && available(bed)
                && resident.level().getGameTime() < routeDeadline
                && (!resident.getNavigation().isDone() || bed.closerToCenterThan(resident.position(), 2)));
    }

    @Override public void tick() {
        if (!resident.isSleeping()) trySleep();
    }

    @Override public void stop() {
        if (resident.isSleeping()) resident.stopSleeping();
        if (route != null && resident.getNavigation().getPath() == route) resident.getNavigation().stop();
        route = null;
        bed = null;
    }

    private void trySleep() {
        if (bed == null || !bed.closerToCenterThan(resident.position(), 2) || !available(bed)) return;
        var hit = resident.level().clip(new ClipContext(resident.getEyePosition(), bed.getCenter(),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, resident));
        if (hit.getType() != HitResult.Type.MISS && !hit.getBlockPos().equals(bed)) {
            var foot = bed.relative(resident.level().getBlockState(bed).getValue(BedBlock.FACING).getOpposite());
            if (!hit.getBlockPos().equals(foot)) return;
        }
        resident.getNavigation().stop();
        resident.startSleeping(bed);
        bedClaimed.accept(bed);
    }

    private boolean available(BlockPos pos) {
        if (!resident.isWithinRestriction(pos) || !resident.level().hasChunkAt(pos)) return false;
        var state = resident.level().getBlockState(pos);
        return state.getBlock() instanceof BedBlock && !state.getValue(BedBlock.OCCUPIED);
    }
}
