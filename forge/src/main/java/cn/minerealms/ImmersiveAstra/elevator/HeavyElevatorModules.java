package cn.minerealms.ImmersiveAstra.elevator;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes;
import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexRegistration;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.lowdragmc.lowdraglib.gui.texture.ProgressTexture;
import com.tterrag.registrate.util.entry.ItemEntry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.foil;
import static com.gregtechceu.gtceu.api.pattern.Predicates.*;

/** Ground traction wells and the two elevator families' independent production bays. */
public final class HeavyElevatorModules {
    public static final String LOAD_RING_RESEARCH = "immersiveastra/warp/substrate";
    private static final int WELL_WIDTH = 31;
    private static final int WELL_DEPTH = 31;
    private static final int WELL_HEIGHT = 20;
    private static final int UHV = GTValues.UHV;
    private static final int UHV_EUT = GTValues.VA[UHV];
    private static final int UV = GTValues.UV;
    private static final int UV_EUT = GTValues.VA[UV];
    private static final String[] STAGES = {"I", "II", "III", "IV"};
    private static final ResourceLocation CASING_MODEL = ResourceLocation.parse("gtceu:block/casings/solid/machine_casing_robust_tungstensteel");
    private static final ResourceLocation OVERLAY_MODEL = ResourceLocation.parse("gtceu:block/multiblock/assembly_line");

    enum Bay {
        ASSEMBLY("heavy_elevator_orbital_assembler", "Heavy Elevator Orbital Assembly Bay", 17, 15, 13, 1, true),
        EXTRACTION("heavy_elevator_orbital_extractor", "Heavy Elevator Orbital Extraction Bay", 15, 17, 13, 2, true),
        MINING("heavy_elevator_orbital_miner", "Heavy Elevator Orbital Mining Bay", 19, 19, 15, 3, true),
        STANDARD_ASSEMBLY("elevator_orbital_assembler", "Orbital Assembly Bay", 13, 17, 7, 1, false),
        STANDARD_EXTRACTION("elevator_orbital_extractor", "Orbital Extraction Bay", 13, 17, 7, 2, false),
        STANDARD_MINING("elevator_orbital_miner", "Orbital Mining Bay", 13, 17, 7, 3, false);

        final String id;
        final String displayName;
        final int width;
        final int depth;
        final int height;
        final int kind;
        final boolean heavy;
        GTRecipeType recipes;
        MultiblockMachineDefinition definition;

        Bay(String id, String displayName, int width, int depth, int height, int kind, boolean heavy) {
            this.id = id;
            this.displayName = displayName;
            this.width = width;
            this.depth = depth;
            this.height = height;
            this.kind = kind;
            this.heavy = heavy;
        }

        boolean fluidOutput() { return kind == 2; }
    }

    private static final MultiblockMachineDefinition[] DRIVES = new MultiblockMachineDefinition[STAGES.length];
    private static ItemEntry<Item> railLaminate;

    private static MultiblockMachineDefinition warp;
    static Item cartridge(){return WarpParts.items.get("phase_cartridge").get();}
    private static com.gregtechceu.gtceu.api.pattern.BlockPattern warpPattern(MultiblockMachineDefinition definition){
        var pattern = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
        for(int z=0;z<32;z++) pattern.aisle(WarpLayout.slice(z));
        return pattern.where('S', controller(blocks(definition.getBlock())))
                .where('H',blocks(GTBlocks.HIGH_POWER_CASING.get()))
                .where('T',blocks(GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get()))
                .where('D',blocks(GTMachines.ENERGY_OUTPUT_HATCH[UV].getBlock()))
                .where('E',blocks(GTMachines.ENERGY_INPUT_HATCH[UV].getBlock()))
                .where('M',abilities(PartAbility.MAINTENANCE))
                .where('I',abilities(PartAbility.IMPORT_ITEMS))
                .where('W',blocks(WarpParts.blocks.get("warp_coil").get()))
                .where('C',blocks(WarpParts.blocks.get("warp_cooler").get()))
                .where('P',blocks(WarpParts.blocks.get("warp_pillar").get()))
                .where('N',blocks(WarpParts.blocks.get("warp_node").get()))
                .where(' ',any()).build();
    }

    static BlockPos warpCorner(WarpMachine m){
        var right=RelativeDirection.RIGHT.getRelativeFacing(m.getFrontFacing(),m.getUpwardsFacing(),false);
        var back=RelativeDirection.BACK.getRelativeFacing(m.getFrontFacing(),m.getUpwardsFacing(),false);
        var a=m.getPos().relative(right,-15);
        var b=a.relative(right,31).relative(back,31);
        return new BlockPos(Math.min(a.getX(),b.getX()),a.getY(),Math.min(a.getZ(),b.getZ()));
    }

