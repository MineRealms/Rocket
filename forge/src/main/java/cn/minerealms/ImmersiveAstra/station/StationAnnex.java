package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.station.StationTopology.Port;
import cn.minerealms.ImmersiveAstra.station.airlock.StationPressure;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.ForgeEventFactory;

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
    java.util.UUID serial;
    boolean operational;
    boolean interiorDecorated;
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

    private record Shape(Port entrance, List<Port> exits, List<StationTemplate.Cell> blocks, Set<BlockPos> panelPositions, Set<BlockPos> interior) {}

    StationAnnex(Kind kind, Port parent) {
        this(kind, parent, true);
    }

    StationAnnex(Kind kind, Port parent, boolean openPassages) {
        this.kind = kind;
        this.parent = parent;
        this.openPassages = openPassages;
    }

    void paint(java.util.Map<BlockPos,Integer> cells,int tint){
        for(var part:blocks())cells.put(part.local(),tint);
    }

    Port parent() { return parent; }
    StationTrimSnapshot.Annex trim() {
        return new StationTrimSnapshot.Annex(kind, parent, openPassages, design, roll);
    }

    Map<BlockPos, Character> trimWalls() {
        var walls = new LinkedHashMap<BlockPos, Character>();
        for (var cell : blocks()) {
            var state = cell.state();
            walls.put(cell.local(), state.is(StationBlocks.CASING.get()) ? 'C'
                    : state.is(StationBlocks.RIB.get()) ? 'R'
                    : state.is(StationBlocks.BULKHEAD.get()) ? 'P' : 'J');
        }
        return walls;
    }

    Port entrance() { return shape().entrance(); }
    List<Port> exits() { return shape().exits(); }
    List<StationTemplate.Cell> blocks() { return shape().blocks(); }
    Set<BlockPos> interior() { return shape().interior(); }

    boolean hasPanel(BlockPos local) { return shape().panelPositions().contains(local); }

    boolean powerConnected(ServerLevel level, StationData.Station station) {
        // The list is in construction order. Walk towards the original station without crossing unloaded chunks.
        var branch = this;
        for (int i = station.annexes.indexOf(this); i >= 0; i--) {
            var candidate = station.annexes.get(i);
            if (candidate != branch && !candidate.exits().contains(branch.parent())) continue;
            branch = candidate;
            for (var port : List.of(branch.parent(), branch.entrance())) {
                for (var local : port.panels()) {
                    var pos = station.anchor().offset(local);
                    if (!level.hasChunkAt(pos) || !level.getBlockState(pos).is(StationBlocks.BULKHEAD.get())) return false;
                }
            }
        }
        for (var module : List.of(StationModule.SMELTERY, StationModule.GRAVITY_CONTROL)) {
            if (branch.parent().equals(StationTopology.rearPort(station.layout(), module)))
                return StationModules.formedAtPort(level, station, module) && StationModules.hasLinks(level, station, module);
        }
        return true;
    }

    CompoundTag save() {
        var tag = new CompoundTag();
        tag.putString("Kind", kind.name());
        tag.putBoolean("Single", parent.single());
        if (design != null) {
            tag.put("Spec", design.save());
            tag.putUUID("Serial", serial);
            tag.putInt("Roll", roll);
            tag.putInt("Battery", battery);
        }
        tag.putBoolean("OpenPassages", openPassages);
        tag.putBoolean("InteriorDecorated", interiorDecorated);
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
            a.interiorDecorated = tag.getBoolean("InteriorDecorated");
            if (a.battery > 0) a.battery = Math.max(1, Math.min(a.design.tier()+2, tag.getInt("Battery")));
            return a;
        }
        var a = new StationAnnex(kind, socket, tag.getBoolean("OpenPassages"));
        a.interiorDecorated = tag.getBoolean("InteriorDecorated");
        return a;
    }

    private Shape shape() {
        if (shape != null) return shape;
        if (design != null) {
            var geometry = cabinShape();
            var parts = new ArrayList<StationTemplate.Cell>();
            geometry.walls().forEach((pos, role) -> parts.add(new StationTemplate.Cell(pos,
                    CabinPlatform.state(role,parent.outward()))));
            return shape = new Shape(geometry.entrance(), geometry.exits(), List.copyOf(parts),
                    geometry.walls().keySet(), geometry.rooms());
        }
        var cells = new LinkedHashMap<BlockPos, StationTemplate.Cell>();
        var rooms = new HashSet<BlockPos>();
        var exits = new ArrayList<Port>();
        var heading = parent.outward();
        var entry = new Port(parent.lower().relative(heading, 4), heading.getOpposite());
        var hull = StationBlocks.CASING.get().defaultBlockState();
        var rib = StationBlocks.RIB.get().defaultBlockState();
        var ladder = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH);
        for (int depth = 1; depth <= 3; depth++) {
            var middle = parent.lower().relative(heading, depth);
            if (heading.getAxis().isVertical()) {
                for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                    var pos = middle.offset(x, 0, z);
                    boolean center = x == 0 && z == 0;
                    if (!center || !openPassages) cells.put(pos, new StationTemplate.Cell(pos, center ? ladder : rib));
                    if (center) rooms.add(pos);
                }
            } else {
                for (int across = -1; across <= 1; across++) for (int y = -1; y <= 2; y++) {
                    var pos = middle.relative(heading.getClockWise(), across).above(y);
                    if (across == 0 && (y == 0 || y == 1)) rooms.add(pos);
                    else cells.put(pos, new StationTemplate.Cell(pos, rib));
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
                else cells.put(pos, new StationTemplate.Cell(pos, Math.abs(y) == 2 ? rib : hull));
            }
            for (int y = -1; !openPassages && y <= 1; y++) {
                var rung = center.above(y);
                cells.put(rung, new StationTemplate.Cell(rung, ladder));
                cells.put(rung.south(), new StationTemplate.Cell(rung.south(), rib));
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
                    else cells.put(pos, new StationTemplate.Cell(pos, y == -1 ? StationBlocks.CASING.get().defaultBlockState()
                            : depth % 5 == 0 ? rib : hull));
                }
            }
            exits.add(new Port(entry.lower().relative(heading, 10), heading));
        }
        var ports = new ArrayList<>(exits);
        ports.add(entry);
        for (var port : ports) for (var panel : port.panels()) {
            cells.put(panel, new StationTemplate.Cell(panel, StationBulkhead.panel(port.outward().getAxis())));
        }
        shape = new Shape(entry, List.copyOf(exits), List.copyOf(cells.values()), Set.copyOf(cells.keySet()), Set.copyOf(rooms));
        return shape;
    }

    static boolean withinSite(BlockPos local) {
        return Math.abs(local.getX()) <= 64 && Math.abs(local.getZ()) <= 64 && Math.abs(local.getY()) <= 45;
    }

    static final class Kit extends Item {
        private final Kind kind;

        Kit(Kind kind) {
            super(new Properties().stacksTo(16));
            this.kind = kind;
        }

        @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
            var player = context.getPlayer();
            if (player == null || !context.getLevel().getBlockState(context.getClickedPos()).is(StationBlocks.BULKHEAD.get())) {
                return InteractionResult.PASS;
            }
            if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
            var station = StationModules.station(level, context.getClickedPos());
            if (station == null || !station.phased() || !station.canBuild(player.getUUID()) || player.isSpectator()
                    || station.status != StationData.Status.READY || station.travel != StationData.Travel.IDLE
                    || station.cabins.job != null || station.annexes.size() >= 32) return InteractionResult.FAIL;
            var port = StationTopology.freePort(level, station, context.getClickedPos());
            if (port == null || kind == Kind.CARGO && port.outward().getAxis().isVertical()) {
                player.displayClientMessage(Component.translatable("immersiveastra.station.annex.socket"), true);
                return InteractionResult.FAIL;
            }
            var wing = new StationAnnex(kind, port);
            var anchor = station.anchor();
            var reserved = new HashSet<BlockPos>();
            for (var cell : StationTemplate.expansionCells(1)) reserved.add(cell.local());
            for (var cell : StationTemplate.expansionCells(2)) reserved.add(cell.local());
            var footprint = new HashSet<>(wing.interior());
            for (var cell : wing.blocks()) footprint.add(cell.local());
            var chunks = new HashSet<ChunkPos>();
            for (var local : footprint) {
                var pos = anchor.offset(local);
                if (!withinSite(local) || reserved.contains(local)) {
                    player.displayClientMessage(Component.translatable("immersiveastra.station.annex.obstructed", pos.toShortString()), false);
                    return InteractionResult.FAIL;
                }
                chunks.add(new ChunkPos(pos));
            }
            for (var chunk : chunks) level.getChunk(chunk.x, chunk.z);
            for (var local : footprint) {
                var pos = anchor.offset(local);
                if (!level.getWorldBorder().isWithinBounds(pos) || !level.mayInteract(player, pos) || !level.isEmptyBlock(pos)
                        || !level.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty()) {
                    player.displayClientMessage(Component.translatable("immersiveastra.station.annex.obstructed", pos.toShortString()), false);
                    return InteractionResult.FAIL;
                }
            }
            var pack = StationEquipment.STRUCTURAL_PACK.get();
            int packs = StationMaterials.packsForBlocks(wing.blocks().size());
            int available = player.getInventory().items.stream().filter(stackInSlot -> stackInSlot.is(pack))
                    .mapToInt(ItemStack::getCount).sum();
            Map<Item, Integer> bill = new LinkedHashMap<>();
            if (available >= packs) bill.put(pack, packs);
            else for (var cell : wing.blocks()) bill.merge(cell.state().getBlock().asItem(), 1, Integer::sum);
            if (!StationExpansion.canPay(player, bill) || !place(level, context, wing, anchor, bill)) return InteractionResult.FAIL;
            StationService.keep(level.getServer(), station, false);
            station.annexes.add(wing);
            StationService.keep(level.getServer(), station, true);
            station.revision++;
            StationData.get(level.getServer()).setDirty();
            StationPressure.invalidate(level, station);
            if (!player.isCreative()) context.getItemInHand().shrink(1);
            player.displayClientMessage(Component.translatable("immersiveastra.station.annex.attached"), true);
            return InteractionResult.CONSUME;
        }

        private static boolean place(ServerLevel level, UseOnContext context, StationAnnex wing, BlockPos anchor,
                                     Map<Item, Integer> bill) {
            var history = new ArrayList<BlockSnapshot>();
            boolean placed = false;
            try {
                for (var cell : wing.blocks()) {
                    var pos = anchor.offset(cell.local());
                    history.add(BlockSnapshot.create(level.dimension(), level, pos));
                    if (!level.setBlock(pos, cell.state(), Block.UPDATE_CLIENTS)) return false;
                }
                var player = context.getPlayer();
                if (ForgeEventFactory.onMultiBlockPlace(player, history, context.getClickedFace())) return false;
                for (var cell : wing.blocks()) {
                    if (!level.getBlockState(anchor.offset(cell.local())).equals(cell.state())) return false;
                }
                placed = StationExpansion.pay(player, bill);
                return placed;
            } finally {
                if (!placed) for (int i = history.size() - 1; i >= 0; i--) history.get(i).restore(true, false);
            }
        }
    }
}
