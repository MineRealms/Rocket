package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.station.airlock.PressureSeal;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Three nodes and their mating faces. Coordinates are relative to the S-0 anchor. */
public final class StationTopology {
    static final int CENTER_Y = 2;
    private static final int NODE_X = 2;
    private static final int RADIUS = 2;
    static final Port TERMINAL_HATCH = new Port(new BlockPos(2, 1, -3), Direction.NORTH, true);

    private StationTopology() {}

    record Port(BlockPos lower, Direction outward, boolean single) {
        Port(BlockPos lower, Direction outward) { this(lower, outward, false); }
        List<BlockPos> panels() {
            if (single) return List.of(lower);
            return outward.getAxis().isVertical() ? List.of(lower) : List.of(lower, lower.above());
        }
    }

    record Gate(Direction.Axis axis, List<BlockPos> panels, StationModule module, boolean connected) {}
    private record Form(List<StationTemplate.Cell> blocks, Set<BlockPos> interior, List<Gate> gates, List<Port> freePorts) {}
    public record Pressure(Set<BlockPos> habitable, List<BlockPos> breaches) {}

    private static final class Blueprint {
        static final Form COMPACT = build(StationLayout.COMPACT);
        static final Form EXTENDED = build(StationLayout.EXTENDED);
        static final Form PHASED = build(StationLayout.PHASED);
    }

    private static Form form(StationLayout layout) {
        return switch (layout) {
            case PHASED -> Blueprint.PHASED;
            case EXTENDED -> Blueprint.EXTENDED;
            default -> Blueprint.COMPACT;
        };
    }

    static boolean ladderSupport(StationLayout layout, BlockPos cell) {
        if (cell.getX() != NODE_X || cell.getZ() != layout.nodeZ + 1) return false;
        return Math.abs(cell.getY() - CENTER_Y) <= 1
                || Math.abs(cell.getY() - CENTER_Y - layout.levelSpacing) <= 1
                || Math.abs(cell.getY() - CENTER_Y + layout.levelSpacing) <= 1;
    }

    static boolean serviceNeck(StationLayout layout, BlockPos cell) {
        return cell.getX() == NODE_X && cell.getZ() >= layout.serviceLength - 1
                && cell.getZ() <= layout.nodeZ - RADIUS && (cell.getY() == 1 || cell.getY() == 2);
    }

    static void openDeckConnection(ServerLevel level, StationData.Station station, int deck) {
        var layout = station.layout();
        int bottom = deck == 1 ? CENTER_Y : CENTER_Y - layout.levelSpacing;
        var gate = pair(port(layout, bottom, Direction.UP), port(layout, bottom + layout.levelSpacing, Direction.DOWN), null);
        var panel = StationBulkhead.panel(gate.axis());
        for (var local : gate.panels()) {
            var pos = station.anchor().offset(local);
            if (!level.hasChunkAt(pos) || !level.getBlockState(pos).equals(panel)
                    || !level.getEntities((Entity) null, new AABB(pos), entity -> entity instanceof net.minecraft.world.entity.LivingEntity).isEmpty())
                return;
        }
        for (var local : gate.panels()) {
            level.setBlock(station.anchor().offset(local), Blocks.AIR.defaultBlockState(),
                    net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_SUPPRESS_DROPS);
        }
    }

    static int deck(StationLayout layout, BlockPos cell) {
        if (cell.getZ() < layout.nodeZ - RADIUS) return 0;
        if (cell.getY() > CENTER_Y + RADIUS) return 1;
        return cell.getY() < CENTER_Y - RADIUS ? 2 : 0;
    }

    static List<StationTemplate.Cell> blocks(StationLayout layout) {
        return form(layout).blocks();
    }

    static Port port(StationLayout layout, int y, Direction face) {
        var center = new BlockPos(NODE_X, y, layout.nodeZ);
        if (face.getAxis().isVertical()) return new Port(center.relative(face, RADIUS), face);
        var lower = center.below().relative(face, RADIUS);
        // Leave the center of the south interior wall clear for the ladder support.
        return new Port(face == Direction.SOUTH ? lower.west() : lower, face);
    }

