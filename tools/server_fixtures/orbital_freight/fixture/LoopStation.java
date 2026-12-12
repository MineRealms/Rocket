package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.freight.LoopFacility;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import static cn.minerealms.ImmersiveAstra.station.StationModule.*;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;

public final class LoopStation {
    public record Installation(BlockPos receive, BlockPos send, BlockPos input, BlockPos output, BlockPos controller) {}

    public static void loadChunks(ServerLevel level, StationData.Station station) {
        StationService.stationChunks(station).forEach(chunk -> level.getChunk(chunk.x, chunk.z));
    }

    public static Installation build(ServerLevel level, StationData.Station station) throws Exception {
        loadChunks(level, station);
        StationService.keep(level.getServer(), station, true);
        var anchor = station.anchor();
        for (var cell : StationTemplate.cells(station)) {
            level.setBlock(anchor.offset(cell.local()), cell.state(), 2);
        }
        var core = (StationMachine) MetaMachine.getMachine(level, station.core());
        LoopFacility.facing(core,Direction.NORTH);
        form(core);
        station.cursor = StationTemplate.cells(station).size();
        station.energy = 2_000_000;
        station.oxygen = station.absorber = 8000;
        station.status = StationData.Status.READY;
        station.commissioned = true;
        buildModule(level, station, HV_WORKSHOP);
        buildModule(level, station, EV_WORKSHOP);
        buildModule(level, station, ASSEMBLY);
        check(StationModules.upgraded(level, station, EV_WORKSHOP, true), "EV workshop connected");
        check(StationModules.canRunNativeMultiblock(level, anchor), "IV assembly bay connected");
        check(StationTemplate.matches(level, station), "station starter template matches");
        var layout = station.layout();
        Direction front = ASSEMBLY.facing(layout);
        var input = ASSEMBLY.cell(anchor, 1, 1, 0, layout);
        var output = ASSEMBLY.cell(anchor, 4, 1, 0, layout);
        var energy = ASSEMBLY.cell(anchor, 0, 1, 0, layout);
        var hopper = input.relative(front);
        var send = output.relative(front.getOpposite());
        check(ASSEMBLY.symbol(1, 1, -1, layout) == ' ' && ASSEMBLY.symbol(4, 1, 1, layout) == 'A', "conveyor positions available");
        LoopFacility.hopper(level, hopper, front.getOpposite());
        ((ItemBusPartMachine)MetaMachine.getMachine(level, output)).setFrontFacing(front.getOpposite());
        LoopFacility.energy(level, energy.relative(front), front.getOpposite(), GTValues.IV, 1);
        level.setBlockAndUpdate(anchor.offset(-1, 1, 9), StationEquipment.POWER_COUPLER.get().defaultBlockState());
        level.setBlockAndUpdate(anchor.offset(5, 1, 9), StationEquipment.POWER_COUPLER.get().defaultBlockState());
        level.setBlockAndUpdate(anchor.offset(8, 2, 9), StationEquipment.RADIATOR.get().defaultBlockState());
        level.setBlockAndUpdate(anchor.offset(9, 2, 9), StationEquipment.RADIATOR.get().defaultBlockState());
        StationUtilities.measure(level, station);
        StationData.get(level.getServer()).setDirty();
        return new Installation(hopper.above(), send, input, output, ASSEMBLY.position(anchor, layout));
    }

    public static void secure(ServerLevel level, Installation station, java.util.UUID owner) {
        var bay = (MultiblockControllerMachine) MetaMachine.getMachine(level, station.controller());
        if (bay.isFormed()) bay.onStructureInvalid();
        var options = StationCustodyParts.alternatives(ASSEMBLY);
        level.setBlockAndUpdate(station.input(), options.get(cn.minerealms.ImmersiveAstra.launch.gt.ServiceHatches.Role.INPUT)
                .get(0).defaultBlockState());
        level.setBlockAndUpdate(station.output(), options.get(cn.minerealms.ImmersiveAstra.launch.gt.ServiceHatches.Role.OUTPUT)
                .get(0).defaultBlockState());
        for (var pos : java.util.List.of(station.input(), station.output())) {
            ((StationCustodyHatch) MetaMachine.getMachine(level, pos)).setOwnerUUID(owner);
        }
        form(bay);
        check(bay.getParts().stream().filter(StationCustodyHatch.class::isInstance).count() == 2,
                "IV bay recognized both protected warehouse parts");
    }

