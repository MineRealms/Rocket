package cn.minerealms.ImmersiveAstra.station.interior;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;

/** The first fit-out of a crew room. Pieces stand against a wall and never cut the walkable floor in two. */
public final class CabinInterior {
    public record Piece(BlockPos pos, String block, Direction facing) {}

    private static final int DOOR_CLEARANCE = 2;
    private static final int MIN_FLOOR = 9;

    private CabinInterior() {}

    /** Furnishes once, when a room is finished. Players own the result, so nothing is ever put back. */
    public static void furnish(ServerLevel level, BlockPos anchor, Set<BlockPos> rooms, Collection<BlockPos> doors) {
        var open = new HashSet<BlockPos>();
        for (var cell : rooms) {
            var pos = anchor.offset(cell);
            if (level.hasChunkAt(pos) && level.isEmptyBlock(pos)) open.add(cell);
        }
        // Controllers, hatches and buses in the walls have to stay within reach.
        var service = new HashSet<BlockPos>();
        for (var cell : open) for (var side : Direction.values()) for (int up = 0; up <= 1; up++) {
            var pos = anchor.offset(cell).above(up).relative(side);
            if (level.hasChunkAt(pos) && level.getBlockState(pos).hasBlockEntity()) service.add(cell);
        }
        for (var piece : plan(open, doors, service)) {
            var pos = anchor.offset(piece.pos());
            var block = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("immersiveastra", piece.block()));
            var below = level.getBlockState(pos.below());
            boolean stands = below.isFaceSturdy(level, pos.below(), Direction.UP) || below.getBlock() instanceof HabitatFurniture;
            if (block.isEmpty() || !stands || !level.isEmptyBlock(pos)) continue;
            var state = block.get().defaultBlockState();
            if (state.hasProperty(HabitatFurniture.FACING)) state = state.setValue(HabitatFurniture.FACING, piece.facing());
            if (state.canSurvive(level, pos)) level.setBlock(pos, state, Block.UPDATE_CLIENTS);
        }
    }

    /** All positions are local to the station. Doors are the lower cells of the openings in the hull. */
    public static List<Piece> plan(Set<BlockPos> rooms, Collection<BlockPos> doors) { return plan(rooms, doors, Set.of()); }

    private static List<Piece> plan(Set<BlockPos> rooms, Collection<BlockPos> doors, Set<BlockPos> service) {
        var floor = new HashSet<BlockPos>();
        for (var cell : rooms) if (!rooms.contains(cell.below()) && rooms.contains(cell.above())) floor.add(cell);
        var pieces = new ArrayList<Piece>();
        if (floor.size() < MIN_FLOOR) return pieces;
        var room = new Room(rooms, floor, doors, service);
        var table = room.wall(null);
        if (table != null) {
            pieces.add(new Piece(table.pos(), "hab_table", table.facing()));
            pieces.add(new Piece(table.pos().above(), "hab_meal", table.facing()));
            var seat = room.beside(table.pos());
            if (seat != null) pieces.add(seat);
        }
        BlockPos locker = null;
        for (var id : List.of("hab_locker", "hab_locker", "hab_galley", "hab_lab_bench", "hab_planter", "hab_terminal")) {
            var spot = room.wall(id.equals("hab_locker") ? locker : null);
            if (spot == null) break;
            pieces.add(new Piece(spot.pos(), id, spot.facing()));
            if (!id.equals("hab_locker")) continue;
            if (locker == null) pieces.add(new Piece(spot.pos().above(), "hab_lamp", spot.facing()));
            locker = spot.pos();
        }
        return pieces;
    }

    private static final class Room {
        private final Set<BlockPos> rooms, floor, used = new HashSet<>();
        private final List<Piece> spots = new ArrayList<>();
        private final int parts, limit;

        Room(Set<BlockPos> rooms, Set<BlockPos> floor, Collection<BlockPos> doors, Set<BlockPos> service) {
            this.rooms = rooms;
            this.floor = floor;
            parts = parts();
            limit = Math.max(1, floor.size() / 5);
            for (var cell : floor) {
                if (service.contains(cell) || doors.stream().anyMatch(door -> door.distManhattan(cell) <= DOOR_CLEARANCE + 1
                        && Math.abs(door.getY() - cell.getY()) <= DOOR_CLEARANCE)) continue;
                for (var side : Direction.Plane.HORIZONTAL) {
                    if (rooms.contains(cell.relative(side))) continue;
                    spots.add(new Piece(cell, "", side.getOpposite()));
                    break;
                }
            }
            // The lowest deck first, then corners, then a fixed order so that both loaders agree.
            spots.sort(Comparator.comparingInt((Piece spot) -> spot.pos().getY()).thenComparingInt(spot -> -walls(spot.pos()))
                    .thenComparingInt(spot -> spot.pos().getZ()).thenComparingInt(spot -> spot.pos().getX()));
        }

        /** A free place at a wall, next to near when given and otherwise apart from other pieces. */
        Piece wall(BlockPos near) {
            for (int spacing = near == null ? 2 : 1; spacing >= 1; spacing--) {
                for (var spot : spots) {
                    if (near != null && spot.pos().distManhattan(near) != 1) continue;
                    int gap = spacing;
                    if (near == null && used.stream().anyMatch(other -> other.distManhattan(spot.pos()) < gap)) continue;
                    if (take(spot.pos())) return spot;
                }
            }
            return near == null ? null : wall(null);
        }

        Piece beside(BlockPos table) {
            for (var side : Direction.Plane.HORIZONTAL) {
                var seat = table.relative(side);
                if (floor.contains(seat) && spots.stream().anyMatch(spot -> spot.pos().equals(seat)) && take(seat))
                    return new Piece(seat, "hab_chair", side.getOpposite());
            }
            return null;
        }

        private boolean take(BlockPos pos) {
            if (used.size() >= limit || !used.add(pos)) return false;
            if (parts() <= parts) return true;
            used.remove(pos);
            return false;
        }

        private int walls(BlockPos pos) {
            int walls = 0;
            for (var side : Direction.Plane.HORIZONTAL) if (!rooms.contains(pos.relative(side))) walls++;
            return walls;
        }

        /** Separate areas a crew member can walk within, stepping up or down one block. */
        private int parts() {
            var left = new HashSet<>(floor);
            left.removeAll(used);
            int parts = 0;
            while (!left.isEmpty()) {
                parts++;
                var queue = new ArrayDeque<BlockPos>();
                var first = left.iterator().next();
                left.remove(first);
                queue.add(first);
                while (!queue.isEmpty()) {
                    var at = queue.remove();
                    for (var side : Direction.Plane.HORIZONTAL)
                        for (int step = -1; step <= 1; step++) {
                            var next = at.relative(side).above(step);
                            if (left.remove(next)) queue.add(next);
                        }
                }
            }
            return parts;
        }
    }
}
