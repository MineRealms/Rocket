package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;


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
    static final Port TERMINAL_HATCH = new Port(new BlockPos(2, 1, -3), Direction.NORTH);

    private StationTopology() {}

    record Port(BlockPos lower, Direction outward, boolean single) {
        Port(BlockPos lower, Direction outward) { this(lower, outward, false); }
        List<BlockPos> panels() {
            if (single) return List.of(lower);
            return outward.getAxis().isVertical() ? List.of(lower) : List.of(lower, lower.above());
        }
    }

    record Gate(Direction.Axis axis, List<BlockPos> panels, StationModule module, boolean connected) {}
    record Form(Map<BlockPos, Character> blocks, Set<BlockPos> interior, List<Gate> gates, List<Port> freePorts) {}


    private static final class Blueprint {
        static final Form PHASED = build(StationLayout.PHASED);
    }
    static Form phased() { return Blueprint.PHASED; }

    /** Every opening of a new station, in use or not, for the fit-out to keep clear. */
    static List<BlockPos> doors() {
        var doors = new java.util.ArrayList<BlockPos>();
        for (var gate : phased().gates()) doors.addAll(gate.panels());
        for (var port : phased().freePorts()) doors.add(port.lower());
        for (var port : CabinYard.STARTER) doors.add(port.lower());
        return doors;
    }

    static boolean ladderSupport(BlockPos cell) {
        var layout = StationLayout.PHASED;
        if (cell.getX() != NODE_X || cell.getZ() != layout.nodeZ + 1) return false;
        return Math.abs(cell.getY() - CENTER_Y) <= 1
                || Math.abs(cell.getY() - CENTER_Y - layout.levelSpacing) <= 1
                || Math.abs(cell.getY() - CENTER_Y + layout.levelSpacing) <= 1;
    }

    static boolean inShaft(BlockPos cell) {
        var layout = StationLayout.PHASED;
        if (cell.getX() != NODE_X || cell.getZ() != layout.nodeZ) return false;
        int rise = Math.abs(cell.getY() - CENTER_Y);
        return rise >= RADIUS && rise <= layout.levelSpacing - RADIUS;
    }

    static Gate deckConnection(int deck) {
        var layout = StationLayout.PHASED;
        int bottom = deck == 1 ? CENTER_Y : CENTER_Y - layout.levelSpacing;
        return pair(port(layout, bottom, Direction.UP), port(layout, bottom + layout.levelSpacing, Direction.DOWN), null);
    }

    static int deck(StationLayout layout, BlockPos cell) {
        if (cell.getZ() < layout.nodeZ - RADIUS) return 0;
        if (cell.getY() > CENTER_Y + RADIUS) return 1;
        return cell.getY() < CENTER_Y - RADIUS ? 2 : 0;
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
        Map<BlockPos, Character> blocks = new LinkedHashMap<>();
        var rooms = new HashSet<BlockPos>();
        var gates = new ArrayList<Gate>();
        var freePorts = new ArrayList<Port>();
        char hull = 'C';
        char rib = 'R';
        char ladder = 'J';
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
                for (var panel : stationPort.panels()) blocks.put(panel, 'P');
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
                else if (z == TERMINAL_HATCH.lower().getZ()) blocks.put(pos, 'P');
                else rooms.add(pos);
            }
        }
        // The terminal hatch isolates the adapter. Internal transfer uses the service-side door.
        gates.add(new Gate(Direction.Axis.Z, new Port(new BlockPos(2, 1, 0), Direction.NORTH).panels(), null, true));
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
        return new Form(java.util.Collections.unmodifiableMap(blocks),
                Set.copyOf(rooms), List.copyOf(gates), List.copyOf(freePorts));
    }

    static Gate pair(Port a, Port b, StationModule module) {
        var panels = new ArrayList<>(a.panels());
        panels.addAll(b.panels());
        return new Gate(a.outward().getAxis(), List.copyOf(panels), module, true);
    }

}
