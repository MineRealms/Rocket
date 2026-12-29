package cn.minerealms.ImmersiveAstra.environment.industry;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

import java.util.UUID;

import static cn.minerealms.ImmersiveAstra.environment.industry.IndustrialLoad.Mode.INDUSTRIAL;

/** Runs against either loader's mapped game classes without starting a server. */
public final class IndustryMapAssertions {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static double layout(BlockPos origin) {
        var map = new IndustryMap();
        var owner = UUID.randomUUID();
        var source = map.touch(origin, owner, 20);
        var near = map.touch(origin.offset(1, 1, 1), owner, 20);
        var far = map.touch(origin.above(33), owner, 20);
        var foreign = map.touch(origin, UUID.randomUUID(), 20);
        map.touch(origin.west(), owner, 20);
        source.record(true, false, 512, 4);
        source.record(true, true, 0, 4);
        near.record(true, false, 128, 1);
        foreign.record(false, false, 2, 1);
        far.record(false, false, 16, 1);
        var flows = map.distribute(pos -> true);
        var a = flows.get(source);
        var b = flows.get(near);
        check(flows.size() == 4 && flows.get(foreign).running == 1 && flows.get(far).running == 1,
                "Foreign or distant work was mixed into the factory");
        check(Math.abs(a.running + b.running - 5) < 1e-9 && Math.abs(a.mined + b.mined - 4) < 1e-9
                && Math.abs(a.thermal + b.thermal - source.heat - near.heat) < 1e-9, "Flux was lost or duplicated");
        check(a.running > b.running && b.running > 1, "Weighting did not follow actual distance");
        source.finishMeter();
        check(source.net == -512 && source.batches == 4 && source.drills == 4, "Parallel EU or output count");
        a.step(source.load, true, false, 0, -1, INDUSTRIAL);
        b.step(near.load, true, false, 0, -1, INDUSTRIAL);
        check(!map.exclusive(source.chunk, owner), "Shared chunk allowed a public scrub");
        double dust = source.load.dust;
        var restored = new IndustryMap();
        restored.load(map.save(new CompoundTag()));
        var old = restored.get(origin, owner);
        check(old.load.dust == dust && old.working == 0 && old.batches == 0 && !old.measured
                && restored.get(near.pos, owner).load.dust == near.load.dust, "Reload lost a site or replayed work");
        check(map.distribute(pos -> !pos.equals(origin)).get(near).running == 1 && !source.measured
                && source.batches == 0 && source.load.dust == dust, "Unloaded source still contributed");
        check(map.touch(origin, owner, 40).load.dust == dust, "Unloading erased the old owner's load");
        return dust;
    }

    private static double dense(BlockPos origin) {
        var map = new IndustryMap();
        var owner = UUID.randomUUID();
        for (int x = -3; x <= 3; x++)
            for (int y = -3; y <= 3; y++)
                for (int z = -3; z <= 3; z++)
                    map.touch(origin.offset(x, y, z), owner, 20).record(false, false, 8, 1);
        var flows = map.distribute(pos -> true);
        double total = flows.values().stream().mapToDouble(f -> f.running).sum();
        check(Math.abs(total - 343) < 1e-8, "Dense layout lost work");
        return flows.get(map.get(origin, owner)).running;
    }

    public static void main(String[] args) {
        IndustryMachineChecks.testRecovery(IndustryMapAssertions::check);
        check(Math.abs(dense(new BlockPos(8, 56, 8)) - dense(new BlockPos(15, 63, 15))) < 1e-8,
                "Dense plant depended on section boundaries");
        double inside = layout(new BlockPos(14, 62, 14));
        double across = layout(new BlockPos(15, 63, 15));
        double negative = layout(new BlockPos(-1, 63, -1));
        check(inside == across && across == negative, "A chunk corner changed the pressure");
        System.out.printf("Corner translation dust %.6f / %.6f / %.6f%n", inside, across, negative);
    }
}
