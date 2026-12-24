package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/** Run without a level or Minecraft registries. Covers actual plans, including their pressure volumes. */
public final class StationRetrofitAssertions {
    private static Set<BlockPos> wing(int offset) {
        var plans = new ArrayList<>(StationPlan.DECKS);
        plans.addAll(StationPlan.MODULES.values());
        var result = new HashSet<BlockPos>();
        for (var plan : plans) {
            for (var pos : plan.rooms()) result.add(pos.offset(-2,-1,offset));
            for (var pos : plan.walls().keySet()) result.add(pos.offset(-2,-1,offset));
        }
        return result;
    }

    private static void reserve(Set<BlockPos> result, BlockPos a, BlockPos b) {
        for (var pos : BlockPos.betweenClosed(a,b)) result.add(pos.immutable());
    }

    public static void main(String[] args) {
        var base = new HashSet<BlockPos>();
        reserve(base,new BlockPos(-15,-1,-3),new BlockPos(3,3,3));
        var legacy = new HashSet<>(base);
        // Test the full legacy envelope, including space between the compact rooms.
        reserve(legacy,new BlockPos(-3,-13,-12),new BlockPos(12,15,12));
        var normal = wing(StationWing.STANDARD_Z);
        if (normal.stream().anyMatch(base::contains)) throw new AssertionError("Blocked S-0 launch cell");
        if (normal.stream().noneMatch(legacy::contains)) throw new AssertionError("Missing historical collision");
        var refit = wing(StationWing.RETROFIT_Z);
        if (refit.stream().anyMatch(legacy::contains)) throw new AssertionError("Retrofit touches compact bays");
        if (refit.size()!=normal.size() || refit.isEmpty()) throw new AssertionError("Incomplete station plan");
        for (var pos : refit) {
            if (Math.abs(pos.getX()) > 96 || Math.abs(pos.getZ()) > 96 || Math.abs(pos.getY()) > 64)
                throw new AssertionError("Retrofit outside protected area at " + pos);
        }
        StationTrimAssertions.verify();
        System.out.println("Station retrofit OK: " + refit.size() + " cells clear of all legacy bays.");
    }
}