    static Port port(StationLayout layout, StationModule module) {
        return switch (module) {
            case HV_WORKSHOP, EV_WORKSHOP -> port(layout, CENTER_Y, Direction.EAST);
            case ASSEMBLY -> port(layout, CENTER_Y, Direction.WEST);
            case GRAVITY -> port(layout, CENTER_Y, Direction.SOUTH);
            case VACUUM -> port(layout, CENTER_Y + layout.levelSpacing, Direction.EAST);
            case MATERIALS -> port(layout, CENTER_Y + layout.levelSpacing, Direction.SOUTH);
            case CLEANROOM -> port(layout, CENTER_Y - layout.levelSpacing, Direction.WEST);
            case PRECISION -> port(layout, CENTER_Y - layout.levelSpacing, Direction.SOUTH);
            case SMELTERY -> rearPort(layout, StationModule.ASSEMBLY);
            case GRAVITY_CONTROL -> port(layout, CENTER_Y + layout.levelSpacing, Direction.NORTH);
        };
    }

    static Port rearPort(StationLayout layout, StationModule module) {
        return new Port(module.cell(BlockPos.ZERO, 3, 1, module.length(layout) - 1, layout), module.facing(layout).getOpposite());
    }

    static Port moduleEntrance(StationLayout layout, StationModule module) {
        Port port = port(layout, module);
        return new Port(port.lower().relative(port.outward(), layout.moduleOffset), port.outward().getOpposite());
    }

