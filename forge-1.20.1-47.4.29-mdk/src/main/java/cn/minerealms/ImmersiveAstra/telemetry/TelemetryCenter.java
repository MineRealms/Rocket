package cn.minerealms.ImmersiveAstra.telemetry;

import cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes;
import com.gregtechceu.gtceu.common.data.machines.GTResearchMachines;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexRegistration;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import net.minecraft.core.BlockPos;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.GlassBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.RegistryObject;

import java.util.function.Consumer;
import java.util.function.Supplier;

import static com.gregtechceu.gtceu.api.pattern.Predicates.*;

public final class TelemetryCenter {
    public static final RegistryObject<Block> SHELL = block("telemetry_shell", () -> new Block(metal()));
    public static final RegistryObject<Block> GLASS = block("telemetry_glass",
            () -> new GlassBlock(Block.Properties.of().noOcclusion().strength(.6f).sound(SoundType.GLASS)));
    public static final RegistryObject<Block> LIGHT = block("telemetry_light", () -> new Block(metal().lightLevel(state -> 13)));
    public static final RegistryObject<Block> DESK = block("telemetry_desk", DisplayBlock::new);
    public static final RegistryObject<Block> WALL_DISPLAY = block("telemetry_wall_display", DisplayBlock::new);
    public static final RegistryObject<Block> RACK = block("telemetry_rack", () -> new Block(metal()));
    public static final RegistryObject<Item> PAD = ExampleMod.ITEMS.register("telemetry_pad", TelemetryPad::new);
    static final RegistryObject<Block> LOCAL_COMPUTER = block("telemetry_local_computer", () -> new Block(metal()));
    static final java.util.List<RegistryObject<Block>> PROCESSORS = java.util.stream.Stream.of("iv", "luv", "zpm", "uv", "uhv")
            .map(name -> block("telemetry_processor_" + name, () -> new Block(metal()))).toList();
    static MultiblockMachineDefinition controller, compact;

    private TelemetryCenter() {}
    public static void initBlocks() {}

    public static void init(IEventBus bus) {
        bus.addGenericListener(MachineDefinition.class, TelemetryCenter::registerMachine);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(TelemetryAssets.class);
    }

    public static java.util.List<net.minecraft.world.level.ItemLike> displayItems() {
        var items = new java.util.ArrayList<net.minecraft.world.level.ItemLike>(java.util.List.of(controller.getBlock(), compact.getBlock(), LOCAL_COMPUTER.get(), SHELL.get(), GLASS.get(), LIGHT.get(), DESK.get(),
                WALL_DISPLAY.get(), RACK.get(), PAD.get()));
        PROCESSORS.forEach(processor -> items.add(processor.get()));
        return items;
    }

    private static void registerMachine(GTCEuAPI.RegisterEvent<ResourceLocation, MachineDefinition> event) {
        controller = LaunchComplexRegistration.REGISTRATE.multiblock("telemetry_center", TelemetryCenterMachine::new)
                .langValue("Telemetry Center").tier(GTValues.EV).rotationState(RotationState.NON_Y_AXIS)
                .allowFlip(false).allowExtendedFacing(false)
                .pattern(definition -> pattern(definition, false, GTValues.EV)).shapeInfos(definition -> previews(definition, false)).workableCasingModel(ResourceLocation.parse("gtceu:block/casings/solid/machine_casing_solid_steel"),
                        ResourceLocation.parse("gtceu:block/multiblock/assembly_line"))
                .register();
        compact = LaunchComplexRegistration.REGISTRATE.multiblock("telemetry_core", TelemetryCenterMachine::new)
                .langValue("Modular Telemetry Core").tier(GTValues.EV).rotationState(RotationState.NON_Y_AXIS)
                .allowFlip(false).allowExtendedFacing(false)
                .pattern(definition -> pattern(definition, true, GTValues.EV)).shapeInfos(definition -> previews(definition, true))
                .workableCasingModel(ResourceLocation.parse("gtceu:block/casings/solid/machine_casing_solid_steel"),
                        ResourceLocation.parse("gtceu:block/multiblock/assembly_line")).register();
    }

