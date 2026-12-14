package cn.minerealms.ImmersiveAstra.telemetry;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.AstraGTAddon;
import cn.minerealms.ImmersiveAstra.ground.GroundSystems;
import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.RotationState;
import com.gregtechceu.gtceu.api.multiblock.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.util.RelativeDirection;
import com.gregtechceu.gtceu.data.block.GTBlocks;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import com.gregtechceu.gtceu.data.tag.CustomTags;
import com.gregtechceu.gtceu.api.multiblock.MultiblockShapeInfo;
import com.gregtechceu.gtceu.api.multiblock.BlockPattern;
import com.gregtechceu.gtceu.data.machine.GTResearchMachines;
import java.util.function.Supplier;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TransparentBlock;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import static com.gregtechceu.gtceu.api.multiblock.Predicates.*;
import static com.gregtechceu.gtceu.api.tag.TagPrefix.plate;

public final class TelemetrySystems {
    public static final DeferredBlock<Block> SHELL = block("telemetry_shell", () -> new Block(metal()));
    public static final DeferredBlock<Block> GLASS = block("telemetry_glass",
            () -> new TransparentBlock(Block.Properties.of().noOcclusion().strength(.6f).sound(SoundType.GLASS)));
    public static final DeferredBlock<Block> LIGHT = block("telemetry_light", () -> new Block(metal().lightLevel(state -> 13)));
    public static final DeferredBlock<Block> DESK = block("telemetry_desk", () -> new Block(metal()));
    public static final DeferredBlock<Block> WALL_DISPLAY = block("telemetry_wall_display", () -> new Block(metal()));
    public static final DeferredBlock<Block> RACK = block("telemetry_rack", () -> new Block(metal()));
    public static final DeferredItem<TelemetryPad> PAD = Astra.ITEMS.register("telemetry_pad", TelemetryPad::new);
    static final DeferredBlock<Block> LOCAL_COMPUTER = block("telemetry_local_computer", () -> new Block(metal()));
    static final java.util.List<DeferredBlock<Block>> PROCESSORS = java.util.stream.Stream.of("iv", "luv", "zpm", "uv", "uhv")
            .map(name -> block("telemetry_processor_" + name, () -> new Block(metal()))).toList();
    static MultiblockMachineDefinition controller, compact;




    static MultiblockMachineDefinition solar;

    private TelemetrySystems() {}

    public record Freight(String name, String status, int pending, long delivered) {}
    @FunctionalInterface
    public interface FreightProvider {
        List<Freight> read(MinecraftServer server, Predicate<UUID> owners, UUID viewer);
    }
    static FreightProvider freight = (server, owner, viewer) -> List.of();
    static BiConsumer<ServerPlayer, TelemetryCenterMachine> openWorkflow;
    static BiFunction<ServerPlayer, TelemetryAssets.Registered, List<Component>> signals;

    public static void bindFreight(FreightProvider provider) {
        freight = provider;
    }

    public static void bindWorkflow(BiConsumer<ServerPlayer, TelemetryCenterMachine> open,
                                    BiFunction<ServerPlayer, TelemetryAssets.Registered, List<Component>> dashboard) {
        openWorkflow = open;
        signals = dashboard;
    }

    private static DeferredBlock<Block> block(String name, Supplier<Block> factory) {
        var block = Astra.BLOCKS.register(name, factory);
        Astra.ITEMS.registerSimpleBlockItem(block);
        return block;
    }

    private static Block.Properties metal() {
        return Block.Properties.of().strength(4, 8).sound(SoundType.METAL);
    }

    static final DeferredBlock<Block> PANEL = block("hv_photovoltaic_panel", () -> new Block(metal()));

