package cn.minerealms.ImmersiveAstra.elevator;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.LinkedHashMap;
import java.util.Map;

/** The walkable floors, maintenance shafts and boarding panels below the cable. */
final class ElevatorGroundAccess {
    private static final BlockState DECK = com.gregtechceu.gtceu.data.block.GTBlocks.CASING_STAINLESS_CLEAN.get().defaultBlockState();
    private static final BlockState STEEL = com.gregtechceu.gtceu.data.block.GTBlocks.CASING_STEEL_SOLID.get().defaultBlockState();

    private ElevatorGroundAccess() {}

    static BlockPos panel(ElevatorTerminalMachine terminal, int lane) {
        var track = ElevatorRoutes.laneOffset(terminal.layout.heavy, lane);
        if (!terminal.layout.heavy) {
            return world(terminal, track.getX() + 2, 9, Integer.signum(track.getZ()) * 8);
        }
        int x = track.getX(), z = track.getZ();
        return Math.abs(x) > Math.abs(z) ? world(terminal, Integer.signum(x) * 57, 32, z + 3)
                : world(terminal, x + 3, 32, Integer.signum(z) * 57);
    }

    static boolean install(ElevatorTerminalMachine terminal) {
        if (!terminal.layout.ground || !(terminal.getLevel() instanceof ServerLevel level) || !terminal.isFormed()) {
            return false;
        }
        var plan = new LinkedHashMap<BlockPos, BlockState>();
        if (terminal.layout.heavy) {
            for (Direction out : Direction.Plane.HORIZONTAL) heavy(terminal, plan, out);
        } else {
            for (Direction out : Direction.Plane.HORIZONTAL) {
                strip(terminal, plan, out, -16, 16, 12, 16, 8);
            }
            strip(terminal, plan, Direction.NORTH, -12, 12, 7, 11, 8);
            strip(terminal, plan, Direction.SOUTH, -12, 12, 7, 11, 8);
            strip(terminal, plan, Direction.SOUTH, -12, 12, 0, 1, 8);
            shaft(terminal, plan, 0, -13, 9, Direction.SOUTH);
        }
        for (int lane = 0; lane < 8; lane++) plan.put(panel(terminal, lane), ElevatorSystems.PANEL.get().defaultBlockState());

        // Never overwrite player blocks, machine parts, or Hatch ports.
        for (var entry : plan.entrySet()) {
            var pos = entry.getKey();
            var existing = level.getBlockState(pos);
            if (existing.isAir() && level.players().stream().anyMatch(player ->
                    player.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(pos)))) return false;
            if (level.isOutsideBuildHeight(pos) || (!existing.isAir() && !existing.equals(entry.getValue())
                    && (entry.getValue().is(Blocks.LADDER) || entry.getValue().equals(ElevatorSystems.PANEL.get().defaultBlockState())))) {
                return false;
            }
        }
        plan.forEach((pos, state) -> {
            if (level.getBlockState(pos).isAir()) level.setBlock(pos, state, Block.UPDATE_CLIENTS);
        });
        return true;
    }

    private static void heavy(ElevatorTerminalMachine terminal, Map<BlockPos, BlockState> plan, Direction out) {
        strip(terminal, plan, out, -77, 77, 68, 77, 31);
        for (int lane : new int[]{-17, 17}) strip(terminal, plan, out, lane - 4, lane + 4, 50, 67, 31);
        strip(terminal, plan, out, 5, 11, 78, 88, 31);
        var bottom = radial(out, 8, 86);
        shaft(terminal, plan, bottom.getX(), bottom.getZ(), 32, out.getOpposite());
    }

    private static void shaft(ElevatorTerminalMachine terminal, Map<BlockPos, BlockState> plan,
                              int x, int z, int upperFloor, Direction face) {
        var backing = new BlockPos(x, 0, z).relative(face.getOpposite());
        var ladder = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, facing(terminal, face));
        for (int y = terminal.layout.heavy ? 0 : 1; y <= upperFloor; y++) {
            plan.put(world(terminal, backing.getX(), y, backing.getZ()), STEEL);
            plan.put(world(terminal, x, y, z), ladder);
            if (y >= 3 && y < upperFloor - 2) {
                var side = face.getClockWise();
                plan.put(world(terminal, x + side.getStepX(), y, z + side.getStepZ()), STEEL);
                plan.put(world(terminal, x - side.getStepX(), y, z - side.getStepZ()), STEEL);
            }
        }
    }

    private static void strip(ElevatorTerminalMachine terminal, Map<BlockPos, BlockState> plan,
                              Direction out, int left, int right, int start, int end, int y) {
        for (int t = left; t <= right; t++) {
            for (int r = start; r <= end; r++) {
                var cell = radial(out, t, r);
                plan.putIfAbsent(world(terminal, cell.getX(), y, cell.getZ()), DECK);
            }
        }
    }

    private static BlockPos radial(Direction out, int tangent, int radius) {
        return BlockPos.ZERO.relative(out, radius).relative(out.getClockWise(), tangent);
    }

    private static Direction facing(ElevatorTerminalMachine terminal, Direction local) {
        if (terminal.layout.heavy) return local;
        return Direction.from2DDataValue(Math.floorMod(local.get2DDataValue() + terminal.getFrontFacing().get2DDataValue() - 2, 4));
    }

    private static BlockPos world(ElevatorTerminalMachine terminal, int x, int y, int z) {
        var origin = terminal.layout.groundDatum(terminal.getPos(), terminal.getFrontFacing());
        return origin.above(y).relative(facing(terminal, Direction.EAST), x)
                .relative(facing(terminal, Direction.SOUTH), z);
    }
}