    private static Form build(StationLayout layout) {
        Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        var rooms = new HashSet<BlockPos>();
        var gates = new ArrayList<Gate>();
        var freePorts = new ArrayList<Port>();
        var hull = StationBlocks.CASING.get().defaultBlockState();
        var rib = GTBlocks.CASING_STEEL_SOLID.get().defaultBlockState();
        var ladder = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH);
        int upperY = CENTER_Y + layout.levelSpacing;
        int lowerY = CENTER_Y - layout.levelSpacing;
        var levels = List.of(CENTER_Y, upperY, lowerY);
        for (int centerY : levels) {
            for (int dy = -RADIUS; dy <= RADIUS; dy++) {
                for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                    for (int dx = -RADIUS; dx <= RADIUS; dx++) {
                        int faces = (Math.abs(dx) == RADIUS ? 1 : 0)
                                + (Math.abs(dy) == RADIUS ? 1 : 0) + (Math.abs(dz) == RADIUS ? 1 : 0);
                        var cell = new BlockPos(NODE_X + dx, centerY + dy, layout.nodeZ + dz);
                        if (faces == 0) rooms.add(cell);
                        if (faces == 1) blocks.put(cell, dy == 0 ? hull : rib);
                    }
                }
            }
            for (int dy = -1; dy <= 1; dy++) {
                var rung = new BlockPos(NODE_X, centerY + dy, layout.nodeZ);
                blocks.put(rung, ladder);
                blocks.put(rung.south(), rib);
            }
            for (Direction face : Direction.values()) {
                var stationPort = port(layout, centerY, face);
                if (face.getAxis().isHorizontal()) {
                    // Continue the jamb and sill across the chamfered edges of the node.
                    for (int across = -1; across <= 1; across++) for (int above = -1; above <= 2; above++) {
                        if (across != 0 || above == -1 || above == 2) {
                            var frame = stationPort.lower().relative(face.getClockWise(), across).above(above);
                            blocks.putIfAbsent(frame, rib);
                        }
                    }
                }
                for (var panel : stationPort.panels()) blocks.put(panel, StationBulkhead.panel(face.getAxis()));
            }
        }
        for (int lower : List.of(lowerY, CENTER_Y)) {
            int upper = lower + layout.levelSpacing;
            Gate shaft = pair(port(layout, lower, Direction.UP), port(layout, upper, Direction.DOWN), null);
            gates.add(shaft);
            for (int y = lower + RADIUS + 1; y < upper - RADIUS; y++) {
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                    var cell = new BlockPos(NODE_X + dx, y, layout.nodeZ + dz);
                    if (dx == 0 && dz == 0) {
                        blocks.put(cell, ladder);
                        rooms.add(cell);
                    } else {
                        blocks.put(cell, dx == 0 && dz == 1 ? rib : hull);
                    }
                }
            }
        }
        var serviceExit = new Port(new BlockPos(2, 1, layout.serviceLength - 1), Direction.SOUTH);
        var serviceSocket = port(layout, CENTER_Y, Direction.NORTH);
        gates.add(pair(serviceExit, serviceSocket, null));
        for (int z = layout.serviceLength; z < serviceSocket.lower().getZ(); z++) {
            for (int x = 1; x <= 3; x++) for (int y = 0; y <= 3; y++) {
                var pos = new BlockPos(x, y, z);
                if (x == 2 && (y == 1 || y == 2)) rooms.add(pos);
                else blocks.put(pos, z == layout.serviceLength || z == serviceSocket.lower().getZ() - 1 ? rib : hull);
            }
        }
        for (int z = 1; z < layout.serviceLength - 1; z++) {
            for (int y = StationTemplate.coreMin(layout); y <= StationTemplate.coreMax(layout); y++) {
                for (int x = StationTemplate.coreMin(layout); x <= StationTemplate.coreMax(layout); x++) {
                    if (StationTemplate.symbol(x, y, z, layout) == 'A') rooms.add(new BlockPos(x, y, z));
                }
            }
        }
        // Short external berthing adapter. Its terminal hatch stays closed until a transfer.
        for (int z = TERMINAL_HATCH.lower().getZ(); z < 0; z++) {
            for (int x = 1; x <= 3; x++) for (int y = 0; y <= 3; y++) {
                var pos = new BlockPos(x, y, z);
                if (x != 2 || y == 0 || y == 3) blocks.put(pos, rib);
                else if (z == TERMINAL_HATCH.lower().getZ()) blocks.put(pos, y == 1 ? StationBulkhead.panel(Direction.Axis.Z) : rib);
                else rooms.add(pos);
            }
        }
        // The terminal hatch isolates the adapter. Internal transfer uses the service-side door.
        gates.add(new Gate(Direction.Axis.Z, new Port(new BlockPos(2, 1, 0), Direction.NORTH, true).panels(), null, true));
        gates.add(new Gate(Direction.Axis.Z, TERMINAL_HATCH.panels(), null, false));
        for (StationModule module : StationModule.values()) {
            if (module == StationModule.EV_WORKSHOP || !module.supported(layout)) continue;
            gates.add(pair(port(layout, module), moduleEntrance(layout, module), module));
        }
        for (int y : levels) for (Direction face : Direction.values()) {
            var socket = port(layout, y, face);
            if (gates.stream().noneMatch(g -> g.panels().contains(socket.lower()))) {
                gates.add(new Gate(face.getAxis(), socket.panels(), null, false));
                freePorts.add(socket);
            }
        }
        for (var module : List.of(StationModule.SMELTERY, StationModule.GRAVITY_CONTROL)) {
            if (!module.rearHatch(layout)) continue;
            var socket = rearPort(layout, module);
            gates.add(new Gate(socket.outward().getAxis(), socket.panels(), null, false));
            freePorts.add(socket);
        }
        return new Form(blocks.entrySet().stream().map(e -> new StationTemplate.Cell(e.getKey(), e.getValue())).toList(),
                Set.copyOf(rooms), List.copyOf(gates), List.copyOf(freePorts));
    }

    static Gate pair(Port a, Port b, StationModule module) {
        var panels = new ArrayList<>(a.panels());
        panels.addAll(b.panels());
        return new Gate(a.outward().getAxis(), List.copyOf(panels), module, true);
    }

    static Gate gate(StationData.Station station, BlockPos world) {
        var local = world.subtract(station.anchor());
        var direct = gates(station).stream().filter(g -> g.panels().contains(local)).findFirst().orElse(null);
        if (direct != null) return direct;
        for (var candidate : gates(station)) {
            for (var center : candidate.panels()) {
                if (wideGate(station, center) && CabinDesign.aperture(center, candidate.axis(), true).containsKey(local))
                    return candidate;
            }
        }
        return null;
    }

    private static boolean wideGate(StationData.Station station, BlockPos center) {
        for (var annex : station.annexes) {
            if (annex.design == null || !annex.design.wide()) continue;
            if (annex.entrance().lower().equals(center)
                    || annex.exits().stream().anyMatch(exit -> exit.lower().equals(center))
                    || CabinYard.STARTER.contains(annex.parent()) && annex.parent().lower().equals(center)) return true;
        }
        return false;
    }

    private static boolean matchesPart(BlockState state, Direction.Axis axis, char role) {
        return state.is(StationBlocks.BULKHEAD.get())
                && state.getValue(BlockStateProperties.AXIS) == axis
                && state.getValue(StationBulkhead.FRAME) == CabinDesign.frameIndex(role);
    }

    private static List<Gate> gates(StationData.Station station) {
        var base = form(station.layout());
        if (station.annexes.isEmpty() && !station.lunarCollar) return base.gates();
        var result = new ArrayList<>(base.gates());
        if (station.lunarCollar) { result.add(StationLunarPort.INNER_GATE); result.add(StationLunarPort.OUTER_GATE); }
        for (var annex : station.annexes) {
            var parent = annex.parent();
            result.removeIf(gate -> !gate.connected() && gate.panels().contains(parent.lower()));
            result.add(pair(parent, annex.entrance(), null));
            for (var port : annex.exits()) {
                result.add(new Gate(port.outward().getAxis(), port.panels(), null, false));
            }
        }
        return result;
    }

    /** Every opening of a new station, in use or not, for the fit-out to keep clear. */
    static List<BlockPos> doors(StationData.Station s) {
        var doors = new ArrayList<BlockPos>();
        for (var gate : gates(s)) doors.addAll(gate.panels());
        for (var port : sockets(s)) doors.add(port.lower());
        for (var port : CabinYard.STARTER) doors.add(port.lower());
        doors.add(TERMINAL_HATCH.lower());
        return doors;
    }

    static List<Port> sockets(StationData.Station s) { return form(s.layout()).freePorts(); }

    static Port freePort(ServerLevel level, StationData.Station station, BlockPos world) {
        var local = world.subtract(station.anchor());
        var gate = gate(station, world);
        if (gate == null || gate.connected()) return null;
        for (var annex : station.annexes) {
            for (var port : annex.exits()) if (port.panels().contains(local)) return port;
        }
        for (var port : form(station.layout()).freePorts()) {
            if (!port.panels().contains(local) || !station.hasDeck(deck(station.layout(), port.lower()))) continue;
            for (var module : List.of(StationModule.SMELTERY, StationModule.GRAVITY_CONTROL)) {
                if (module.rearHatch(station.layout()) && port.equals(rearPort(station.layout(), module))
                        && !StationModules.formedAtPort(level, station, module)) return null;
            }
            return port;
        }
        return null;
    }

    static void closeUnpoweredCabinGates(ServerLevel level, StationData.Station station) {
        if (station.annexes.isEmpty() || station.energy > 0 && station.oxygen > 0) return;
        for (var gate : gates(station)) {
            if (!gate.panels().stream().anyMatch(local -> wideGate(station, local))) continue;
            boolean open = gate.panels().stream().map(station.anchor()::offset)
                    .filter(level::hasChunkAt).map(level::getBlockState)
                    .anyMatch(state -> state.is(StationBlocks.BULKHEAD.get()) && state.getValue(BlockStateProperties.OPEN));
            if (open && cycle(level, station, gate, false))
                cn.minerealms.ImmersiveAstra.station.airlock.StationPressure.invalidate(level, station);
        }
    }

    static boolean cycle(ServerLevel level, StationData.Station station, Gate gate, boolean open) {
        boolean sealedBerth = dockingCap(gate) && StationTemplate.sealedCrewCarrier(level, station) != null
                || gate.equals(StationLunarPort.OUTER_GATE) && StationLunarPort.sealedByLander(level, station);
        if (open && (station.energy <= 0 || station.oxygen <= 0)
                && gate.panels().stream().anyMatch(local -> wideGate(station, local))) return false;
        if (open && (!gate.connected() && !sealedBerth || !StationTemplate.structureIntact(level, station)
                || gate.module() != null && !StationModules.formedAtPort(level, station, gate.module()))) return false;
        var anchor = station.anchor();
        var parts = new LinkedHashMap<BlockPos,Character>();
        for (var cell : gate.panels()) {
            if (!gateAvailable(station, gate, cell)) return false;
            if (wideGate(station, cell)) parts.putAll(CabinDesign.aperture(cell, gate.axis(), true));
            else parts.put(cell, 'P');
        }
        for (var part : parts.entrySet()) {
            var cell = part.getKey();
            var pos = anchor.offset(cell);
            if (!level.hasChunkAt(pos)) return false;
            var state = level.getBlockState(pos);
            if (!matchesPart(state, gate.axis(), part.getValue())) return false;
            if (!open && !level.getEntities((Entity) null, new AABB(pos), entity -> !entity.isSpectator()).isEmpty()) {
                return false;
            }
        }
        if (open && !pressure(level, station, gate).habitable().containsAll(gate.panels())) return false;
        for (var cell : parts.keySet()) {
            var pos = anchor.offset(cell);
            level.setBlockAndUpdate(pos, level.getBlockState(pos).setValue(BlockStateProperties.OPEN, open));
        }
        return true;
    }

    public static Pressure pressure(ServerLevel level, StationData.Station station) {
        return pressure(level, station, null);
    }

    static Pressure pressure(ServerLevel level, StationData.Station station, Gate opening) {
        var base = form(station.layout());
        var anchor = station.anchor();
        var volume = new HashSet<BlockPos>();
        for (var cell : base.interior()) {
            if (station.hasDeck(deck(station.layout(), cell))
                    && (!station.openPassages || cell.getY() != 2 || !serviceNeck(station.layout(), cell))) volume.add(cell);
        }
        // Open-plan builds have no inner leaf. Keep the vestibule at standing height,
        // with a single cell only at the exterior pressure boundary.
        if (station.openPassages && station.stacked() && level.getBlockState(anchor.offset(2,2,0)).isAir())
            volume.add(new BlockPos(2,2,0));
        for (var annex : station.annexes) volume.addAll(annex.interior());
        if (station.lunarCollar) volume.addAll(StationLunarPort.VOLUME);
        for (var gate : gates(station)) {
            if (gate.module() != null && StationModules.formedAtPort(level, station, gate.module())) {
                gate.module().addInterior(volume, station.layout());
            }
            for (var cell : gate.panels()) {
                if (!gateAvailable(station, gate, cell)) continue;
                var pos = anchor.offset(cell);
                if (!level.hasChunkAt(pos)) continue;
                var state = level.getBlockState(pos);
                boolean extraDoorOpen = (state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock
                        || state.is(cn.minerealms.ImmersiveAstra.station.airlock.AirlockBlocks.PANEL.get()))
                        && state.getValue(BlockStateProperties.OPEN);
                boolean passage = station.openPassages && (state.isAir() || extraDoorOpen)
                        && gate.connected() && gate.module() == null
                        && (gate.axis().isVertical() && gate.panels().size() == 2
                        && gate.panels().stream().allMatch(panel -> gateAvailable(station, gate, panel))
                        || cell.getY() == 1 && serviceNeck(station.layout(), cell)
                        || cell.getX() == 2 && cell.getZ() == 0);
                if (passage || gate.equals(opening) || state.is(StationBlocks.BULKHEAD.get()) && state.getValue(BlockStateProperties.OPEN)) {
                    volume.add(cell);
                }
            }
        }
        // Closed player-installed seals split adjacent rooms before the pressure walk.
        volume.removeIf(cell -> {
            var pos = anchor.offset(cell);
            if (!level.hasChunkAt(pos)) return false;
            var state = level.getBlockState(pos);
            return (state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock
                    || state.is(cn.minerealms.ImmersiveAstra.station.airlock.AirlockBlocks.PANEL.get()))
                    && !state.getValue(BlockStateProperties.OPEN);
        });
        boolean sealedBerth = volume.contains(new BlockPos(2, 1, -3)) && StationTemplate.sealedCrewCarrier(level, station) != null;
        boolean sealedLunar = volume.contains(StationLunarPort.OUTER) && StationLunarPort.sealedByLander(level, station);
        var frameLeaks = new LinkedHashMap<BlockPos,BlockPos>();
        for (var annex : station.annexes) {
            if (annex.design == null || !annex.design.wide()) continue;
            var direction = annex.parent().outward();
            var axis = direction.getAxis();
            for (int depth = 1; depth <= 3; depth++) {
                var center = annex.parent().lower().relative(direction, depth);
                checkFrame(level, anchor, center, axis, false, frameLeaks);
            }
        }
        for (var gate : gates(station)) for (var center : gate.panels()) {
            if (wideGate(station, center)) checkFrame(level, anchor, center, gate.axis(), true, frameLeaks);
        }
        var remaining = new HashSet<>(volume);
        var safe = new HashSet<BlockPos>();
        var leaks = new ArrayList<BlockPos>();
        while (!remaining.isEmpty()) {
            var first = remaining.iterator().next();
            var room = new ArrayList<BlockPos>();
            var queue = new ArrayDeque<BlockPos>();
            queue.add(first);
            remaining.remove(first);
            BlockPos leak = null;
            while (!queue.isEmpty()) {
                var current = queue.removeFirst();
                room.add(current);
                if (leak == null) leak = frameLeaks.get(current);
                for (Direction side : Direction.values()) {
                    if (sealedBerth && side == Direction.NORTH && current.getX() == 2 && current.getZ() == -3
                            && current.getY() == 1) continue;
                    if (sealedLunar && side == Direction.WEST && StationLunarPort.OUTER_GATE.panels().contains(current)) continue;
                    var next = current.relative(side);
                    if (remaining.remove(next)) queue.add(next);
                    else if (leak == null && !volume.contains(next)
                            && !PressureSeal.seals(level, anchor.offset(next), side.getOpposite())) {
                        leak = anchor.offset(next);
                    }
                }
            }
            if (leak == null) safe.addAll(room);
            else leaks.add(leak);
        }
        return new Pressure(Set.copyOf(safe), List.copyOf(leaks));
    }

    private static void checkFrame(ServerLevel level, BlockPos anchor, BlockPos center, Direction.Axis axis,
                                   boolean door, Map<BlockPos,BlockPos> leaks) {
        var middle = anchor.offset(center);
        boolean open = door && level.hasChunkAt(middle) && matchesPart(level.getBlockState(middle), axis, 'P')
                && level.getBlockState(middle).getValue(BlockStateProperties.OPEN);
        for (var part : CabinDesign.aperture(center, axis, door).entrySet()) {
            var world = anchor.offset(part.getKey());
            if (level.hasChunkAt(world)) {
                var state = level.getBlockState(world);
                if (matchesPart(state, axis, part.getValue()) && state.getValue(BlockStateProperties.OPEN) == open) continue;
            }
            leaks.put(center, world);
            if (door) {
                leaks.put(center.relative(Direction.get(Direction.AxisDirection.POSITIVE, axis)), world);
                leaks.put(center.relative(Direction.get(Direction.AxisDirection.NEGATIVE, axis)), world);
            }
            return;
        }
    }

    private static boolean dockingCap(Gate gate) {
        return gate.panels().contains(new BlockPos(2, 1, -3)) && !gate.connected();
    }

    private static boolean gateAvailable(StationData.Station station, Gate gate, BlockPos cell) {
        return !form(station.layout()).gates().contains(gate) || station.hasDeck(deck(station.layout(), cell));
    }
}
