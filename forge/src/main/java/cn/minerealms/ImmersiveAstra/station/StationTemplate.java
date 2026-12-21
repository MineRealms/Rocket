package cn.minerealms.ImmersiveAstra.station;

import static cn.minerealms.ImmersiveAstra.launch.gt.ServiceHatches.Role.*;
import cn.minerealms.ImmersiveAstra.hv.HvBlocks;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** The starter hull and its fittings share one ordered blueprint and bill of materials. */
public final class StationTemplate {
    private static final int DECK_MIN_X=-2,DECK_MAX_X=19,DECK_MIN_Z=-6,DECK_MAX_Z=-1;
    private static final int[] SERVICE_WIDTH = {3, 4, 5, 5, 5, 5, 5, 4, 3};
    public record Cell(BlockPos local,BlockState state){}
    private StationTemplate(){}
    private static char legacySymbol(int x,int y,int z){
        if(y==0)return 'D';
        if(z==0){
            if(x==1&&y==1)return 'S';if(x==2&&(y==1||y==2))return 'H';
            if(x==0&&y==1)return 'I';if(x==4&&y==1)return 'O';
            if(x==0&&y==2)return 'F';if(x==4&&y==2)return 'E';
        }
        if((x==0||x==4)&&z>=2&&z<=4&&y==2)return 'W';
        return x==0||x==4||z==0||z==6||y==4?'C':' ';
    }

    static char symbol(int x, int y, int z, StationLayout layout) {
        char legacy = legacySymbol(x, y, z);
        if (!layout.cylindrical()) return legacy;
        if (layout.stacked() && x == 2 && (y == 1 || y == 2) && (z == 0 || z == layout.serviceLength - 1)) return 'P';
        if (z == 0 && (legacy == 'S' || legacy == 'H' || legacy == 'I' || legacy == 'O' || legacy == 'F' || legacy == 'E')) {
            return legacy;
        }
        if (layout == StationLayout.PHASED && z >= 6 && z <= 12) return serviceGallery(x, y, z);
        char cell = StationCylinder.cell(x, y, z, layout.serviceLength, layout);
        return cell == 'F' ? 'D' : cell;
    }

    private static char serviceGallery(int x, int y, int z) {
        int u = Math.abs(x - 2);
        if (y < -2 || y > 6 || u > SERVICE_WIDTH[y + 2]) return ' ';
        if (z == 6 || z == 12) {
            // The collars close the wider volume around the original central passage.
            if (StationCylinder.cell(x, y, 3, 19, StationLayout.EXTENDED) == 'A') return 'A';
            return y == 0 ? 'D' : 'R';
        }
        if (y == 0) return 'D';
        if (u <= 3 && y >= 1 && y <= 4) return 'A';
        if (y == 2 && u >= 4 && z != 9) return 'W';
        return z == 9 ? 'R' : 'C';
    }

    static int coreMin(StationLayout layout) {
        return layout == StationLayout.PHASED ? -3 : layout.cylindrical() ? StationCylinder.MIN : 0;
    }

    static int coreMax(StationLayout layout) {
        return layout == StationLayout.PHASED ? 7 : layout.cylindrical() ? StationCylinder.MAX : 4;
    }

    public static boolean cylindricalInterior(int x, int y, int z) {
        var layout = StationLayout.CYLINDRICAL;
        return z > 0 && z < layout.serviceLength - 1 && symbol(x, y, z, layout) == 'A';
    }