    private static java.util.List<MultiblockShapeInfo> previews(MultiblockMachineDefinition definition, boolean compact) {
        var repeats = new int[compact ? 3 : TelemetryLayout.DEPTH];
        java.util.Arrays.fill(repeats, 1);
        return java.util.stream.IntStream.rangeClosed(GTValues.EV, GTValues.UHV)
                .filter(t -> GTMachines.ENERGY_INPUT_HATCH[t] != null)
                .mapToObj(t -> new MultiblockShapeInfo(pattern(definition, compact, t).getPreview(repeats))).toList();
    }

    public static int extensionWidth(int tier) {
        return switch (tier) {
            case GTValues.IV -> 2;
            case GTValues.LuV -> 3;
            case GTValues.ZPM -> 4;
            case GTValues.UV -> 8;
            case GTValues.UHV -> 12;
            default -> 0;
        };
    }

    private static String compactWing(int tier, int y, int z) {
        int width = tier - GTValues.EV;
        if (width == 0) return "";
        if (y == 1) return (z == 1 ? "R" : "T").repeat(width);
        return "T".repeat(width);
    }

    public static BlockPattern pattern(MultiblockMachineDefinition definition, boolean compact, int tier) {
        var shape = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
        if (compact) {
            String[][] compactAisles = {{"CCC", "DSK", "CLC"}, {"CCC", "RAR", "CCC"}, {"CCC", "BEQ", "CCC"}};
            for (int z = 0; z < compactAisles.length; z++) {
                var rows = compactAisles[z];
                for (int y = 0; y < rows.length; y++) rows[y] = compactWing(tier, y, z) + rows[y];
                shape.aisle(rows);
            }
        } else {
            for (int z = 0; z < TelemetryLayout.DEPTH; z++) {
                var rows = TelemetryLayout.fullAisle(z);
                for (int y = 0; y < rows.length; y++) {
                    var row = new StringBuilder(rows[y]);
                    for (int x = 0; x < row.length(); x++) {
                        if (row.charAt(x) == 'R' && !rackRequired(tier, x - 16, z)) row.setCharAt(x, ' ');
                    }
                    if (y == 1 && z == 0) {
                        row.setCharAt(12, 'K');
                        row.setCharAt(22, 'Q');
                        row.setCharAt(23, 'B');
                    }
                    if (tier > GTValues.EV) {
                        int width = extensionWidth(tier);
                        String extension = y == 0 || y == 7 || z == 0 || z == 24 ? "T".repeat(width)
                                : "T" + (tier >= GTValues.ZPM && y >= 1 && y <= 3 && z % 4 == 2 ? "R" : " ").repeat(width - 1);
                        row.insert(0, extension);
                    }
                    rows[y] = row.toString();
                }
                shape.aisle(rows);
            }
        }
        var optical = blocks(SHELL.get());
        if (tier >= GTValues.LuV) {
            optical = blocks(GTResearchMachines.COMPUTATION_HATCH_RECEIVER.getBlock());
            if (tier == GTValues.LuV) optical = blocks(LOCAL_COMPUTER.get()).or(optical);
        }
        var dataBay = tier < GTValues.LuV ? blocks(SHELL.get()) : blocks(
                GTResearchMachines.BASIC_DATA_ACCESS_HATCH.getBlock(),
                GTResearchMachines.DATA_ACCESS_HATCH.getBlock(),
                GTResearchMachines.ADVANCED_DATA_ACCESS_HATCH.getBlock(),
                GTResearchMachines.DATA_HATCH_RECEIVER.getBlock());
        return shape.where('S', controller(blocks(definition.getBlock())))
                .where('E', blocks(GTMachines.ENERGY_INPUT_HATCH[tier].getBlock()))
                .where('K', blocks(tier == GTValues.EV ? SHELL.get() : PROCESSORS.get(tier - GTValues.IV).get()))
                .where('B', dataBay).where('Q', optical).where('T', blocks(extensionCasing(tier)))
                .where('C', blocks(SHELL.get())).where('L', blocks(LIGHT.get()))
                .where('G', blocks(GLASS.get())).where('M', blocks(WALL_DISPLAY.get()))
                .where('D', blocks(DESK.get())).where('R', blocks(RACK.get()))
                .where('A', air()).where(' ', any()).build();
    }

