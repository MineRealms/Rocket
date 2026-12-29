package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.station.StationTopology.Port;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class StationAnnex {
    enum Kind { NODE, CARGO, CUSTOM }
    CabinDesign design;
    private CabinDesign.Shape cabin;
    CabinDesign.Shape cabinShape(){
        if(cabin==null)cabin=design.generate(parent,roll);
        return cabin;
    }
    int roll;
    int battery;
    final CabinCells cells=new CabinCells();
    java.util.UUID serial;
    boolean operational;
    static StationAnnex custom(Port port, CabinDesign design, int roll, java.util.UUID serial) {
        if (roll < 0 || roll > 3) throw new IllegalArgumentException("Invalid roll");
        var a = new StationAnnex(Kind.CUSTOM, port);
        a.design = design;
        a.roll = roll;
        a.serial = serial;
        a.battery = design.kind() == CabinDesign.SERVICE ? 1 : 0;
        return a;
    }
    private final Kind kind;
    private final Port parent;
    private final boolean openPassages;
    private Shape shape;

    private record Shape(Port entrance, List<Port> exits, StationPlan plan) {}

    StationAnnex(Kind kind, Port parent) {
        this(kind, parent, true);
    }

    StationAnnex(Kind kind, Port parent, boolean openPassages) {
        this.kind = kind;
        this.parent = parent;
        this.openPassages = openPassages;
    }

    void paint(java.util.Map<BlockPos,Integer> cells,int tint){
        for(var pos:plan().walls().keySet())cells.put(pos,tint);
    }

    Port parent() { return parent; }
    StationTrimSnapshot.Annex trim() {
        return new StationTrimSnapshot.Annex(kind, parent, openPassages, design, roll);
    }

    Map<BlockPos, Character> trimWalls() {
        return plan().walls();
    }

    Port entrance() { return shape().entrance(); }
    List<Port> exits() { return shape().exits(); }
    StationPlan plan() { return shape().plan(); }

    CompoundTag save() {
        var tag = new CompoundTag();
        tag.putString("Kind", kind.name());
        tag.putBoolean("Single", parent.single());
        if (design != null) {
            tag.put("Spec", design.save());
            tag.putUUID("Serial", serial);
            tag.putInt("Roll", roll);
            tag.putInt("Battery", battery);
            if (battery>0) tag.putIntArray("BatterySlots", cells.save(battery));
        }
        tag.putBoolean("OpenPassages", openPassages);
        tag.putLong("Socket", parent.lower().asLong());
        tag.putString("Outward", parent.outward().getName());
        return tag;
    }

    static StationAnnex load(CompoundTag tag) {
        var outward = Direction.byName(tag.getString("Outward"));
        var pos = BlockPos.of(tag.getLong("Socket"));
        var kind = Kind.valueOf(tag.getString("Kind"));
        if (outward == null || !withinSite(pos) || kind == Kind.CARGO && outward.getAxis().isVertical()) {
            throw new IllegalStateException("Invalid station annex");
        }
        var socket = new Port(pos, outward, tag.getBoolean("Single"));
        if (kind == Kind.CUSTOM) {
            var a = custom(socket, CabinDesign.read(tag.getCompound("Spec")), tag.getInt("Roll"), tag.getUUID("Serial"));
            if (a.battery > 0) {
                a.battery = Math.max(1, Math.min(a.design.tier()+2, tag.getInt("Battery")));
                a.cells.load(tag.getIntArray("BatterySlots"),a.battery,a.design.tier()+2);
            }
            return a;
        }
        return new StationAnnex(kind, socket, tag.getBoolean("OpenPassages"));
    }

    private Shape shape() {
        if (shape != null) return shape;
        if (design != null) {
            var geometry = cabinShape();
            return shape = new Shape(geometry.entrance(), geometry.exits(),
                    new StationPlan(geometry.walls(),geometry.rooms()));
        }
        var cells = new LinkedHashMap<BlockPos, Character>();
        var rooms = new HashSet<BlockPos>();
        var exits = new ArrayList<Port>();
        var heading = parent.outward();
        var entry = new Port(parent.lower().relative(heading, 4), heading.getOpposite());
        char hull = 'C';
        char rib = 'R';
        char ladder = 'J';
        for (int depth = 1; depth <= 3; depth++) {
            var middle = parent.lower().relative(heading, depth);
            if (heading.getAxis().isVertical()) {
                for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                    var pos = middle.offset(x, 0, z);
                    boolean center = x == 0 && z == 0;
                    if (!center || !openPassages) cells.put(pos, center ? ladder : rib);
                    if (center) rooms.add(pos);
                }
            } else {
                for (int across = -1; across <= 1; across++) for (int y = -1; y <= 2; y++) {
                    var pos = middle.relative(heading.getClockWise(), across).above(y);
                    if (across == 0 && (y == 0 || y == 1)) rooms.add(pos);
                    else cells.put(pos, rib);
                }
            }
        }
        if (kind == Kind.NODE) {
            var center = entry.lower().relative(heading, 2);
            if (heading.getAxis().isHorizontal()) center = center.above();
            if (!openPassages && entry.outward() == Direction.SOUTH) center = center.east();
            for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) for (int z = -2; z <= 2; z++) {
                var pos = center.offset(x, y, z);
                if (Math.abs(x) < 2 && Math.abs(y) < 2 && Math.abs(z) < 2) rooms.add(pos);
                else cells.put(pos, Math.abs(y) == 2 ? rib : hull);
            }
            for (int y = -1; !openPassages && y <= 1; y++) {
                var rung = center.above(y);
                cells.put(rung, ladder);
                cells.put(rung.south(), rib);
                rooms.remove(rung.south());
            }
            for (var side : Direction.values()) {
                if (side == entry.outward()) continue;
                var loc = center.relative(side, 2);
                if (side.getAxis().isHorizontal()) loc = loc.below();
                if (!openPassages && side == Direction.SOUTH) loc = loc.west();
                exits.add(new Port(loc, side));
            }
        } else {
            for (int depth = 0; depth <= 10; depth++) {
                var section = entry.lower().relative(heading, depth);
                for (int y = -2; y <= 5; y++) for (int u = -5; u <= 5; u++) {
                    if ((y == -2 || y == 5) && Math.abs(u) > 4) continue;
                    var pos = section.relative(heading.getClockWise(), u).above(y);
                    if (depth > 0 && depth < 10 && Math.abs(u) <= 3 && y >= 0 && y <= 3) rooms.add(pos);
                    else cells.put(pos, y == -1 ? 'D'
                            : depth % 5 == 0 ? rib : hull);
                }
            }
            exits.add(new Port(entry.lower().relative(heading, 10), heading));
        }
        var ports = new ArrayList<>(exits);
        ports.add(entry);
        for (var port : ports) for (var panel : port.panels()) {
            cells.put(panel, 'P');
        }
        shape = new Shape(entry, List.copyOf(exits), new StationPlan(java.util.Collections.unmodifiableMap(cells),Set.copyOf(rooms)));
        return shape;
    }

    static boolean withinSite(BlockPos local) {
        return Math.abs(local.getX()) <= 64 && Math.abs(local.getZ()) <= 64 && Math.abs(local.getY()) <= 45;
    }

}
