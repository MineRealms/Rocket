package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.launch.gt.ServiceHatches;
import static cn.minerealms.ImmersiveAstra.launch.gt.ServiceHatches.Role.*;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexRegistration;
import cn.minerealms.ImmersiveAstra.station.gt.StationModuleRecipes;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.lowdragmc.lowdraglib.gui.texture.ProgressTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.eventbus.api.IEventBus;

import java.util.EnumMap;
import java.util.Map;

import static com.gregtechceu.gtceu.api.pattern.Predicates.*;

public final class StationModules {
    private static final Map<StationModule, MultiblockMachineDefinition> MACHINES = new EnumMap<>(StationModule.class);
    private static final Map<StationModule, GTRecipeType> RECIPES = new EnumMap<>(StationModule.class);
    private static final ResourceLocation CASING = ResourceLocation.parse("gtceu:block/casings/solid/machine_casing_solid_steel");
    private static final ResourceLocation OVERLAY = ResourceLocation.parse("gtceu:block/multiblock/assembly_line");

    private StationModules() {}

    static void init(IEventBus bus) {
        StationModuleRecipes.init();
        bus.addGenericListener(GTRecipeType.class, StationModules::registerTypes);
        bus.addGenericListener(MachineDefinition.class, StationModules::registerMachines);
        if (Boolean.getBoolean("astra.station.fixture")) {
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(StationModuleVerification::commands);
        }
    }

    public static MultiblockMachineDefinition machine(StationModule module) { return MACHINES.get(module); }
    public static GTRecipeType recipes(StationModule module) { return RECIPES.get(module); }

    private static void registerTypes(GTCEuAPI.RegisterEvent<ResourceLocation, GTRecipeType> event) {
        for (var module : StationModule.values()) {
            if (!module.isProcessor()) continue;
            var id = ResourceLocation.fromNamespaceAndPath(IA.MODID, module.id);
            var type = new GTRecipeType(id, GTRecipeTypes.MULTIBLOCK).setMaxIOSize(5, 1, module == StationModule.MATERIALS ? 1 : 0, 0)
                    .setProgressBar(GuiTextures.PROGRESS_BAR_ARROW, ProgressTexture.FillDirection.LEFT_TO_RIGHT)
                    .setEUIO(IO.IN);
            if (module == StationModule.ASSEMBLY) {
                type.addDataInfo(data -> data.getBoolean(StationModuleRecipes.REQUIRES_GRAVITY)
                        ? Component.translatable("immersiveastra.station.module.requires_gravity").getString() : "");
            }
            GTRegistries.register(BuiltInRegistries.RECIPE_TYPE, id, type);
            GTRegistries.register(BuiltInRegistries.RECIPE_SERIALIZER, id, new GTRecipeSerializer());
            event.register(id, type);
            RECIPES.put(module, type);
        }
    }

    private static void registerMachines(GTCEuAPI.RegisterEvent<ResourceLocation, MachineDefinition> event) {
        StationCustodyParts.register();
        for (var module : StationModule.values()) {
            var builder = LaunchComplexRegistration.REGISTRATE.multiblock(module.id,
                            holder -> module.isProcessor() ? new StationIndustrialBay(holder, module)
                                    : new StationServiceModule(holder, module))
                    .langValue(module.name).tier(module.tier)
                    .rotationState(RotationState.NON_Y_AXIS).allowFlip(false).allowExtendedFacing(false)
                    .pattern(definition -> pattern(module, definition, StationLayout.PHASED))
                    .workableCasingModel(CASING, OVERLAY);
            if (module.isProcessor()) builder.recipeType(recipes(module));
            MACHINES.put(module, builder.register());
        }
    }

    static boolean serviceCell(StationModule module, char symbol, int y, int depth) {
        return "EIOL".indexOf(symbol) >= 0 || symbol == 'C' && depth == 0 && (y == 1 || y == 2) && !module.workshop();
    }

    static boolean accepts(StationModule module, Block block) {
        return !module.workshop() && POWER_IN.matches(block, module.tier) || module.isProcessor()
                && (INPUT.matches(block, module.tier) || OUTPUT.matches(block, module.tier)
                || StationCustodyParts.accepts(module, block))
                || module == StationModule.MATERIALS && FLUID_IN.matches(block, module.tier);
    }