    static boolean warpOrbit(net.minecraft.server.level.ServerLevel level,BlockPos base,java.util.UUID owner){
        if(!level.dimension().equals(cn.minerealms.ImmersiveAstra.station.StationService.host(level.getServer())))return false;
        var station=cn.minerealms.ImmersiveAstra.station.StationData.get(level.getServer()).at(base.getX(),base.getZ());
        return station!=null && station.status==cn.minerealms.ImmersiveAstra.station.StationData.Status.READY
                && station.orbiting(station.body) && (owner==null || station.canBuild(owner))
                && station.contains(base.getX(),base.getZ()) && station.contains(base.getX()+31,base.getZ()+31);
    }

    private HeavyElevatorModules() {}

    public static void init(IEventBus bus) {
        var warpBlocks = net.minecraftforge.registries.DeferredRegister.create(net.minecraft.core.registries.Registries.BLOCK,"immersiveastra");
        var warpItems = net.minecraftforge.registries.DeferredRegister.create(net.minecraft.core.registries.Registries.ITEM,"immersiveastra");
        WarpParts.register(warpBlocks::register,warpItems::register);
        warpBlocks.register(bus);
        warpItems.register(bus);
        railLaminate = LaunchComplexRegistration.REGISTRATE.item("heavy_elevator_rail_laminate", Item::new)
                .lang("Laminated Traction Rail").register();
        bus.addGenericListener(GTRecipeType.class, HeavyElevatorModules::registerRecipeTypes);
        bus.addGenericListener(MachineDefinition.class, HeavyElevatorModules::registerMachines);
    }

    private static void registerRecipeTypes(GTCEuAPI.RegisterEvent<ResourceLocation, GTRecipeType> event) {
        for (Bay bay : Bay.values()) {
            ResourceLocation id = id(bay.id);
            var type = new GTRecipeType(id, GTRecipeTypes.MULTIBLOCK)
                    .setMaxIOSize(bay == Bay.STANDARD_ASSEMBLY ? 11 : 5, bay.fluidOutput() ? 0 : 2, 2, bay.fluidOutput() ? 2 : 0)
                    .setProgressBar(GuiTextures.PROGRESS_BAR_ARROW, ProgressTexture.FillDirection.LEFT_TO_RIGHT)
                    .setEUIO(IO.IN);
            GTRegistries.register(BuiltInRegistries.RECIPE_TYPE, id, type);
            GTRegistries.register(BuiltInRegistries.RECIPE_SERIALIZER, id, new GTRecipeSerializer());
            event.register(id, type);
            bay.recipes = type;
        }
    }

    private static void registerMachines(GTCEuAPI.RegisterEvent<ResourceLocation, MachineDefinition> event) {
        warp = LaunchComplexRegistration.REGISTRATE.multiblock("warp_field_generator", WarpMachine::new)
                .langValue("Warp Field Generator").rotationState(RotationState.NON_Y_AXIS)
                .allowFlip(false).allowExtendedFacing(false).tier(UV)
                .pattern(HeavyElevatorModules::warpPattern)
                .workableCasingModel(CASING_MODEL, OVERLAY_MODEL).register();
        for (int index = 0; index < DRIVES.length; index++) {
            int stage = index + 1;
            DRIVES[index] = LaunchComplexRegistration.REGISTRATE.multiblock("heavy_elevator_drive_mk_" + stage,
                            holder -> new HeavyElevatorModuleMachine.Drive(holder, stage))
                    .langValue("Heavy Elevator Drive " + STAGES[index])
                    .rotationState(RotationState.NON_Y_AXIS).allowFlip(false).allowExtendedFacing(false).tier(UHV)
                    .pattern(definition -> drivePattern(definition, stage))
                    .workableCasingModel(CASING_MODEL, OVERLAY_MODEL).register();
        }
        for (Bay bay : Bay.values()) {
            bay.definition = LaunchComplexRegistration.REGISTRATE.multiblock(bay.id,
                            holder -> new HeavyElevatorModuleMachine(holder, bay))
                    .langValue(bay.displayName).recipeType(bay.recipes)
                    .rotationState(RotationState.NON_Y_AXIS).allowFlip(false).allowExtendedFacing(false)
                    .tier(bay.heavy ? UHV : UV)
                    .pattern(definition -> bayPattern(definition, bay))
                    .workableCasingModel(CASING_MODEL, OVERLAY_MODEL).register();
        }
    }

