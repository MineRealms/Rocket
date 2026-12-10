package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexRegistration;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.lowdragmc.lowdraglib.gui.texture.ProgressTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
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
        cn.minerealms.ImmersiveAstra.station.gt.StationModuleRecipes.init();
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
            var id = ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, module.id);
            var type = new GTRecipeType(id, GTRecipeTypes.MULTIBLOCK).setMaxIOSize(5, 1, module == StationModule.MATERIALS ? 1 : 0, 0)
                    .setProgressBar(GuiTextures.PROGRESS_BAR_ARROW, ProgressTexture.FillDirection.LEFT_TO_RIGHT)
                    .setEUIO(IO.IN);
            GTRegistries.register(BuiltInRegistries.RECIPE_TYPE, id, type);
            GTRegistries.register(BuiltInRegistries.RECIPE_SERIALIZER, id, new GTRecipeSerializer());
            event.register(id, type);
            RECIPES.put(module, type);
        }
    }

    private static void registerMachines(GTCEuAPI.RegisterEvent<ResourceLocation, MachineDefinition> event) {
        for (var module : StationModule.values()) {
            var builder = LaunchComplexRegistration.REGISTRATE.multiblock(module.id,
                            holder -> module.isProcessor() ? new StationIndustrialBay(holder, module)
                                    : new StationServiceModule(holder, module))
                    .langValue(module.name).tier(module.tier)
                    .rotationState(RotationState.NON_Y_AXIS).allowFlip(false).allowExtendedFacing(false)
                    .pattern(definition -> {
                        var pattern = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
                        for (int depth = 0; depth < 5; depth++) {
                            String[] rows = new String[5];
                            for (int y = 0; y < 5; y++) {
                                var row = new StringBuilder(5);
                                for (int column = 0; column < 5; column++) row.append(module.symbol(column, y, depth));
                                rows[y] = row.toString();
                            }
                            pattern.aisle(rows);
                        }
                        return pattern.where('S', controller(blocks(definition.getBlock())))
                                .where('C', blocks(StationBlocks.CASING.get())).where('F', blocks(StationBlocks.FLOOR.get()))
                                .where('W', blocks(StationBlocks.WINDOW.get())).where('D', blocks(Blocks.IRON_DOOR))
                                .where('E', blocks(part(module, 'E'))).where('I', blocks(part(module, 'I')))
                                .where('O', blocks(part(module, 'O'))).where('L', blocks(part(module, 'L')))
                                .where(' ', any()).build();
                    }).workableCasingModel(CASING, OVERLAY);
            if (module.isProcessor()) builder.recipeType(recipes(module));
            MACHINES.put(module, builder.register());
        }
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
        var pos = module.position(station.anchor());
        if (!level.hasChunkAt(pos)) return null;
        var found = MetaMachine.getMachine(level, pos);
        return type.isInstance(found) && found.getDefinition() == machine(module) ? type.cast(found) : null;
    }

    static boolean coreReady(ServerLevel level, StationData.Station station) {
        return station != null && station.status == StationData.Status.READY && level.hasChunkAt(station.core())
                && MetaMachine.getMachine(level, station.core()) instanceof StationMachine core && core.isFormed();
    }

    static boolean sealed(ServerLevel level, BlockPos anchor, StationModule module) {
        for (int y = 1; y <= 2; y++) {
            var pos = module.cell(anchor, 3, y, 0);
            if (!level.hasChunkAt(pos)) return false;
            var door = level.getBlockState(pos);
            if (!door.is(Blocks.IRON_DOOR) || door.getValue(DoorBlock.OPEN)
                    || door.getValue(DoorBlock.FACING).getAxis() != module.facing().getAxis()
                    || door.getValue(DoorBlock.HALF) != (y == 1 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER)) return false;
        }
        return true;
    }

    static boolean hasLinks(ServerLevel level, BlockPos anchor, StationModule module) {
        for (var offset : module.links) {
            var pos = anchor.offset(offset);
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

    public static boolean canRunNativeMultiblock(ServerLevel level, BlockPos pos) {
        var station = station(level, pos);
        return station == null || station.travel == StationData.Travel.IDLE
                && upgraded(level, station, StationModule.EV_WORKSHOP, false)
                && processorConnected(level, station, StationModule.ASSEMBLY, false);
    }

    public static boolean isWorkshopPressurized(ServerLevel level, StationData.Station station, BlockPos point) {
        var relative = point.subtract(station.anchor());
        if (relative.getX() < 1 || relative.getX() > 3 || relative.getY() < 1 || relative.getY() > 3
                || relative.getZ() < -13 || relative.getZ() > -11) return false;
        var workshop = at(level, station, StationModule.EV_WORKSHOP, StationServiceModule.class);
        if (workshop == null) workshop = at(level, station, StationModule.HV_WORKSHOP, StationServiceModule.class);
        return workshop != null && workshop.available(false);
    }
}