    static BlockPattern pattern(StationModule module, MultiblockMachineDefinition definition, StationLayout layout) {
        var pattern = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
        int min = module.min(layout);
        int max = module.max(layout);
        for (int depth = module.startDepth(layout); depth < module.length(layout); depth++) {
            String[] rows = new String[max - min + 1];
            for (int y = min; y <= max; y++) {
                var row = new StringBuilder(rows.length);
                for (int column = min; column <= max; column++) {
                    char symbol = module.symbol(column, y, depth, layout);
                    if (serviceCell(module, symbol, y, depth))
                        symbol = 'T';
                    row.append(symbol);
                }
                rows[y - min] = row.toString();
            }
            pattern.aisle(rows);
        }
        var roles = new java.util.ArrayList<ServiceHatches.Role>();
        if (!module.workshop()) roles.add(POWER_IN);
        if (module.isProcessor()) {
            roles.add(INPUT);
            roles.add(OUTPUT);
        }
        if (module == StationModule.MATERIALS) roles.add(FLUID_IN);
        return pattern.where('S', controller(blocks(definition.getBlock())))
                .where('C', blocks(StationBlocks.CASING.get())).where('F', blocks(StationBlocks.FLOOR.get()))
                .where('W', blocks(StationBlocks.WINDOW.get())).where('D', blocks(StationBlocks.BULKHEAD.get()))
                .where('R', blocks(GTBlocks.CASING_STEEL_SOLID.get()))
                .where('P', blocks(StationBlocks.BULKHEAD.get()))
                .where('G', blocks(StationEquipment.FIELD_PANEL.get()))
                .where('T', ServiceHatches.ports(StationBlocks.CASING.get(), module.tier, StationCustodyParts.alternatives(module),
                        roles.toArray(ServiceHatches.Role[]::new)))
                .where('A', any()).where(' ', any()).build();
    }

    static Block part(StationModule module, char symbol) {
        return switch (symbol) {
            case 'E' -> GTMachines.ENERGY_INPUT_HATCH[module.tier].getBlock();
            case 'I' -> GTMachines.ITEM_IMPORT_BUS[module.tier].getBlock();
            case 'O' -> GTMachines.ITEM_EXPORT_BUS[module.tier].getBlock();
            case 'L' -> GTMachines.FLUID_IMPORT_HATCH[module.tier].getBlock();
            default -> throw new IllegalArgumentException("Unknown station hatch " + symbol);
        };
    }

    static StationData.Station station(ServerLevel level, BlockPos pos) {
        if (!StationVisibility.isStationHost(level)) return null;
        var station = StationData.get(level.getServer()).at(pos.getX(), pos.getZ());
        return station == null || station.isElevator() ? null : station;
    }

    static <T extends MetaMachine> T at(ServerLevel level, StationData.Station station, StationModule module, Class<T> type) {
        if (!module.supported(station.layout()) || !station.hasDeck(module.requiredDeck())) return null;
        var pos = module.position(station.anchor(), station.layout());
        if (!level.hasChunkAt(pos)) return null;
        var found = MetaMachine.getMachine(level, pos);
        return type.isInstance(found) && found.getDefinition() == machine(module) ? type.cast(found) : null;
    }

    static boolean coreReady(ServerLevel level, StationData.Station station) {
        return station != null && station.status == StationData.Status.READY && level.hasChunkAt(station.core())
                && MetaMachine.getMachine(level, station.core()) instanceof StationMachine core && core.isFormed();
    }

    static boolean formedAtPort(ServerLevel level, StationData.Station station, StationModule module) {
        if (!module.supported(station.layout()) || !station.hasDeck(module.requiredDeck())) return false;
        var pos = module.position(station.anchor(), station.layout());
        if (!level.hasChunkAt(pos)) return false;
        var found = MetaMachine.getMachine(level, pos);
        if (!(found instanceof com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine controller)
                || !controller.isFormed() || controller.getFrontFacing() != module.facing(station.layout())) return false;
        return found.getDefinition() == machine(module)
                || module == StationModule.HV_WORKSHOP && found.getDefinition() == machine(StationModule.EV_WORKSHOP);
    }

    static boolean sealed(ServerLevel level, StationData.Station station, StationModule module) {
        for (int y = 1; y <= 2; y++) {
            var pos = module.cell(station.anchor(), 3, y, 0, station.layout());
            if (!level.hasChunkAt(pos)) return false;
            var door = level.getBlockState(pos);
            if (station.stacked()) {
                if (!StationBulkhead.seals(door, module.facing(station.layout()).getAxis())) return false;
                var layout = station.layout();
                if (module.rearHatch(layout)) {
                    var aft = module.cell(station.anchor(), 3, y, module.length(layout) - 1, layout);
                    if (!level.hasChunkAt(aft) || !StationBulkhead.seals(level.getBlockState(aft), module.facing(layout).getAxis())) return false;
                }
                continue;
            }
            if (!StationBulkhead.seals(door, module.facing(station.layout()).getAxis())) return false;
        }
        return true;
    }

