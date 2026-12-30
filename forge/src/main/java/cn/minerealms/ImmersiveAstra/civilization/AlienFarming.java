package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.storage.NpcFarm;
import cn.minerealms.ImmersiveAstra.storage.ResidentMind;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;

final class AlienFarming extends Goal {
    private static final String DUTY = "AstraCultivator";
    private final PathfinderMob mob;
    private final ResidentBehavior resident;
    private final NpcFarm farm;
    private final boolean bornCultivator;
    private long nextSearch;
    private NpcFarm.Profile fixed;
    private NpcFarm.Profile raised;

    AlienFarming(PathfinderMob mob, ResidentBehavior resident) {
        this.mob = mob;
        this.resident = resident;
        bornCultivator = growerType(mob);
        var mind = new ResidentMind(mob);
        farm = new NpcFarm(mob, resident::inventory, new NpcFarm.Learning() {
            @Override public void arrive(boolean success) { mind.arrive(success); }
            @Override public void depart(BlockPos pos) { mind.depart(pos); }
            @Override public void blocked(BlockPos pos) { mind.blocked(pos); }
            @Override public void interrupt() { mind.interrupt(); }
            @Override public void result(String action, boolean success, int effort) { mind.result(action, success, effort); }
            @Override public double storeCost(BlockPos pos) { return mind.storeCost(pos); }
        });
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    static boolean cultivator(PathfinderMob actor) {
        return growerType(actor) || actor.getPersistentData().getBoolean(DUTY);
    }

    private static boolean growerType(PathfinderMob actor) {
        var type = ForgeRegistries.ENTITY_TYPES.getKey(actor.getType());
        if (type == null) return false;
        var id = type.getPath();
        return id.endsWith("_grower") || id.equals("grove_tender");
    }

    static void census(ServerLevel level, AlienSettlementLaw.District district) {
        if (!NpcFarm.censusDue(level,key(district))) return;
        var limits = district.claim();
        var area = new AABB(limits.min(), limits.max().offset(1, 1, 1)).inflate(5);
        NpcFarm.census(level, key(district), () -> level.getEntitiesOfClass(PathfinderMob.class, area, entity -> {
            var peer = ResidentBehavior.of(entity);
            return entity.isAlive() && peer != null && district.equals(peer.district(level));
        }), AlienFarming::cultivator, candidate -> {
            var mind = ResidentBehavior.of(candidate);
            return mind != null && !candidate.isBaby() && !cultivator(candidate) && mind.canBecomeCultivator();
        }, actor -> actor.getPersistentData().putBoolean(DUTY, true),
                actor -> actor.getPersistentData().getBoolean(DUTY), actor -> actor.getPersistentData().remove(DUTY),
                actor -> new ResidentMind(actor).workCost("FARM", actor.getRestrictCenter()));
    }

    private static long key(AlienSettlementLaw.District district) {
        return district.claim().min().asLong() ^ ((long) (district.community().ordinal() + 1) << 48);
    }

    boolean working() { return farm.isWorking(); }

    private boolean available() {
        return (bornCultivator || mob.getPersistentData().getBoolean(DUTY)) && resident.availableForFarming() && !mob.isSleeping() && mob.getTarget() == null;
    }

    @Override public boolean canUse() {
        if (!(mob.level() instanceof ServerLevel level) || level.getGameTime() < nextSearch || !available()) return false;
        if (!farm.isWorking() && !cn.minerealms.ImmersiveAstra.storage.NpcLifeMap.survey(mob)) return false;
        nextSearch = level.getGameTime() + 10 + (mob.getId() & 7);
        return work(level);
    }

    @Override public boolean canContinueToUse() { return available() && farm.isWorking(); }
    @Override public boolean requiresUpdateEveryTick() { return true; }
    @Override public void tick() { if (mob.level() instanceof ServerLevel level) work(level); }
    @Override public void stop() {
        if (cultivator(mob) && !mob.isSleeping()) farm.pause();
        else if (mob.level() instanceof ServerLevel level) farm.stop(level);
    }

    private boolean work(ServerLevel level) {
        var district = resident.district(level);
        if (district == null) {
            farm.stop(level);
            return false;
        }
        if (fixed == null) {
            fixed = AlienCrops.profile(district.community(), false);
            raised = AlienCrops.profile(district.community(), true);
        }
        return farm.work(level, key(district), () -> plots(level, district), raised);
    }

    private List<BlockPos> plots(ServerLevel level, AlienSettlementLaw.District district) {
        var home = mob.hasRestriction() ? mob.getRestrictCenter() : mob.blockPosition();
        var plots = new ArrayList<BlockPos>();
        for (var pos : BlockPos.withinManhattan(home, 16, 5, 16)) {
            if (!district.contains(pos) || !level.hasChunkAt(pos)) continue;
            if (NpcFarm.cultivable(level, pos, fixed)) plots.add(pos.immutable());
        }
        if (!raised.raisedBeds()) return plots;

        // Spare planter rows leave a clear aisle between them and stay away from the post.
        for (var pos : BlockPos.withinManhattan(home, 11, 2, 11)) {
            if (Math.floorMod(pos.getX() - home.getX(), 4) != 2 || pos.distSqr(home) < 16
                    || !district.contains(pos) || !level.hasChunkAt(pos)
                    || !level.isEmptyBlock(pos.below()) || !NpcFarm.cultivable(level, pos, raised)) continue;
            if (cleanAisle(level, pos.west()) && cleanAisle(level, pos.east())) plots.add(pos.immutable());
        }
        return plots;
    }

    private static boolean cleanAisle(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.isEmptyBlock(pos) && level.isEmptyBlock(pos.below())
                && level.getBlockState(pos.below(2)).isFaceSturdy(level, pos.below(2), Direction.UP);
    }
}
