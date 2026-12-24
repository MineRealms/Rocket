package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static cn.minerealms.ImmersiveAstra.station.StationTrimPlan.Piece;

/** Exercise the same construction geometry and network path as a completed cabin. */
final class StationTrimAssertions {
    private static void check(boolean condition, Object message) {
        if (!condition) throw new AssertionError(message);
    }

    private static Set<Piece> plan(BlockPos origin, StationAnnex... installed) {
        var tag = new CompoundTag();
        StationTrimSnapshot.write(tag, origin, StationLayout.PHASED, 0, true, true, true,
                m -> false, List.of(installed));
        check(BlockPos.of(tag.getLong("TrimOrigin")).equals(origin), "wrong anchor");
        var snapshot = StationTrimSnapshot.read(tag);
        check(snapshot != null, "undecodable trim");
        var result = StationTrimPlan.build(snapshot);
        var unique = new HashSet<>(result);
        check(unique.size() == result.size(), "overlapping mounts");
        return unique;
    }

    static void verify() {
        var anchor = new BlockPos(-507, 181, 1023);
        var core = plan(anchor);
        int cases = 0;
        for (var dir : Direction.values()) {
            var socket = new StationTopology.Port(new BlockPos(-25, 0, -21), dir, true);
            for (boolean box : new boolean[]{true, false}) {
                for (int roll = 0; roll < 4; roll++) {
                    for (int radius : new int[]{3, 8}) {
                        int length = radius == 3 ? 7 : 31;
                        var design = new CabinDesign(radius, length, box, 1, CabinDesign.FACTORY, 4, true);
                        var wing = StationAnnex.custom(socket, design, roll, UUID.randomUUID());
                        var shape = design.generate(socket, roll);
                        var mounted = plan(anchor, wing);
                        check(mounted.equals(plan(BlockPos.ZERO, wing)), "world coordinates leaked into mounts");
                        mounted.removeAll(core);
                        check(!mounted.isEmpty(), "missing wing " + dir);
                        boolean window = false, end = false;
                        for (var p : mounted) {
                            var role = shape.walls().getOrDefault(p.pos(), ' ');
                            check("CBWTZ".indexOf(role) >= 0, "non-shell mount " + p);
                            var air = p.pos().relative(p.face());
                            check(!shape.rooms().contains(air) && !shape.walls().containsKey(air), "interior fitting " + p);
                            if (p.mesh().equals("window")) {
                                check(role == 'W', "misaligned window " + p);
                                window = true;
                            }
                            if (p.face() == dir) end = true;
                        }
                        check(window && end, "missing window or end cap " + dir + " " + roll);
                        cases++;
                    }
                }
            }
        }
        var phased = new CompoundTag();
        StationTrimSnapshot.write(phased, anchor, StationLayout.PHASED, 0, true, true, true,
                m -> m == StationModule.PRECISION, List.of());
        check(!StationTrimSnapshot.read(phased).has(StationModule.PRECISION), "unbuilt deck");
        check(plan(anchor).equals(core), "removed wing survived");
        System.out.println("Station fittings: " + cases + " shapes, rotations and placements verified");
    }
}
