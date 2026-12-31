package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.station.airlock.StationPressure;
import cn.minerealms.ImmersiveAstra.station.interior.HabitatFurniture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Places the standard habitable fit-out inside the actual sealed room geometry. */
final class StationInteriorService {
    private static final ResourceLocation LOCKER = id("hab_locker");
    private static final ResourceLocation LAB_BENCH = id("hab_lab_bench");
    private static final ResourceLocation GALLEY = id("hab_galley");
    private static final ResourceLocation TABLE = id("hab_table");
    private static final ResourceLocation CHAIR = id("hab_chair");
    private static final ResourceLocation PLANTER = id("hab_planter");
    private static final ResourceLocation TERMINAL = id("hab_terminal");
    private static final ResourceLocation LAMP = id("hab_lamp");

    private StationInteriorService() {}

    static void ensureBase(ServerLevel level, StationData.Station station) {
        if (station.isElevator() || station.status != StationData.Status.READY || station.interiorDecorated) return;
        var cells = StationPressure.sealedCells(level, station);
        if (cells.isEmpty()) return;
        if (decorate(level, station.anchor(), cells)) {
            station.interiorDecorated = true;
            StationData.get(level.getServer()).setDirty();
        }
    }

    static void decorateAnnex(ServerLevel level, StationData.Station station, StationAnnex annex) {
        if (annex.interiorDecorated || annex.interior().isEmpty()) return;
        if (decorate(level, station.anchor(), annex.interior())) annex.interiorDecorated = true;
    }

    private static boolean decorate(ServerLevel level, BlockPos anchor, Set<BlockPos> localCells) {
        var floor = new ArrayList<BlockPos>();
        for (var local : localCells) {
            var pos = anchor.offset(local);
            if (!level.hasChunkAt(pos) || !level.isEmptyBlock(pos)) continue;
            var below = pos.below();
            if (!level.hasChunkAt(below) || level.isEmptyBlock(below)
                    || !level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) continue;
            floor.add(pos);
        }
        floor.sort(Comparator.comparingLong((BlockPos pos) -> pos.getY())
                .thenComparingInt(BlockPos::getZ).thenComparingInt(BlockPos::getX));
        if (floor.size() < 4) return false;

        var used = new HashSet<BlockPos>();
        int placed = 0;
        var table = pick(floor, used, 0);
        if (table != null && put(level, table, TABLE, Direction.NORTH)) {
            used.add(table); placed++;
            if (put(level, table.above(), id("hab_meal"), Direction.NORTH)) placed++;
            var chair = pickNear(floor, used, table, 2);
            if (chair != null && put(level, chair, CHAIR, Direction.SOUTH)) { used.add(chair); placed++; }
        }
        placed += putAt(level, floor, used, LOCKER, Direction.NORTH, 2);
        placed += putAt(level, floor, used, LAB_BENCH, Direction.SOUTH, 2);
        placed += putAt(level, floor, used, GALLEY, Direction.EAST, 1);
        placed += putAt(level, floor, used, PLANTER, Direction.WEST, 1);
        placed += putAt(level, floor, used, TERMINAL, Direction.SOUTH, 1);

        var lamps = new ArrayList<>(localCells);
        lamps.sort(Comparator.comparingLong((BlockPos pos) -> pos.getY()).reversed()
                .thenComparingInt(BlockPos::getZ).thenComparingInt(BlockPos::getX));
        int lampCount = 0;
        for (var local : lamps) {
            var pos = anchor.offset(local);
            if (!level.isEmptyBlock(pos) || level.isEmptyBlock(pos.above())) continue;
            if (put(level, pos, LAMP, Direction.NORTH)) {
                placed++;
                if (++lampCount == 2) break;
            }
        }
        return placed > 0;
    }

    private static int putAt(ServerLevel level, List<BlockPos> floor, Set<BlockPos> used,
                             ResourceLocation id, Direction facing, int count) {
        int placed = 0;
        for (int i = 0; i < count; i++) {
            var pos = pick(floor, used, 2);
            if (pos == null || !put(level, pos, id, facing)) continue;
            used.add(pos);
            placed++;
        }
        return placed;
    }

    private static BlockPos pick(List<BlockPos> candidates, Set<BlockPos> used, int spacing) {
        for (var pos : candidates) {
            boolean clear = true;
            for (var other : used) {
                if (pos.distManhattan(other) < spacing) { clear = false; break; }
            }
            if (clear) return pos;
        }
        return null;
    }

    private static BlockPos pickNear(List<BlockPos> candidates, Set<BlockPos> used, BlockPos origin, int distance) {
        for (var pos : candidates) {
            if (!used.contains(pos) && pos.distManhattan(origin) <= distance) return pos;
        }
        return null;
    }

    private static boolean put(ServerLevel level, BlockPos pos, ResourceLocation id, Direction facing) {
        if (!level.hasChunkAt(pos) || !level.isEmptyBlock(pos)) return false;
        var block = BuiltInRegistries.BLOCK.get(id);
        if (block == Blocks.AIR) return false;
        BlockState state = block.defaultBlockState();
        if (state.hasProperty(HabitatFurniture.FACING)) state = state.setValue(HabitatFurniture.FACING, facing);
        if (!state.canSurvive(level, pos)) return false;
        return level.setBlock(pos, state, Block.UPDATE_CLIENTS);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("immersiveastra", path);
    }
}