    public static BlockState state(char symbol,int y){return switch(symbol){
        case 'S'->StationMachines.CORE.getBlock().defaultBlockState();
        case 'D'->StationBlocks.FLOOR.get().defaultBlockState();case 'W'->StationBlocks.WINDOW.get().defaultBlockState();
        case 'C'->StationBlocks.CASING.get().defaultBlockState();
        case 'R'->GTBlocks.CASING_STEEL_SOLID.get().defaultBlockState();
        case 'P','H'->StationBulkhead.panel(Direction.Axis.Z);
        case 'I'->GTMachines.ITEM_IMPORT_BUS[GTValues.HV].getBlock().defaultBlockState();
        case 'O'->GTMachines.ITEM_EXPORT_BUS[GTValues.HV].getBlock().defaultBlockState();
        case 'F'->GTMachines.FLUID_IMPORT_HATCH[GTValues.HV].getBlock().defaultBlockState();
        case 'E'->GTMachines.ENERGY_INPUT_HATCH[GTValues.HV].getBlock().defaultBlockState();
        default->Blocks.AIR.defaultBlockState();};}
    private static List<Cell> buildCells(StationLayout layout) {
        List<Cell> list=new ArrayList<>();
        boolean cylindrical = layout.cylindrical();
        int min = coreMin(layout);
        int max = coreMax(layout);
        for (int z = 0; z < layout.serviceLength; z++) for (int y = min; y <= max; y++) for (int x = min; x <= max; x++) {
            char c = symbol(x, y, z, layout);
            if (layout.stacked() && x == 2 && y == 2 && z == 0) c = 'C';
            if (c != ' ' && c != 'A') list.add(new Cell(new BlockPos(x, y, z), state(c, y)));
        }
        if (layout.stacked()) {
            list.addAll(StationTopology.blocks(layout));
        } else {
            for(int x=DECK_MIN_X;x<=DECK_MAX_X;x++)for(int z=DECK_MIN_Z;z<=DECK_MAX_Z;z++)
                if (!cylindrical || x >= -1 && x <= 4 || z >= -5 && z <= -2)
                    list.add(new Cell(new BlockPos(x,0,z),StationBlocks.FLOOR.get().defaultBlockState()));
        }
        int panelStart = layout == StationLayout.EXTENDED ? 7 : layout == StationLayout.PHASED ? 2 : layout.stacked() ? 1 : 2;
        for (int x : cylindrical ? new int[]{-3,-2,6,7} : new int[]{-2,-1,5,6}) {
            for (int z = panelStart; z < panelStart + 4; z++) {
                list.add(new Cell(new BlockPos(x, 1, z), HvBlocks.PHOTOVOLTAIC_PANEL.get().defaultBlockState()));
            }
        }
        return List.copyOf(list);
    }

    private static boolean inDockDeck(int x, int z) {
        return x >= DECK_MIN_X && x <= DECK_MAX_X && z >= DECK_MIN_Z && z <= DECK_MAX_Z;
    }

    private static final class Blueprints {
        static final Map<StationLayout, Set<BlockPos>> MOUNTS = new EnumMap<>(StationLayout.class);
        static final Map<StationLayout, Blueprint> ALL = new EnumMap<>(StationLayout.class);
        static final Blueprint OPEN, OPEN_PV, OPEN_LEGACY;
        static {
            for (var layout : StationLayout.values()) {
                var cells = buildCells(layout);
                var mounts = new HashSet<BlockPos>();
                for (var cell : cells) if (lightingPanel(cell.state())) mounts.add(cell.local());
                MOUNTS.put(layout, Set.copyOf(mounts));
                var starter = cells;
                List<Cell> upper = List.of(), lower = List.of(), withUpper = cells;
                if (layout == StationLayout.PHASED) {
                    starter = cells.stream().filter(cell -> StationTopology.deck(layout, cell.local()) == 0).toList();
                    upper = cells.stream().filter(cell -> StationTopology.deck(layout, cell.local()) == 1).toList();
                    lower = cells.stream().filter(cell -> StationTopology.deck(layout, cell.local()) == 2).toList();
                    withUpper = cells.stream().filter(cell -> StationTopology.deck(layout, cell.local()) != 2).toList();
                }
                ALL.put(layout, new Blueprint(cells, starter, withUpper, upper, lower, buildBill(starter)));
            }
            var old = ALL.get(StationLayout.PHASED);
            OPEN_PV = opened(old, true);
            var starter = withDrives(OPEN_PV.starter());
            OPEN = new Blueprint(withDrives(OPEN_PV.cells()),starter,withDrives(OPEN_PV.withUpper()),
                    OPEN_PV.upper(),OPEN_PV.lower(),buildBill(starter));
            OPEN_LEGACY = opened(old, false);
        }
    }

    public static BlockPos solarRoot(boolean east) {
        return new BlockPos(east ? 6 : -2,1,3);
    }

    private static List<Cell> withDrives(List<Cell> original) {
        var result=new ArrayList<Cell>();
        for(var cell:original) {
            var pos=cell.local();
            if (cell.state().is(HvBlocks.PHOTOVOLTAIC_PANEL.get())) {
                if(pos.equals(solarRoot(false))||pos.equals(solarRoot(true)))
                    result.add(new Cell(pos,StationBlocks.SOLAR_BASE.get().defaultBlockState()));
            } else if (!(pos.getZ()==-3 && pos.getY()==3 && Math.abs(pos.getX()-2)<=1)) result.add(cell);
        }
        return List.copyOf(result);
    }