    private static com.gregtechceu.gtceu.api.pattern.BlockPattern drivePattern(
            MultiblockMachineDefinition definition, int stage) {
        var pattern = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
        for (int z = 0; z < WELL_DEPTH; z++) {
            String[] rows = new String[WELL_HEIGHT];
            for (int y = 0; y < WELL_HEIGHT; y++) {
                StringBuilder row = new StringBuilder(WELL_WIDTH);
                for (int x = 0; x < WELL_WIDTH; x++) row.append(driveCell(x, y, z));
                rows[y] = row.toString();
            }
            pattern.aisle(rows);
        }
        Block casing = block("gtca", "space_elevator_base_casing", GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get());
        Block brace = block("gtca", "space_elevator_internal_structure", GTBlocks.CASING_STEEL_SOLID.get());
        Block driver = block("gtca", "space_elevator_motor_mk_" + stage, fallbackDrive(stage));
        Block foundation = block("gtca", "ultra_high_strength_concrete_floor", GTBlocks.CASING_HSSE_STURDY.get());
        return pattern.where('S', controller(blocks(definition.getBlock())))
                .where('F', blocks(foundation)).where('C', blocks(casing)).where('B', blocks(brace)).where('M', blocks(driver))
                .where('P', blocks(casing).or(abilities(PartAbility.INPUT_ENERGY).setMinGlobalLimited(1)))
                .where(' ', any()).build();
    }

    private static char driveCell(int x, int y, int z) {
        int mid = WELL_WIDTH / 2;
        if (x == mid && y == 1 && z == 0) return 'S';
        boolean edgeX = x == 0 || x == WELL_WIDTH - 1;
        boolean edgeZ = z == 0 || z == WELL_DEPTH - 1;
        boolean perimeter = edgeX || edgeZ;
        if (y == 0 && (perimeter || x == 9 || x == 21 || z == mid)) return 'F';
        if (y <= 7 && (x == 9 || x == 21) && (z == 9 || z == 21) && y > 0) return 'M';
        if (perimeter && y > 0 && y <= 2) {
            if (z == 0 && Math.abs(x - mid) <= 2) return ' ';
            return y == 2 && !(edgeX && edgeZ) ? 'P' : 'C';
        }
        if (edgeX && edgeZ && y > 0) return 'B';
        if (y == WELL_HEIGHT - 1 && perimeter) return 'B';
        return ' ';
    }

    private static Block fallbackDrive(int tier) {
        return switch (tier) {
            case 1 -> GTBlocks.CASING_TUNGSTENSTEEL_GEARBOX.get();
            case 2 -> GTBlocks.CASING_TUNGSTENSTEEL_PIPE.get();
            case 3 -> GTBlocks.CASING_TUNGSTENSTEEL_TURBINE.get();
            case 4 -> GTBlocks.COIL_TRITANIUM.get();
            default -> throw new IllegalArgumentException("Unknown traction stage " + tier);
        };
    }

    private static com.gregtechceu.gtceu.api.pattern.BlockPattern bayPattern(
            MultiblockMachineDefinition definition, Bay bay) {
        var pattern = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
        for (int z = 0; z < bay.depth; z++) {
            String[] rows = new String[bay.height];
            for (int y = 0; y < bay.height; y++) {
                StringBuilder row = new StringBuilder(bay.width);
                for (int x = 0; x < bay.width; x++) row.append(bayCell(bay, x, y, z));
                rows[y] = row.toString();
            }
            pattern.aisle(rows);
        }
        Block casing = bay.heavy
                ? block("gtca", "space_elevator_base_casing", GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get())
                : GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get();
        Block shield = bay.heavy
                ? block("gtnn", "radiation_proof_machine_casing", GTBlocks.CASING_HSSE_STURDY.get())
                : GTBlocks.CASING_STEEL_SOLID.get();
        TraceabilityPredicate ports = blocks(casing)
                .or(abilities(PartAbility.INPUT_ENERGY).setMinGlobalLimited(1))
                .or(abilities(PartAbility.IMPORT_ITEMS).setMinGlobalLimited(1))
                .or(abilities(PartAbility.IMPORT_FLUIDS).setMinGlobalLimited(1))
                .or(abilities(bay.fluidOutput() ? PartAbility.EXPORT_FLUIDS : PartAbility.EXPORT_ITEMS).setMinGlobalLimited(1));
        return pattern.where('S', controller(blocks(definition.getBlock())))
                .where('C', blocks(casing)).where('B', blocks(shield)).where('P', ports)
                .where(' ', any()).build();
    }

    private static char bayCell(Bay bay, int x, int y, int z) {
        int mid = bay.width / 2;
        boolean side = x == 0 || x == bay.width - 1;
        boolean end = z == 0 || z == bay.depth - 1;
        if ((bay.heavy ? x == mid - 4 && y == 1 : x == mid - 3 && y == 2) && z == 0) return 'S';
        if (y == 0 || y == bay.height - 1) return 'C';
        if (z == 0 && y <= (bay.heavy ? 5 : 3) && Math.abs(x - mid) <= (bay.heavy ? 3 : 1)) return ' ';
        if (!(side || end)) return ' ';
        return y == 2 || y == 3 ? 'P' : 'B';
    }

    /** The controller cells immediately outside the standard Blender station's east, west and positive Z bays. */
    public static BlockPos standardIndustrialController(BlockPos stationAnchor, int kind) {
        return switch (kind) {
            case 1 -> stationAnchor.offset(13, 2, 3);
            case 2 -> stationAnchor.offset(-13, 2, -3);
            case 3 -> stationAnchor.offset(-3, 2, 9);
            default -> throw new IllegalArgumentException("Unknown orbital module type " + kind);
        };
    }

