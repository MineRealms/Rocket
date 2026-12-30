package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.storage.NpcFarm;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Narrow cultivation goal using NeoForge's existing resident/territory APIs. */
final class AlienFarming extends Goal {
    private static final String DUTY = "AstraCultivator";
    private final PathfinderMob mob;
    private final ResidentBehavior resident;
    private final NpcFarm farm;
    private long nextSearch;

    AlienFarming(PathfinderMob mob, ResidentBehavior resident) {
        this.mob = mob;
        this.resident = resident;
        farm = new NpcFarm(mob, resident::inventory);
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private static boolean cultivator(PathfinderMob mob) {
        String id = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath();
        return id.endsWith("_grower") || id.equals("grove_tender") || mob.getPersistentData().getBoolean(DUTY);
    }

    boolean working() { return farm.isWorking(); }

    private boolean available() {
        return resident.availableForFarming() && !mob.isSleeping() && mob.getTarget() == null;
    }

    @Override public boolean canUse() {
        if (!(mob.level() instanceof ServerLevel level) || !available() || level.getGameTime() < nextSearch) return false;
        if (!farm.isWorking() && !cn.minerealms.ImmersiveAstra.storage.NpcLifeMap.survey(mob)) return false;
        nextSearch = level.getGameTime() + 16 + (mob.getId() & 7);
        var claim = resident.claim(level);
        if (claim == null) return false;
        long key = claim.min().asLong() ^ ((long) (resident.community().ordinal() + 1) << 48);
        if (NpcFarm.censusDue(level, key)) NpcFarm.census(level, key,
                () -> level.getEntitiesOfClass(PathfinderMob.class, new AABB(Vec3.atLowerCornerOf(claim.min()), Vec3.atLowerCornerOf(claim.max().offset(1, 1, 1))),
                        peer -> peer.isAlive() && resident.sameGroup(ResidentBehavior.of(peer))),
                AlienFarming::cultivator,
                peer -> !peer.isBaby() && !cultivator(peer) && ResidentBehavior.of(peer).availableForFarming(),
                peer -> peer.getPersistentData().putBoolean(DUTY, true),
                peer -> peer.getPersistentData().getBoolean(DUTY), peer -> peer.getPersistentData().remove(DUTY));
        return cultivator(mob) && work(level);
    }
    @Override public boolean canContinueToUse() { return available() && cultivator(mob) && farm.isWorking(); }
    @Override public boolean requiresUpdateEveryTick() { return true; }
    @Override public void tick() { if (mob.level() instanceof ServerLevel level) work(level); }
    @Override public void stop() { if (mob.level() instanceof ServerLevel level) farm.stop(level); }

    private boolean work(ServerLevel level) {
        var claim = resident.claim(level);
        if (claim == null) { farm.stop(level); return false; }
        var profile = AlienCrops.profile(resident.community());
        long key = claim.min().asLong() ^ ((long) (resident.community().ordinal() + 1) << 48);
        return farm.work(level, key, () -> plots(level, claim, profile), profile);
    }

    private List<BlockPos> plots(ServerLevel level, AlienTerritory.Claim claim, NpcFarm.Profile profile) {
        var home = mob.hasRestriction() ? mob.getRestrictCenter() : mob.blockPosition();
        var plots = new ArrayList<BlockPos>();
        for (var pos : BlockPos.withinManhattan(home, 16, 5, 16)) {
            if (!claim.contains(pos) || !level.hasChunkAt(pos) || !mob.isWithinRestriction(pos)) continue;
            if (profile.raisedBeds() && level.isEmptyBlock(pos.below())
                    && (Math.floorMod(pos.getX() - home.getX(), 4) != 2 || pos.distSqr(home) < 16)) continue;
            if (NpcFarm.cultivable(level, pos, profile)) plots.add(pos.immutable());
        }
        return plots;
    }
}