    private static Blueprint opened(Blueprint source, boolean composite) {
        var starter = openCells(source.starter(), composite);
        return new Blueprint(openCells(source.cells(), composite), starter, openCells(source.withUpper(), composite),
                openCells(source.upper(), composite), openCells(source.lower(), composite), buildBill(starter));
    }

    private static List<Cell> openCells(List<Cell> original, boolean composite) {
        var layout = StationLayout.PHASED;
        var cells = new ArrayList<Cell>();
        for (var cell : original) {
            var pos = cell.local();
            if (cell.state().is(Blocks.LADDER) || StationTopology.ladderSupport(layout, pos)) continue;
            if (pos.getX() == 2 && pos.getZ() == 0 && (pos.getY() == 1 || pos.getY() == 2)) continue;
            if (StationTopology.serviceNeck(layout, pos)) continue;
            if (!composite) { cells.add(cell); continue; }
            var block = cell.state();
            if (block.is(StationBlocks.FLOOR.get())) block = StationBlocks.CASING.get().defaultBlockState();
            if (block.is(GTBlocks.CASING_STEEL_SOLID.get())) block = StationBlocks.RIB.get().defaultBlockState();
            cells.add(new Cell(pos, block));
        }
        var rib = (composite ? StationBlocks.RIB.get() : GTBlocks.CASING_STEEL_SOLID.get()).defaultBlockState();
        if (original.stream().anyMatch(cell -> cell.local().equals(new BlockPos(2, 1, layout.serviceLength - 1)))) {
            for (int z = layout.serviceLength - 1; z <= layout.nodeZ - 2; z++) cells.add(new Cell(new BlockPos(2, 2, z), rib));
        }
        return List.copyOf(cells);
    }

    private static Blueprint blueprint(StationData.Station station) {
        if (!station.phased() || !station.openPassages) return Blueprints.ALL.get(station.layout());
        return !station.compositeShell ? Blueprints.OPEN_LEGACY : station.solarPedestals ? Blueprints.OPEN : Blueprints.OPEN_PV;
    }

    private record Blueprint(List<Cell> cells, List<Cell> starter, List<Cell> withUpper, List<Cell> upper,
                             List<Cell> lower, Map<Item, Integer> starterBill) {
        List<Cell> stage(int deck) {
            return switch (deck) {
                case 0 -> starter;
                case 1 -> withUpper;
                default -> cells;
            };
        }
    }

    public static List<Cell> cells() { return Blueprints.OPEN.stage(0); }
    public static List<Cell> cells(StationData.Station station) {
        var blueprint = blueprint(station);
        return station.phased() ? blueprint.stage(station.completedDecks) : blueprint.cells();
    }

    public static Map<Item, Integer> bill() { return Blueprints.OPEN.starterBill(); }
    public static Map<Item, Integer> bill(StationData.Station station) {
        return blueprint(station).starterBill();
    }

    static List<Cell> expansionCells(int deck) {
        return expansionCells(Blueprints.OPEN, deck);
    }

    static List<Cell> expansionCells(StationData.Station station, int deck) {
        return expansionCells(blueprint(station), deck);
    }

    private static List<Cell> expansionCells(Blueprint blueprint, int deck) {
        return deck == 1 ? blueprint.upper() : blueprint.lower();
    }

    static Map<Item, Integer> expansionBill(int deck) {
        return buildBill(expansionCells(deck));
    }

    static Map<Item, Integer> expansionBill(StationData.Station station, int deck) {
        return buildBill(expansionCells(station, deck));
    }

    private static Map<Item,Integer> buildBill(List<Cell> cells) {
        Map<Item,Integer> bill=new LinkedHashMap<>();
        for(Cell cell:cells){
            bill.merge(cell.state().getBlock().asItem(),1,Integer::sum);
        }return Collections.unmodifiableMap(bill);
    }
    private static boolean lightingPanel(BlockState state) {
        return StationSkin.deck(state) || StationSkin.rib(state) || state.is(StationBlocks.WINDOW.get());
    }