    static Direction standardIndustrialFacing(int kind) {
        return switch (kind) {
            case 1 -> Direction.WEST;
            case 2 -> Direction.EAST;
            case 3 -> Direction.NORTH;
            default -> throw new IllegalArgumentException("Unknown orbital module type " + kind);
        };
    }

    /** Returns 1 assembly, 2 extraction, 3 mining or 0 when this controller has no active bay. */
    public static int installedIndustrial(ServerLevel level, boolean heavy, BlockPos controller) {
        if (!level.hasChunkAt(controller)) return 0;
        if (MetaMachine.getMachine(level, controller) instanceof HeavyElevatorModuleMachine machine
                && machine.bay().heavy == heavy && machine.isFormed() && machine.attachedToActiveOrbit()) {
            return machine.bay().kind;
        }
        return 0;
    }

    public static BlockPos driveController(BlockPos wellBaseCenter) {
        return wellBaseCenter.offset(0, 1, -WELL_DEPTH / 2);
    }

    private static HeavyElevatorModuleMachine.Drive driveAt(ServerLevel level, BlockPos wellBaseCenter) {
        BlockPos controller = driveController(wellBaseCenter);
        if (!level.hasChunkAt(controller)) return null;
        if (MetaMachine.getMachine(level, controller) instanceof HeavyElevatorModuleMachine.Drive drive
                && drive.getFrontFacing() == Direction.NORTH) return drive;
        return null;
    }

    private static HeavyElevatorModuleMachine.Drive formedDrive(ServerLevel level, BlockPos wellBaseCenter) {
        var drive = driveAt(level, wellBaseCenter);
        return drive != null && drive.isFormed() ? drive : null;
    }

    static int prepareDrive(ServerLevel level, BlockPos wellBaseCenter) {
        var drive = driveAt(level, wellBaseCenter);
        if (drive == null) return 0;
        if (!drive.isFormed() || drive.getParts().isEmpty()) {
            // GT can restore the formed flag before rebuilding its transient Hatch list.
            if (!ElevatorFormation.tryForm(drive)) return 0;
        }
        return drive.getParts().isEmpty() ? 0 : drive.stage();
    }

    public static int driveTier(ServerLevel level, BlockPos wellBaseCenter) {
        var drive = formedDrive(level, wellBaseCenter);
        return drive == null ? 0 : drive.stage();
    }

    public static boolean driveWorking(ServerLevel level, BlockPos wellBaseCenter) {
        var drive = formedDrive(level, wellBaseCenter);
        return drive != null && drive.powered();
    }

    record DriveSnapshot(int tier, long energy) {}

    static DriveSnapshot driveSnapshot(ServerLevel level, BlockPos wellBaseCenter) {
        var drive = formedDrive(level, wellBaseCenter);
        if (drive == null) return new DriveSnapshot(0, 0);
        var lock = drive.getPatternLock();
        if (!lock.tryLock()) return new DriveSnapshot(0, 0);
        try {
            return new DriveSnapshot(drive.stage(), drive.energyStored());
        } finally {
            lock.unlock();
        }
    }

    static int fundJourney(ServerLevel level, BlockPos wellBaseCenter, long energy) {
        var drive = formedDrive(level, wellBaseCenter);
        if (drive == null || !level.getServer().isSameThread()) return 0;
        var lock = drive.getPatternLock();
        if (!lock.tryLock()) return 0;
        try {
            return drive.isFormed() && drive.draw(energy) ? drive.stage() : 0;
        } finally {
            lock.unlock();
        }
    }

    static long recoverJourneyEnergy(ServerLevel level, BlockPos wellBaseCenter, long energy) {
        var drive = formedDrive(level, wellBaseCenter);
        if (drive == null || !level.getServer().isSameThread()) return -1;
        var lock = drive.getPatternLock();
        if (!lock.tryLock()) return -1;
        try {
            return drive.isFormed() ? drive.recover(energy) : -1;
        } finally {
            lock.unlock();
        }
    }

    static boolean canDrawDriveEnergy(ServerLevel level, BlockPos wellBaseCenter, long energy) {
        return driveEnergy(level, wellBaseCenter, energy, false);
    }

    public static boolean drawDriveEnergy(ServerLevel level, BlockPos wellBaseCenter, long energy) {
        return driveEnergy(level, wellBaseCenter, energy, true);
    }

    private static boolean driveEnergy(ServerLevel level, BlockPos wellBaseCenter, long energy, boolean debit) {
        if (!level.getServer().isSameThread()) return false;
        var drive = formedDrive(level, wellBaseCenter);
        if (drive == null) return false;
        var lock = drive.getPatternLock();
        if (!lock.tryLock()) return false;
        try {
            return drive.isFormed() && (debit ? drive.draw(energy) : drive.canDraw(energy));
        } finally {
            lock.unlock();
        }
    }