    public static void init(IEventBus bus) {
        bus.addListener(TelemetrySystems::registerMachine);
        TelemetryWall.register(bus);
        TelemetryNetwork.register(bus);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.register(TelemetryAssets.class);
        bus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == net.minecraft.world.item.CreativeModeTabs.REDSTONE_BLOCKS) {
                for (var part : java.util.List.of(SHELL, GLASS, LIGHT, DESK, WALL_DISPLAY, RACK, PANEL))
                    event.accept(part.get());
                event.accept(controller.asStack());
                event.accept(compact.asStack());
                event.accept(LOCAL_COMPUTER.get());
                for (int tier = GTValues.IV; tier <= GTValues.UHV; tier++) {
                    if (GTMachines.ENERGY_INPUT_HATCH[tier] != null) event.accept(PROCESSORS.get(tier - GTValues.IV).get());
                }
                event.accept(solar.asStack());
                event.accept(PAD.get());
                TelemetryWall.displayItems().forEach(event::accept);
            }
        });
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(TelemetryPad::useConsole);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(TelemetryPad::poll);
    }

    private static void registerMachine(net.neoforged.neoforge.registries.RegisterEvent event) {
        if (controller != null) return;
        controller = AstraGTAddon.REGISTRATE.multiblock("telemetry_center", TelemetryCenterMachine::new)
                .langValue("Telemetry Center").tier(GTValues.EV).rotationState(RotationState.NON_Y_AXIS)
                .allowFlip(false).allowExtendedFacing(false)
                .pattern(definition -> pattern(definition, false, GTValues.EV))
                .shapeInfos(definition -> previews(definition, false))
                .simpleModel(id("block/machine/base/telemetry_center")).register();
        compact = AstraGTAddon.REGISTRATE.multiblock("telemetry_core", TelemetryCenterMachine::new)
                .langValue("Modular Telemetry Core").tier(GTValues.EV).rotationState(RotationState.NON_Y_AXIS)
                .allowFlip(false).allowExtendedFacing(false)
                .pattern(definition -> pattern(definition, true, GTValues.EV))
                .shapeInfos(definition -> previews(definition, true))
                .simpleModel(id("block/machine/base/telemetry_center")).register();
        solar = AstraGTAddon.REGISTRATE.multiblock("hv_photovoltaic_station", holder -> new TelemetryCenterMachine(holder, true))
                .langValue("Photovoltaic Station").tier(GTValues.HV).rotationState(RotationState.NON_Y_AXIS)
                .allowFlip(false).allowExtendedFacing(false)
                .pattern(definition -> {
                    var shape = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
                    shape.aisle("CCCCCCCCC", "ICCCSCCEO");
                    for (int i = 0; i < 7; i++) shape.aisle("CCCCCCCCC", "CPPPPPPPC");
                    shape.aisle("CCCCCCCCC", "CCCCCCCCC");
                    return shape.where('S', controller(blocks(definition.getBlock())))
                            .where('E', blocks(GTMachines.ENERGY_OUTPUT_HATCH[GTValues.HV].getBlock()))
                            .where('I', blocks(GTMachines.ITEM_IMPORT_BUS[GTValues.HV].getBlock()))
                            .where('O', blocks(GTMachines.ITEM_EXPORT_BUS[GTValues.HV].getBlock()))
                            .where('C', blocks(GTBlocks.CASING_STEEL_SOLID.get()))
                            .where('P', blocks(PANEL.get())).build();
                }).simpleModel(id("block/machine/base/hv_photovoltaic_station")).register();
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

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, path); }

    public static void addRecipes(RecipeOutput recipes) {
        var assembler = GTRecipeTypes.ASSEMBLER_RECIPES;
        assembler.recipeBuilder(id("telemetry/frame")).inputItems(SHELL.get().asItem(), 4)
                .inputItems(plate, GTMaterials.Aluminium, 4).outputItems(TelemetryWall.FRAME.get().asItem(), 8)
                .EUt(GTValues.VA[GTValues.HV]).duration(120).save(recipes);
        assembler.recipeBuilder(id("telemetry/panel")).inputItems(WALL_DISPLAY.get().asItem(), 4)
                .inputItems(CustomTags.EV_CIRCUITS, 1).outputItems(TelemetryWall.PANEL.get().asItem(), 4)
                .EUt(GTValues.VA[GTValues.EV]).duration(160).save(recipes);
        assembler.recipeBuilder(id("telemetry/pointer")).inputItems(GTItems.EMITTER_HV.asStack())
                .inputItems(GTItems.BATTERY_HV_LITHIUM.asStack()).inputItems(CustomTags.HV_CIRCUITS, 1)
                .outputItems(TelemetryWall.POINTER.get()).EUt(GTValues.VA[GTValues.HV]).duration(140).save(recipes);
        assembler.recipeBuilder(id("telemetry/controller")).inputItems(GTMachines.HULL[GTValues.EV].asStack())
                .inputItems(CustomTags.EV_CIRCUITS, 4).inputItems(GTItems.SENSOR_EV.asStack(2))
                .inputItems(GroundSystems.CONSOLE.get().asItem())
                .outputItems(controller.asStack()).EUt(GTValues.VA[GTValues.EV]).duration(560).save(recipes);
        GTRecipeTypes.ASSEMBLY_LINE_RECIPES.recipeBuilder(id("telemetry/local_computer"))
                .scannerResearch(controller.asStack()).inputFluids(GTMaterials.SolderingAlloy.getFluid(576))
                .EUt(GTValues.VA[GTValues.LuV]).duration(1200)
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
                    .inputItems(GTItems.SENSOR_LuV.asStack(2 * (tier - GTValues.IV)))
                    .inputItems(GTItems.EMITTER_LuV.asStack(2 * (tier - GTValues.IV)))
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
        assembler.recipeBuilder(id("telemetry/pad")).circuitMeta(25).inputItems(CustomTags.EV_CIRCUITS, 1)
                .inputItems(GTItems.SENSOR_EV.asStack()).inputItems(GTItems.BATTERY_HV_LITHIUM.asStack())
                .inputItems(GTItems.TOOL_DATA_STICK.asStack()).outputItems(PAD.get().getDefaultInstance())
                .EUt(GTValues.VA[GTValues.EV]).duration(340).save(recipes);
        assembler.recipeBuilder(id("telemetry/shell")).circuitMeta(19).inputItems(GTBlocks.CASING_STEEL_SOLID.asStack(4))
                .outputItems(SHELL.get().asItem(), 16).EUt(GTValues.VA[GTValues.HV]).duration(160).save(recipes);
        assembler.recipeBuilder(id("telemetry/glass")).inputItems(net.minecraft.world.item.Items.TINTED_GLASS, 8)
                .inputItems(GTBlocks.CASING_STEEL_SOLID.asStack()).outputItems(GLASS.get().asItem(), 12)
                .EUt(GTValues.VA[GTValues.HV]).duration(160).save(recipes);
        assembler.recipeBuilder(id("telemetry/lights")).inputItems(SHELL.get().asItem(), 4)
                .inputItems(net.minecraft.world.item.Items.GLOWSTONE, 2).outputItems(LIGHT.get().asItem(), 8)
                .EUt(GTValues.VA[GTValues.HV]).duration(140).save(recipes);
        assembler.recipeBuilder(id("telemetry/desks")).circuitMeta(1).inputItems(SHELL.get().asItem(), 6).inputItems(CustomTags.HV_CIRCUITS, 1)
                .outputItems(DESK.get().asItem(), 12).EUt(GTValues.VA[GTValues.HV]).duration(180).save(recipes);
        assembler.recipeBuilder(id("telemetry/displays")).inputItems(GLASS.get().asItem(), 6).inputItems(CustomTags.HV_CIRCUITS, 1)
                .outputItems(WALL_DISPLAY.get().asItem(), 12).EUt(GTValues.VA[GTValues.HV]).duration(180).save(recipes);
        assembler.recipeBuilder(id("telemetry/racks")).circuitMeta(2).inputItems(SHELL.get().asItem(), 6).inputItems(CustomTags.HV_CIRCUITS, 1)
                .outputItems(RACK.get().asItem(), 12).EUt(GTValues.VA[GTValues.HV]).duration(200).save(recipes);
        assembler.recipeBuilder(id("telemetry/pv_string"))
                .inputItems(Propulsion.PV_CELL.get(), 4)
                .inputItems(com.gregtechceu.gtceu.data.item.GTItems.DIODE.get())
                .inputItems(com.gregtechceu.gtceu.api.tag.TagPrefix.foil, GTMaterials.Copper, 4)
                .inputItems(plate, GTMaterials.Polyethylene)
                .outputItems(cn.minerealms.ImmersiveAstra.station.StationSystems.STRING.get(), 2)
                .EUt(GTValues.VA[GTValues.HV]).duration(160).save(recipes);

        assembler.recipeBuilder(id("telemetry/photovoltaic_panel"))
                .inputItems(cn.minerealms.ImmersiveAstra.station.StationSystems.STRING.get(), 2)
                .inputItems(plate, GTMaterials.Aluminium, 2)
                .inputItems(cn.minerealms.ImmersiveAstra.station.StationSystems.BLANKET.get())
                .inputItems(Propulsion.SEAL.get())
                .outputItems(PANEL.get().asItem()).EUt(GTValues.VA[GTValues.HV]).duration(300).save(recipes);
        assembler.recipeBuilder(id("telemetry/photovoltaic_station"))
                .inputItems(plate, GTMaterials.Copper, 4).inputItems(Propulsion.PV_CELL.get(), 4)
                .inputItems(CustomTags.MV_CIRCUITS, 2).outputItems(solar.asStack())
                .EUt(GTValues.VA[GTValues.HV]).duration(600).save(recipes);
    }
}