    public static void swapOutput(ServerLevel level, Installation station, java.util.UUID owner, boolean protect) {
        var bay = (MultiblockControllerMachine) MetaMachine.getMachine(level, station.controller());
        if (bay.isFormed()) bay.onStructureInvalid();
        var output = protect ? StationCustodyParts.alternatives(ASSEMBLY)
                .get(cn.minerealms.ImmersiveAstra.launch.gt.ServiceHatches.Role.OUTPUT).get(0)
                : StationModules.part(ASSEMBLY, 'O');
        level.setBlockAndUpdate(station.output(), output.defaultBlockState());
        if (protect) ((StationCustodyHatch) MetaMachine.getMachine(level, station.output())).setOwnerUUID(owner);
        form(bay);
    }

    public static Installation existing(StationData.Station station) {
        var layout = station.layout();
        var anchor = station.anchor();
        Direction front = ASSEMBLY.facing(layout);
        var input = ASSEMBLY.cell(anchor, 1, 1, 0, layout);
        var output = ASSEMBLY.cell(anchor, 4, 1, 0, layout);
        return new Installation(input.relative(front).above(),output.relative(front.getOpposite()),input,output,
                ASSEMBLY.position(anchor,layout));
    }

    public static void inputs(ServerLevel level, Installation station, int batches) {
        var bus = (ItemBusPartMachine)MetaMachine.getMachine(level, station.input());
        check(bus.getInventory().insertItemInternal(0, ChemicalHelper.get(plate, GTMaterials.Copper, 4 * batches), false).isEmpty(), "copper stocked");
        check(bus.getInventory().insertItemInternal(1, ChemicalHelper.get(plate, GTMaterials.Aluminium, 4 * batches), false).isEmpty(), "aluminium stocked");
    }

    public static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
    private static void buildModule(ServerLevel level, StationData.Station station, StationModule module) {
        var layout = station.layout();
        for (int depth = module.startDepth(layout); depth < module.length(layout); depth++) {
            for (int y = module.min(layout); y <= module.max(layout); y++) {
                for (int column = module.min(layout); column <= module.max(layout); column++) {
                    placeModuleCell(level, station, module, depth, y, column);
                }
            }
        }
        form((MultiblockControllerMachine)MetaMachine.getMachine(level, module.position(station.anchor(), layout)));
    }

    private static void placeModuleCell(ServerLevel level, StationData.Station station, StationModule module, int depth, int y, int column) {
        var layout = station.layout();
        char cell = module.symbol(column, y, depth, layout);
        if (cell == ' ' || cell == 'A') return;
        var state = switch (cell) {
            case 'S' -> StationModules.machine(module).getBlock().defaultBlockState();
            case 'C' -> StationBlocks.CASING.get().defaultBlockState();
            case 'F' -> StationBlocks.FLOOR.get().defaultBlockState();
            case 'R' -> GTBlocks.CASING_STEEL_SOLID.get().defaultBlockState();
            case 'P' -> StationBulkhead.panel(module.facing(layout).getAxis());
            case 'W' -> StationBlocks.WINDOW.get().defaultBlockState();
            case 'G' -> StationEquipment.FIELD_PANEL.get().defaultBlockState();
            case 'D' -> Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, module.facing())
                    .setValue(DoorBlock.HALF, y == 1 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER);
            case 'E', 'I', 'O', 'L' -> StationModules.part(module, cell).defaultBlockState();
            default -> throw new IllegalArgumentException("Unexpected station module cell " + cell);
        };
        var pos = module.cell(station.anchor(), column, y, depth, layout);
        level.setBlock(pos, state, 2);
        var machine = MetaMachine.getMachine(level, pos);
        if (machine != null) LoopFacility.facing(machine,module.facing(layout));
        if (machine instanceof EnergyHatchPartMachine hatch) hatch.energyContainer.addEnergy(hatch.energyContainer.getEnergyCapacity());
    }

    private static void form(MultiblockControllerMachine controller) {
        check(controller != null && controller.checkPatternWithLock(), "pattern did not match");
        if (!controller.isFormed() || controller.getParts().isEmpty()) controller.onStructureFormed();
        check(controller.isFormed(), "controller not formed");
    }

}