    public static void addRecipes(Consumer<FinishedRecipe> provider) {
        addStandardRecipes(provider);
        addWarpRecipes(provider);
        // The same mod supports GTCEu profiles that stop at UV.
        if (!ElevatorTerminals.heavyRecipesEnabled() || DRIVES[0] == null) return;

        Item frame = registeredItem("gtnn", "component_assline_casing_uhv");
        if (frame != null) {
            assemblyLine("gtnn_traction_frame", 3200)
                    .inputItems(GTBlocks.CASING_HSSE_STURDY.asStack(8))
                    .inputItems(plate, GTMaterials.Neutronium, 8)
                    .inputItems(AstraIndustryRecipes.GUIDANCE_CARRIAGE.get())
                    .inputItems(CustomTags.UHV_CIRCUITS, 1)
                    .inputFluids(GTMaterials.Polybenzimidazole.getFluid(1152))
                    .inputFluids(GTMaterials.SolderingAlloy.getFluid(576))
                    .outputItems(new ItemStack(frame, 8)).save(provider);
        }

        var casing = ingredient("gtca", "space_elevator_base_casing", GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get(), 16);
        var shield = ingredient("gtnn", "radiation_proof_machine_casing", GTBlocks.CASING_HSSE_STURDY.get(), 16);
        var wafer = ingredient("gtca", "piko_wafer_ic", GTItems.NEUTRONIUM_WAFER.get(), 16);
        assemblyLine("rail_laminate", 4400).inputItems(plate, GTMaterials.Neutronium, 16)
                .inputItems(plate, GTMaterials.NaquadahAlloy, 32).inputItems(wafer.copy())
                .inputItems(shield.copy()).inputItems(CustomTags.UHV_CIRCUITS, 2)
                .inputItems(AstraIndustryRecipes.GUIDANCE_CARRIAGE.get(), 2)
                .inputFluids(GTMaterials.Polybenzimidazole.getFluid(2304))
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(1152))
                .outputItems(railLaminate.asStack(8)).save(provider);

        // GTM 7.5.3 registers UHV actuators with high-tier content enabled but
        // does not provide producers for them. Use UV banks with UHV controls.
        var driveParts = new ItemLike[]{GTItems.ELECTRIC_MOTOR_UV.get(), GTItems.ELECTRIC_PUMP_UV.get(),
                GTItems.ELECTRIC_PISTON_UV.get(), GTItems.FIELD_GENERATOR_UV.get()};
        for (int index = 0; index < DRIVES.length; index++) {
            int stage = index + 1;
            ItemStack rotor = ingredient("gtca", "space_elevator_motor_mk_" + stage, fallbackDrive(stage), 4 * stage);
            var recipe = assemblyLine("drive_mk_" + stage, 6400 + 1600 * index)
                    .inputItems(GTMachines.HULL[UHV].asStack(4))
                    .inputItems(new ItemStack(driveParts[index], 16))
                    .inputItems(casing.copy()).inputItems(shield.copy()).inputItems(rotor)
                    .inputItems(railLaminate.asStack(8 * stage)).inputItems(CustomTags.UHV_CIRCUITS, 4 * stage)
                    .inputFluids(GTMaterials.SolderingAlloy.getFluid(2304 * stage))
                    .inputFluids(GTMaterials.Lubricant.getFluid(8000 * stage))
                    .outputItems(DRIVES[index].asStack());
            if (index > 0) recipe.inputItems(DRIVES[index - 1].asStack());
            recipe.save(provider);
        }