    public static boolean isLightingMount(ServerLevel level, StationData.Station station, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !lightingPanel(level.getBlockState(pos))) return false;
        var layout = station.layout();
        var local = pos.subtract(station.anchor());
        if (Blueprints.MOUNTS.get(layout).contains(local)) {
            return !station.phased() || station.hasDeck(StationTopology.deck(layout, local));
        }
        for (var annex : station.annexes) {
            if (annex.hasPanel(local)) return annex.powerConnected(level, station);
        }
        for (var module : StationModule.values()) {
            if (!module.supported(layout) || !station.hasDeck(module.requiredDeck())) continue;
            var cell = module.toLocal(station.anchor(), pos, layout);
            int x = cell.getX(), y = cell.getY(), z = cell.getZ();
            if (x < module.min(layout) || x > module.max(layout) || y < module.min(layout) || y > module.max(layout)
                    || z < module.startDepth(layout) || z >= module.length(layout)) continue;
            if ("FCWR".indexOf(module.symbol(x, y, z, layout)) >= 0 && StationModules.formedAtPort(level, station, module)
                    && StationModules.hasLinks(level, station, module)) return true;
        }
        return false;
    }

    static void installLights(ServerLevel level, StationData.Station station) {
        var lamp = cn.minerealms.ImmersiveAstra.station.lighting.StationLighting.PANEL.get().facing(Direction.DOWN);
        int ceiling = station.cylindrical() ? 4 : 3;
        for (int z = 2; z < station.layout().serviceLength - 1; z += station.cylindrical() ? 4 : 2) {
            var pos = station.anchor().offset(2, ceiling, z);
            if (level.isEmptyBlock(pos) && lamp.canSurvive(level, pos)) level.setBlockAndUpdate(pos, lamp);
        }
    }

    static BlockPos hatch(StationData.Station station){
        return station.anchor().offset(2,1,0);
    }

    public static boolean hatchClosed(ServerLevel level,StationData.Station station){
        BlockPos lower=hatch(station);
        if (station.stacked()) {
            var cap = lower.north(3);
            return StationBulkhead.seals(level.getBlockState(cap), Direction.Axis.Z)
                    && (StationBulkhead.seals(level.getBlockState(cap.above()), Direction.Axis.Z)
                        || level.getBlockState(cap.above()).is(GTBlocks.CASING_STEEL_SOLID.get())
                        || StationSkin.matches(level.getBlockState(cap.above()),StationBlocks.RIB.get()));
        }
        return StationBulkhead.seals(level.getBlockState(lower), Direction.Axis.Z)
                && StationBulkhead.seals(level.getBlockState(lower.above()), Direction.Axis.Z);
    }

    public static boolean supportsDockExit(ServerLevel level,StationData.Station station,Vec3 feet){
        BlockPos anchor=station.anchor();
        BlockPos floor=BlockPos.containing(feet.x,anchor.getY(),feet.z);
        BlockPos local=floor.subtract(anchor);
        return (station.stacked() ? local.getX()==2 && (local.getZ()==2 || local.getZ()==-2) : inDockDeck(local.getX(), local.getZ()))
                &&cn.minerealms.ImmersiveAstra.station.airlock.PressureSeal.seals(level,floor,net.minecraft.core.Direction.UP);
    }

    public static Vec3 crewMatingFace(StationData.Station station) {
        return Vec3.atLowerCornerOf(station.anchor()).add(2.5, 1.5, station.phased() && station.solarPedestals ? -3.24 : -2.625);
    }

    public static cn.minerealms.ImmersiveAstra.hv.HvRocketEntity sealedCrewCarrier(ServerLevel level, StationData.Station station) {
        if (station.travel != StationData.Travel.IDLE || !station.stacked() || station.isElevator()) return null;
        for (var id : station.docked) {
            if (level.getEntity(id) instanceof cn.minerealms.ImmersiveAstra.hv.HvRocketEntity craft
                    && craft.sealsStationCollar(station)) return craft;
        }
        return null;
    }

    public static boolean openCrewCollar(ServerLevel level, StationData.Station station, boolean open) {
        var gate = StationTopology.gate(station, hatch(station).north(3));
        if (gate == null) return false;
        if (!StationTopology.cycle(level, station, gate, open)) return false;
        cn.minerealms.ImmersiveAstra.station.airlock.StationPressure.invalidate(level, station);
        return true;
    }

    public static Vec3 crewVestibule(ServerLevel level, StationData.Station station, net.minecraft.world.entity.player.Player player) {
        if (sealedCrewCarrier(level,station)==null || station.status!=StationData.Status.READY || !station.accessible(player.getUUID())
                || player.level()!=level || station.energy<=0 || station.oxygen<=0 || station.absorber<=0) return null;
        var feet=Vec3.atBottomCenterOf(station.anchor().offset(2,1,-2));
        return cn.minerealms.ImmersiveAstra.station.airlock.StationPressure.habitable(level,station,feet.add(0,1.6,0))
                && cn.minerealms.ImmersiveAstra.rocket.CapsuleSafety.clearExit(level,player,feet,true) ? feet : null;
    }

    /** Pressurized destination of the crew transfer from a ship secured at its berth. */
    public static Vec3 dockTransfer(ServerLevel level, StationData.Station station, net.minecraft.world.entity.player.Player player) {
        if (!station.stacked() || station.status != StationData.Status.READY || station.travel != StationData.Travel.IDLE
                || !station.accessible(player.getUUID()) || player.level() != level
                || station.energy <= 0 || station.oxygen <= 0 || station.absorber <= 0
                || !hatchClosed(level, station) && sealedCrewCarrier(level, station) == null) return null;
        var entrance = Vec3.atBottomCenterOf(station.anchor().offset(2, 1, 2));
        return cn.minerealms.ImmersiveAstra.station.airlock.StationPressure.habitable(level, station, entrance.add(0, 1.6, 0))
                && cn.minerealms.ImmersiveAstra.rocket.CapsuleSafety.clearExit(level, player, entrance, true) ? entrance : null;
    }

    public static boolean matches(ServerLevel level,StationData.Station station){
        return structureIntact(level,station)&&hatchClosed(level,station);
    }

    static boolean matchesCell(StationData.Station station, Cell cell, BlockState actual) {
        // A sealed upper leaf on an older build can stay as a fixed wall.
        if (station.stacked() && cell.local().getX()==2 && cell.local().getY()==2
                && (cell.local().getZ()==0 || cell.local().getZ()==-3)
                && StationBulkhead.seals(actual, Direction.Axis.Z)) return true;
        if (station.lunarCollar && StationLunarPort.replaces(cell.local()))
            return actual.is(StationBlocks.BULKHEAD.get()) && actual.getValue(BlockStateProperties.AXIS) == Direction.Axis.X;
        if (actual.is(StationBlocks.BULKHEAD.get()) && cell.state().is(StationBlocks.BULKHEAD.get()))
            return actual.getValue(BlockStateProperties.AXIS) == cell.state().getValue(BlockStateProperties.AXIS)
                    && actual.getValue(StationBulkhead.FRAME).equals(cell.state().getValue(StationBulkhead.FRAME));
        if (station.phased() && actual.is(StationBlocks.BULKHEAD.get())
                && actual.getValue(BlockStateProperties.AXIS)==Direction.Axis.X
                && CabinYard.STARTER.stream().anyMatch(p->p.lower().equals(cell.local()))) return true;
        if (station.phased() && actual.is(StationBlocks.BULKHEAD.get())
                && actual.getValue(BlockStateProperties.AXIS) == Direction.Axis.X) {
            for (var annex : station.annexes) {
                if (annex.design == null || !annex.design.wide() || !CabinYard.STARTER.contains(annex.parent())) continue;
                var role = CabinDesign.starterAdapter(annex.parent()).get(cell.local());
                if (role != null && actual.getValue(StationBulkhead.FRAME) == CabinDesign.frameIndex(role)) return true;
            }
        }
        if (StationSkin.matches(actual, cell.state().getBlock())) return true;
        var local = cell.local();
        int x = local.getX(), y = local.getY(), z = local.getZ();
        var layout = station.layout();
        var block = actual.getBlock();
        if (z >= 0 && z < layout.serviceLength && x >= coreMin(layout) && x <= coreMax(layout)
                && y >= coreMin(layout) && y <= coreMax(layout) && StationMachines.serviceCell(symbol(x, y, z, layout), y, z)) {
            int tier = GTValues.HV;
            return actual.is(StationBlocks.CASING.get()) || INPUT.matches(block, tier) || OUTPUT.matches(block, tier)
                    || FLUID_IN.matches(block, tier) || POWER_IN.matches(block, tier);
        }
        if (!layout.stacked()) return false;
        if (!actual.is(StationBlocks.CASING.get()) && !INPUT.matches(block, GTValues.HV) && !OUTPUT.matches(block, GTValues.HV)
                && !FLUID_IN.matches(block, GTValues.HV) && !POWER_IN.matches(block, GTValues.HV)) return false;
        for (var module : StationModule.values()) {
            var moduleCell = module.toLocal(BlockPos.ZERO, local, layout);
            int col = moduleCell.getX(), height = moduleCell.getY(), depth = moduleCell.getZ();
            if (col < module.min(layout) || col > module.max(layout) || height < module.min(layout)
                    || height > module.max(layout) || depth < module.startDepth(layout) || depth >= module.length(layout)) continue;
            if (StationModules.serviceCell(module, module.symbol(col, height, depth, layout), height, depth)) {
                return actual.is(StationBlocks.CASING.get()) || StationModules.accepts(module, block);
            }
        }
        return false;
    }

    static List<Cell> repairCells(StationData.Station station) {
        boolean adapter = station.annexes.stream().anyMatch(annex ->
                annex.design != null && CabinPlatform.wideStarter(annex));
        if (!station.lunarCollar && !adapter) return cells(station);
        var merged = new LinkedHashMap<BlockPos,BlockState>();
        for (var cell : cells(station)) merged.put(cell.local(),cell.state());
        if (station.lunarCollar) merged.putAll(StationLunarPort.maintenanceCells());
        if (adapter) for (var annex : station.annexes) {
            if (annex.design == null || !CabinPlatform.wideStarter(annex)) continue;
            var parent = annex.parent();
            CabinDesign.starterAdapter(parent).forEach((local,role) ->
                    merged.put(local,CabinPlatform.state(role,parent.outward())));
        }
        return merged.entrySet().stream().map(entry -> new Cell(entry.getKey(),entry.getValue())).toList();
    }

    // These are the finite, shared blueprint lists. Cache one probe per actual
    // chunk, not a station reference. A cargo ticket may cover only half a hull.
    private static final java.util.Map<List<Cell>,java.util.Map<Integer,List<BlockPos>>> INSPECTION =
            new java.util.IdentityHashMap<>();

    static boolean readyForInspection(ServerLevel level,StationData.Station station) {
        var origin=station.anchor();
        int alignment=(origin.getX()&15)<<4 | (origin.getZ()&15);
        var layout=cells(station);
        var probes=INSPECTION.computeIfAbsent(layout,k->new java.util.HashMap<>())
                .computeIfAbsent(alignment,k->{
                    var chunks=new java.util.HashMap<Long,BlockPos>();
                    for (var cell:layout) {
                        var pos=origin.offset(cell.local());
                        chunks.putIfAbsent(net.minecraft.world.level.ChunkPos.asLong(pos),cell.local());
                    }
                    return List.copyOf(chunks.values());
                });
        for (var offset:probes) if (!level.hasChunkAt(origin.offset(offset))) return false;
        return !station.lunarCollar || StationLunarPort.loaded(level,station);
    }

    static boolean structureIntact(ServerLevel level,StationData.Station station){
        if (station.lunarCollar && !StationLunarPort.intact(level,station)) return false;
        for(Cell c:cells(station)){
            BlockPos p=station.anchor().offset(c.local());
            if(!level.hasChunkAt(p))return false;
            var placed=level.getBlockState(p);
            if (station.openPassages && placed.isAir() && c.state().is(StationBlocks.BULKHEAD.get())
                    && c.state().getValue(BlockStateProperties.AXIS).isVertical()) {
                var gate = StationTopology.gate(station, p);
                if (gate != null && gate.connected() && gate.module() == null && gate.panels().size() == 2
                        && gate.panels().stream().allMatch(panel -> station.hasDeck(StationTopology.deck(station.layout(), panel)))) continue;
            }
            if(!matchesCell(station,c,placed)){
                if(c.local().getZ()>=0||c.local().getY()!=0||!StationSkin.deck(c.state())
                        ||!cn.minerealms.ImmersiveAstra.station.airlock.PressureSeal.seals(level,p,net.minecraft.core.Direction.UP))return false;
            }
            if (c.state().is(StationBlocks.BULKHEAD.get())
                    && placed.getValue(BlockStateProperties.AXIS) != c.state().getValue(BlockStateProperties.AXIS)) return false;
        }
        if (!station.cylindrical()) {
            for(int x=1;x<4;x++)for(int y=1;y<4;y++)for(int z=1;z<6;z++){
                var state = level.getBlockState(station.anchor().offset(x,y,z));
                if (!state.isAir() && !cn.minerealms.ImmersiveAstra.station.lighting.StationLighting.isMountedLight(state)) return false;
            }
        }
        return true;
    }
}