    static boolean hasLinks(ServerLevel level, StationData.Station station, StationModule module) {
        if (station.stacked()) {
            var port = StationTopology.port(station.layout(), module);
            for (var local : port.panels()) {
                var nodePanel = station.anchor().offset(local);
                var capsulePanel = nodePanel.relative(port.outward(), station.layout().moduleOffset);
                for (var panel : new BlockPos[]{nodePanel, capsulePanel}) {
                    if (!level.hasChunkAt(panel)) return false;
                    var state = level.getBlockState(panel);
                    if (!state.is(StationBlocks.BULKHEAD.get()) || state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS) != port.outward().getAxis()) return false;
                }
            }
            return true;
        }
        for (var offset : module.links(station.cylindrical())) {
            var pos = station.anchor().offset(offset);
            if (!level.hasChunkAt(pos) || !level.getBlockState(pos).is(StationBlocks.FLOOR.get())) return false;
        }
        return true;
    }

    static boolean upgraded(ServerLevel level, StationData.Station station, StationModule module, boolean fresh) {
        var service = at(level, station, module, StationServiceModule.class);
        return service != null && service.connected(fresh);
    }

    static boolean processorConnected(ServerLevel level, StationData.Station station, StationModule module, boolean fresh) {
        var bay = at(level, station, module, StationIndustrialBay.class);
        return bay != null && bay.connectionIssue(fresh) == null;
    }

    public static boolean permitsRespawnBinding(ServerLevel level, BlockPos pos, java.util.UUID player) {
        var station = station(level, pos);
        return station != null && station.status == StationData.Status.READY && station.accessible(player)
                && upgraded(level, station, StationModule.EV_WORKSHOP, true);
    }

    public static boolean prepareRespawnStation(ServerLevel level, BlockPos pos) {
        var station = station(level, pos);
        if (station == null || station.status != StationData.Status.READY
                || !StationModule.EV_WORKSHOP.supported(station.layout())
                || !station.hasDeck(StationModule.EV_WORKSHOP.requiredDeck())) return false;
        BlockPos workshop = StationModule.EV_WORKSHOP.position(station.anchor(), station.layout());
        if (!level.getBlockState(workshop).is(machine(StationModule.EV_WORKSHOP).getBlock())) return false;
        // A stationary station unloads when nobody is aboard. Pressure checks need its actual hull.
        var unloaded = StationService.stationChunks(station).filter(chunk -> !level.hasChunk(chunk.x, chunk.z)).toList();
        if (!unloaded.isEmpty()) {
            unloaded.forEach(chunk -> level.getChunk(chunk.x, chunk.z));
            cn.minerealms.ImmersiveAstra.station.airlock.StationPressure.invalidate(level, station);
        }
        return true;
    }

    public static boolean canRunNativeMultiblock(ServerLevel level, BlockPos pos) {
        var station = station(level, pos);
        return station == null || station.travel == StationData.Travel.IDLE
                && upgraded(level, station, StationModule.EV_WORKSHOP, false)
                && processorConnected(level, station, StationModule.ASSEMBLY, false);
    }

    static String installedStage(ServerLevel level, StationData.Station station) {
        if (!upgraded(level, station, StationModule.EV_WORKSHOP, false)) return "hv";
        if (!processorConnected(level, station, StationModule.ASSEMBLY, false)) return "ev";
        if (!processorConnected(level, station, StationModule.MATERIALS, false)
                || !upgraded(level, station, StationModule.VACUUM, false)) return "iv";
        if (!processorConnected(level, station, StationModule.PRECISION, false)
                || !upgraded(level, station, StationModule.CLEANROOM, false)
                || !upgraded(level, station, StationModule.GRAVITY, false)) return "luv";
        return "zpm";
    }

    public static boolean isWorkshopPressurized(ServerLevel level, StationData.Station station, BlockPos point) {
        if (station.stacked()) return false; // Connected-room pressure is evaluated by StationPressure.
        if (station.cylindrical()) {
            if (!StationModule.HV_WORKSHOP.containsInterior(station.anchor(), point)) return false;
        } else {
            var relative = point.subtract(station.anchor());
            if (relative.getX() < 1 || relative.getX() > 3 || relative.getY() < 1 || relative.getY() > 3
                    || relative.getZ() < -13 || relative.getZ() > -11) return false;
        }
        var workshop = at(level, station, StationModule.EV_WORKSHOP, StationServiceModule.class);
        if (workshop == null) workshop = at(level, station, StationModule.HV_WORKSHOP, StationServiceModule.class);
        return workshop != null && workshop.available(false);
    }
}