        var bayParts = new ItemLike[]{GTItems.ROBOT_ARM_UV.get(), GTItems.FLUID_REGULATOR_UV.get(), GTItems.EMITTER_UV.get()};
        for (Bay bay : Bay.values()) {
            if (!bay.heavy) continue;
            assemblyLine(bay.id, 9600).inputItems(GTMachines.HULL[UHV].asStack(8))
                    .inputItems(new ItemStack(bayParts[bay.kind - 1], 32))
                    .inputItems(casing.copy()).inputItems(shield.copy()).inputItems(wafer.copy())
                    .inputItems(railLaminate.asStack(24)).inputItems(CustomTags.UHV_CIRCUITS, 16)
                    .inputFluids(GTMaterials.SolderingAlloy.getFluid(4608))
                    .inputFluids(GTMaterials.Polybenzimidazole.getFluid(4608))
                    .outputItems(bay.definition.asStack()).save(provider);
        }
        productionRecipes(provider);
    }

    private static void addWarpRecipes(Consumer<FinishedRecipe> provider) {
        if (warp == null || Bay.STANDARD_ASSEMBLY.recipes == null) return;
        var ground = GTRecipeTypes.ASSEMBLY_LINE_RECIPES;
        var space = Bay.STANDARD_ASSEMBLY.recipes;
        var pbi = GTMaterials.Polybenzimidazole;
        var solder = GTMaterials.SolderingAlloy;
        var panel = AstraIndustryRecipes.ORBITAL_THERMAL_PANEL.get();
        var carriage = AstraIndustryRecipes.GUIDANCE_CARRIAGE.get();
        ground.recipeBuilder(id("warp/substrate"))
                .inputItems(plate,GTMaterials.NaquadahAlloy,16).inputItems(plate,GTMaterials.TungstenSteel,16)
                .inputItems(foil,pbi,32).inputItems(CustomTags.ZPM_CIRCUITS,2).inputFluids(solder.getFluid(576))
                .scannerResearch(r -> r.researchStack(new ItemStack(AstraIndustryRecipes.ORBITAL_LOAD_RING.get()))
                        .researchId(LOAD_RING_RESEARCH).EUt(GTValues.VA[GTValues.LuV]).duration(1200))
                .outputItems(substrate(8)).EUt(GTValues.VA[GTValues.ZPM]).duration(1200).save(provider);
        ground.recipeBuilder(id("warp/shield"))
                .inputItems(plate,GTMaterials.Iridium,8).inputItems(plate,GTMaterials.TungstenSteel,8)
                .inputItems(foil,GTMaterials.Platinum,16).inputItems(GTItems.SENSOR_ZPM.get()).inputFluids(pbi.getFluid(576))
                .scannerResearch(r -> r.researchStack(new ItemStack(panel))
                        .researchId("immersiveastra/warp/shield").EUt(GTValues.VA[GTValues.LuV]).duration(1200))
                .outputItems(shield(4)).EUt(GTValues.VA[GTValues.ZPM]).duration(1600).save(provider);
        ground.recipeBuilder(id("warp/controller"))
                .inputItems(GTMachines.HULL[UV].asStack()).inputItems(CustomTags.UV_CIRCUITS,4)
                .inputItems(GTItems.SENSOR_UV.get(),2).inputItems(GTItems.EMITTER_UV.get(),2)
                .inputItems(GTBlocks.HIGH_POWER_CASING.asStack(4)).inputFluids(solder.getFluid(1152))
                .stationResearch(r -> r.researchStack(new ItemStack(carriage))
                        .researchId("immersiveastra/warp/controller").EUt(GTValues.VA[GTValues.ZPM]).CWUt(32))
                .outputItems(warp.asStack()).EUt(UV_EUT).duration(3600).save(provider);
        space.recipeBuilder(id("warp/coil"))
                .inputItems(substrate(4)).inputItems(shield(2)).inputItems(plate,GTMaterials.NaquadahAlloy,16)
                .inputItems(CustomTags.UV_CIRCUITS,1).inputItems(GTItems.ELECTRIC_MOTOR_UV.get(),2)
                .inputFluids(pbi.getFluid(576)).inputFluids(solder.getFluid(576))
                .outputItems(WarpParts.stack("warp_coil",4)).EUt(UV_EUT).duration(1200).save(provider);
        space.recipeBuilder(id("warp/pillar"))
                .inputItems(substrate(4)).inputItems(shield(2)).inputItems(plate,GTMaterials.Darmstadtium,8)
                .inputItems(GTItems.SENSOR_UV.get(),2).inputItems(GTItems.EMITTER_UV.get(),2)
                .inputFluids(pbi.getFluid(1152)).inputFluids(GTMaterials.Lubricant.getFluid(1000))
                .outputItems(WarpParts.stack("warp_pillar",4)).EUt(UV_EUT).duration(2400).save(provider);
        space.recipeBuilder(id("warp/cooler"))
                .inputItems(substrate(2)).inputItems(shield(2)).inputItems(plate,GTMaterials.Iridium,8)
                .inputItems(GTItems.ELECTRIC_PUMP_UV.get(),2).inputItems(panel,4)
                .inputFluids(pbi.getFluid(576)).inputFluids(GTMaterials.Lubricant.getFluid(2000))
                .outputItems(WarpParts.stack("warp_cooler",2)).EUt(UV_EUT).duration(1600).save(provider);
        space.recipeBuilder(id("warp/core"))
                .inputItems(substrate(3)).inputItems(shield(1)).inputItems(GTItems.FIELD_GENERATOR_UV.get(),2)
                .inputItems(CustomTags.UV_CIRCUITS,4).inputItems(carriage)
                .inputFluids(solder.getFluid(1152)).inputFluids(pbi.getFluid(1152))
                .outputItems(WarpParts.stack("raw_field_core",1)).EUt(UV_EUT).duration(3600).save(provider);
        var old = registeredItem("mrarmory","uv_heliostat");
        if (old!=null) space.recipeBuilder(id("warp/legacy_core"))
                .inputItems(old).inputItems(substrate(2)).inputItems(shield(1)).inputItems(carriage)
                .inputFluids(solder.getFluid(1152)).inputFluids(pbi.getFluid(1152))
                .outputItems(WarpParts.stack("raw_field_core",1)).EUt(UV_EUT).duration(3600).save(provider);
        var nodes = space.recipeBuilder(id("warp/node"))
                .inputItems(WarpParts.stack("raw_field_core",4)).inputItems(substrate(4)).inputItems(shield(6))
                .inputItems(GTItems.ROBOT_ARM_UV.get(),4).inputItems(GTMachines.HULL[UV].asStack(4))
                .inputFluids(solder.getFluid(2304)).inputFluids(pbi.getFluid(2304));
        for(var seal : WarpSeals.resolve(net.minecraftforge.fml.ModList.get()::isLoaded)){
            String name="field_seal_"+seal.mod();
            var recipe=space.recipeBuilder(id("warp/" + name)).inputItems(substrate(1)).inputItems(shield(1))
                    .inputFluids(solder.getFluid(576));
            seal.ingredients().forEach(stack -> recipe.inputItems(stack));
            if(seal.mod().equals("gtca") || seal.mod().equals("gtnn"))
                recipe.inputItems(plate,GTMaterials.Iridium,16);
            if(seal.fallback())recipe.inputItems(GTItems.FIELD_GENERATOR_UV.get(),2);
            if(seal.mod().equals("astralsorcery")){
                var fluid=BuiltInRegistries.FLUID.get(ResourceLocation.parse("astralsorcery:liquid_starlight"));
                if(fluid==null || fluid==net.minecraft.world.level.material.Fluids.EMPTY)
                    recipe.inputItems(GTItems.EMITTER_UV.get(),4);
                else recipe.inputFluids(new net.minecraftforge.fluids.FluidStack(fluid,4000));
            }
            recipe.outputItems(WarpParts.stack(name,1)).EUt(UV_EUT).duration(1800).save(provider);
            nodes.inputItems(WarpParts.stack(name,4));
        }
        nodes.outputItems(WarpParts.stack("warp_node",4)).EUt(UV_EUT).duration(6000).save(provider);
        space.recipeBuilder(id("warp/cartridge"))
                .inputItems(substrate(1)).inputItems(dust,GTMaterials.Platinum,4).inputItems(dust,GTMaterials.Iridium,1)
                .inputItems(foil,pbi,8).inputFluids(GTMaterials.Helium3.getFluid(125))
                .outputItems(WarpParts.stack("phase_cartridge",4)).EUt(UV_EUT).duration(1200).save(provider);
        if(!ElevatorTerminals.heavyRecipesEnabled() || Bay.ASSEMBLY.recipes==null)return;
        Bay.ASSEMBLY.recipes.recipeBuilder(id("warp/heavy_coil"))
                .inputItems(substrate(12)).inputItems(shield(6)).inputItems(plate,GTMaterials.NaquadahAlloy,48)
                .inputItems(CustomTags.UV_CIRCUITS,3).inputItems(GTItems.ELECTRIC_MOTOR_UV.get(),6)
                .inputFluids(pbi.getFluid(1728)).inputFluids(solder.getFluid(1728))
                .outputItems(WarpParts.stack("warp_coil",12)).EUt(UHV_EUT).duration(1200).save(provider);
        Bay.ASSEMBLY.recipes.recipeBuilder(id("warp/heavy_cartridge"))
                .inputItems(substrate(4)).inputItems(dust,GTMaterials.Platinum,16).inputItems(dust,GTMaterials.Iridium,4)
                .inputItems(foil,pbi,32).inputFluids(GTMaterials.Helium3.getFluid(500))
                .outputItems(WarpParts.stack("phase_cartridge",16)).EUt(UHV_EUT).duration(1600).save(provider);
    }

    private static ItemStack substrate(int count){return WarpParts.stack("phase_substrate",count);}
    private static ItemStack shield(int count){return WarpParts.stack("magnetic_shield_pack",count);}

    private static void addStandardRecipes(Consumer<FinishedRecipe> provider) {
        if (Bay.STANDARD_ASSEMBLY.definition == null) return;
        var parts = new ItemLike[]{GTItems.ROBOT_ARM_UV.get(), GTItems.FLUID_REGULATOR_UV.get(), GTItems.EMITTER_UV.get()};
        for (Bay bay : Bay.values()) {
            if (bay.heavy) continue;
            GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("elevator/" + bay.id))
                    .inputItems(GTMachines.HULL[UV].asStack(2))
                    .inputItems(new ItemStack(parts[bay.kind - 1], 4))
                    .inputItems(GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.asStack(8))
                    .inputItems(CustomTags.UV_CIRCUITS, 4)
                    .inputItems(AstraIndustryRecipes.GUIDANCE_CARRIAGE.get())
                    .inputFluids(GTMaterials.SolderingAlloy.getFluid(1152))
                    .outputItems(bay.definition.asStack()).EUt(UV_EUT).duration(3600).save(provider);
        }

        Bay.STANDARD_ASSEMBLY.recipes.recipeBuilder(id("elevator/uv_track_conveyor"))
                .inputItems(GTItems.ELECTRIC_MOTOR_UV.get(), 2)
                .inputItems(plate, GTMaterials.TungstenSteel, 8)
                .inputItems(CustomTags.UV_CIRCUITS, 1)
                .inputFluids(GTMaterials.StyreneButadieneRubber.getFluid(576))
                .outputItems(GTItems.CONVEYOR_MODULE_UV.get()).EUt(UV_EUT).duration(1800).save(provider);

        Bay.STANDARD_EXTRACTION.recipes.recipeBuilder(id("elevator/ice_volatiles"))
                .inputItems(dust, GTMaterials.Ice, 16)
                .notConsumable(GTItems.SENSOR_UV.get())
                .inputFluids(GTMaterials.Hydrogen.getFluid(4000))
                .outputFluids(GTMaterials.Helium3.getFluid(125))
                .outputFluids(GTMaterials.Oxygen.getFluid(3000)).EUt(UV_EUT).duration(2400).save(provider);

        Bay.STANDARD_MINING.recipes.recipeBuilder(id("elevator/orbital_ore_concentrate"))
                .notConsumable(GTItems.SENSOR_UV.get())
                .inputItems(plate, GTMaterials.TungstenSteel, 8)
                .inputFluids(GTMaterials.Lubricant.getFluid(4000))
                .outputItems(dust, GTMaterials.Platinum, 8)
                .outputItems(dust, GTMaterials.Iridium, 2).EUt(UV_EUT).duration(3000).save(provider);
    }

    private static void productionRecipes(Consumer<FinishedRecipe> provider) {
        Bay.ASSEMBLY.recipes.recipeBuilder(id("heavy_elevator/orbital_rail_laminate"))
                .inputItems(plate, GTMaterials.Neutronium, 16)
                .inputItems(plate, GTMaterials.NaquadahAlloy, 16)
                .inputItems(ingredient("gtca", "piko_wafer_ic", GTItems.NEUTRONIUM_WAFER.get(), 8))
                .inputItems(ingredient("gtnn", "radiation_proof_machine_casing", GTBlocks.CASING_HSSE_STURDY.get(), 8))
                .inputItems(AstraIndustryRecipes.GUIDANCE_CARRIAGE.get(), 2)
                .inputFluids(GTMaterials.Polybenzimidazole.getFluid(1152))
                .outputItems(railLaminate.asStack(24)).EUt(UHV_EUT).duration(2400).save(provider);

        Bay.EXTRACTION.recipes.recipeBuilder(id("heavy_elevator/comet_volatiles"))
                .inputItems(new ItemStack(Items.BLUE_ICE, 32))
                .notConsumable(GTItems.SENSOR_UV.get())
                .inputFluids(GTMaterials.Hydrogen.getFluid(16_000))
                .outputFluids(GTMaterials.Helium3.getFluid(1000))
                .outputFluids(GTMaterials.Oxygen.getFluid(12_000))
                .EUt(UHV_EUT).duration(3600).save(provider);

        Bay.MINING.recipes.recipeBuilder(id("heavy_elevator/asteroid_metals"))
                .notConsumable(ingredient("gtca", "uhv_drone", GTItems.ROBOT_ARM_UV.get(), 1))
                .inputItems(plate, GTMaterials.TungstenSteel, 32)
                .inputItems(GTItems.SENSOR_UV.get(), 4)
                .inputFluids(GTMaterials.Lubricant.getFluid(16_000))
                .outputItems(dust, GTMaterials.Platinum, 48)
                .outputItems(dust, GTMaterials.Iridium, 12).EUt(UHV_EUT).duration(4800).save(provider);
    }

    private static GTRecipeBuilder assemblyLine(String name, int duration) {
        return GTRecipeTypes.ASSEMBLY_LINE_RECIPES.recipeBuilder(id("heavy_elevator/" + name))
                .EUt(UHV_EUT).duration(duration);
    }

    static ItemStack railLaminate(int amount) {
        return railLaminate.asStack(amount);
    }

    private static Item registeredItem(String namespace, String path) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(namespace, path);
        Item item = ForgeRegistries.ITEMS.getValue(id);
        return item == Items.AIR ? null : item;
    }

    private static ItemStack ingredient(String namespace, String path, ItemLike fallback, int count) {
        Item item = registeredItem(namespace, path);
        return new ItemStack(item == null ? fallback : item, count);
    }

    private static Block block(String namespace, String path, Block fallback) {
        Block match = ForgeRegistries.BLOCKS.getValue(ResourceLocation.fromNamespaceAndPath(namespace, path));
        return match == null || match == Blocks.AIR ? fallback : match;
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(IA.MODID, path);
    }
}