    public static Block extensionCasing(int tier) {
        if (tier == GTValues.IV) return GTBlocks.CASING_TITANIUM_STABLE.get();
        if (tier == GTValues.LuV) return GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get();
        return GTBlocks.CASING_PALLADIUM_SUBSTATION.get();
    }

    public static boolean rackRequired(int tier, int x, int z) {
        if (tier >= GTValues.ZPM) return true;
        if (tier == GTValues.LuV) return x <= -13;
        if (tier == GTValues.IV) return x <= -13 && z <= 18;
        return x <= -13 && z <= 10;
    }

    public static void recipes(Consumer<FinishedRecipe> recipes) {
        var assembler = GTRecipeTypes.ASSEMBLER_RECIPES;
        assembler.recipeBuilder(id("telemetry/controller")).inputItems(GTMachines.HULL[GTValues.EV].asStack())
                .inputItems(CustomTags.EV_CIRCUITS, 4).inputItems(GTItems.SENSOR_EV.asStack(2))
                .inputItems(cn.minerealms.ImmersiveAstra.hv.gt.HvMachines.TELEMETRY.asStack())
                .outputItems(controller.asStack()).EUt(GTValues.VA[GTValues.EV]).duration(560).save(recipes);
        AstraIndustryRecipes.luvLine(id("telemetry/local_computer"), controller.asStack(), 1200)
                .inputItems(GTMachines.HULL[GTValues.LuV].asStack())
                .inputItems(CustomTags.LuV_CIRCUITS, 4).inputItems(GTItems.FIELD_GENERATOR_LuV.asStack())
                .inputItems(GTItems.EMITTER_LuV.asStack(2)).outputItems(LOCAL_COMPUTER.get().asItem())
                .save(recipes);
        assembler.recipeBuilder(id("telemetry/processor_iv")).inputItems(GTMachines.HULL[GTValues.IV].asStack())
                .inputItems(GTItems.EMITTER_IV.asStack())
                .inputItems(CustomTags.IV_CIRCUITS, 4).inputItems(GTItems.SENSOR_IV.asStack(2))
                .outputItems(PROCESSORS.get(0).get().asItem()).EUt(GTValues.VA[GTValues.IV]).duration(600).save(recipes);
        for (int t = GTValues.LuV; t <= GTValues.UHV; t++) {
            final int tier = t;
            if (GTMachines.HULL[tier] == null || GTMachines.ENERGY_INPUT_HATCH[tier] == null) continue;
            var previous = PROCESSORS.get(tier - GTValues.IV - 1).get().asItem().getDefaultInstance();
            var builder = GTRecipeTypes.ASSEMBLY_LINE_RECIPES.recipeBuilder(id("telemetry/processor_" + tier))
                    .inputItems(previous.copy()).inputItems(GTMachines.HULL[tier].asStack())
                    .inputItems(RACK.get().asItem(), 4 * (tier - GTValues.IV))
                    .inputItems(com.gregtechceu.gtceu.common.data.GTItems.SENSOR_LuV.asStack(2 * (tier - GTValues.IV)))
                    .inputItems(com.gregtechceu.gtceu.common.data.GTItems.EMITTER_LuV.asStack(2 * (tier - GTValues.IV)))
                    .outputItems(PROCESSORS.get(tier - GTValues.IV).get().asItem())
                    .EUt(GTValues.VA[tier]).duration(600 * (tier - GTValues.IV));
            // LuV can scan the IV processor before a computing array is available.
            if (tier <= GTValues.ZPM) builder.scannerResearch(research -> research.researchStack(previous).researchId(targetResearchId(tier)));
            else builder.stationResearch(research -> research.researchStack(previous)
                    .researchId(targetResearchId(tier)).CWUt(48 << (tier - GTValues.UV)).EUt(GTValues.VA[tier - 1]));
            builder.save(recipes);
        }
        assembler.recipeBuilder(id("telemetry/modular_core")).inputItems(controller.asStack())
                .inputItems(RACK.get().asItem(), 2).outputItems(compact.asStack())
                .EUt(GTValues.VA[GTValues.EV]).duration(200).save(recipes);
        assembler.recipeBuilder(id("telemetry/pad")).inputItems(CustomTags.EV_CIRCUITS, 1)
                .inputItems(GTItems.SENSOR_EV.asStack()).inputItems(GTItems.BATTERY_HV_LITHIUM.asStack())
                .inputItems(GTItems.TOOL_DATA_STICK.asStack()).outputItems(PAD.get().getDefaultInstance())
                .EUt(GTValues.VA[GTValues.EV]).duration(340).save(recipes);
        assembler.recipeBuilder(id("telemetry/shell")).inputItems(GTBlocks.CASING_STEEL_SOLID.asStack(4)).circuitMeta(6)
                .outputItems(SHELL.get().asItem(), 16).EUt(GTValues.VA[GTValues.HV]).duration(160).save(recipes);
        assembler.recipeBuilder(id("telemetry/glass")).inputItems(net.minecraft.world.level.block.Blocks.TINTED_GLASS.asItem(), 8)
                .inputItems(GTBlocks.CASING_STEEL_SOLID.asStack()).outputItems(GLASS.get().asItem(), 12)
                .EUt(GTValues.VA[GTValues.HV]).duration(160).save(recipes);
        assembler.recipeBuilder(id("telemetry/lights")).inputItems(SHELL.get().asItem(), 4)
                .inputItems(net.minecraft.world.level.block.Blocks.GLOWSTONE.asItem(), 2).outputItems(LIGHT.get().asItem(), 8)
                .EUt(GTValues.VA[GTValues.HV]).duration(140).save(recipes);
        assembler.recipeBuilder(id("telemetry/desks")).inputItems(SHELL.get().asItem(), 6).inputItems(CustomTags.HV_CIRCUITS, 1).circuitMeta(7)
                .outputItems(DESK.get().asItem(), 12).EUt(GTValues.VA[GTValues.HV]).duration(180).save(recipes);
        assembler.recipeBuilder(id("telemetry/displays")).inputItems(GLASS.get().asItem(), 6).inputItems(CustomTags.HV_CIRCUITS, 1)
                .outputItems(WALL_DISPLAY.get().asItem(), 12).EUt(GTValues.VA[GTValues.HV]).duration(180).save(recipes);
        assembler.recipeBuilder(id("telemetry/racks")).inputItems(SHELL.get().asItem(), 6).inputItems(CustomTags.HV_CIRCUITS, 1).circuitMeta(8)
                .outputItems(RACK.get().asItem(), 12).EUt(GTValues.VA[GTValues.HV]).duration(200).save(recipes);
    }

    static String targetResearchId(int tier) {
        return "immersiveastra/telemetry/target_processor_" + tier;
    }

    public static Block expected(char symbol) {
        return switch (symbol) {
            case 'C' -> SHELL.get();
            case 'G' -> GLASS.get();
            case 'L' -> LIGHT.get();
            case 'D' -> DESK.get();
            case 'M' -> WALL_DISPLAY.get();
            case 'R' -> RACK.get();
            default -> null;
        };
    }

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, path); }

    private static Block.Properties metal() {
        return Block.Properties.of().strength(4, 10).requiresCorrectToolForDrops().sound(SoundType.METAL);
    }

    private static RegistryObject<Block> block(String name, Supplier<Block> factory) {
        var block = ExampleMod.BLOCKS.register(name, factory);
        ExampleMod.ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    private static final class DisplayBlock extends Block {
        private DisplayBlock() { super(metal()); }

        @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                               InteractionHand hand, BlockHitResult hit) {
            if (player.isSpectator() || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            if (player instanceof ServerPlayer server) TelemetryPad.openConsole(server, pos, hand);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}
