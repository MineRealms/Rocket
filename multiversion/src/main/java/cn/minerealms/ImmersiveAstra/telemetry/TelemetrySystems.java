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
import java.util.function.Supplier;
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
    static MultiblockMachineDefinition controller;


    static MultiblockMachineDefinition solar;

    private TelemetrySystems() {}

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
        bus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == net.minecraft.world.item.CreativeModeTabs.REDSTONE_BLOCKS) {
                for (var part : java.util.List.of(SHELL, GLASS, LIGHT, DESK, WALL_DISPLAY, RACK, PANEL))
                    event.accept(part.get());
                event.accept(controller.asStack());
                event.accept(solar.asStack());
                event.accept(PAD.get());
            }
        });
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(TelemetryPad::useConsole);
    }

    private static void registerMachine(net.neoforged.neoforge.registries.RegisterEvent event) {
        if (controller != null) return;
        controller = AstraGTAddon.REGISTRATE.multiblock("telemetry_center", TelemetryCenterMachine::new)
                .langValue("Telemetry Center").tier(GTValues.EV).rotationState(RotationState.NON_Y_AXIS)
                .allowFlip(false).allowExtendedFacing(false)
                .pattern(definition -> {
                    var shape = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
                    for (int z = 0; z < TelemetryLayout.DEPTH; z++) shape.aisle(TelemetryLayout.aisle(z));
                    return shape.where('S', controller(blocks(definition.getBlock())))
                            .where('E', blocks(GTMachines.ENERGY_INPUT_HATCH[GTValues.EV].getBlock()))
                            .where('C', blocks(SHELL.get())).where('G', blocks(GLASS.get()))
                            .where('L', blocks(LIGHT.get())).where('D', blocks(DESK.get()))
                            .where('M', blocks(WALL_DISPLAY.get())).where('R', blocks(RACK.get()))
                            .where('A', air()).where(' ', any()).build();

                }).simpleModel(id("block/machine/base/telemetry_center")).register();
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

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, path); }

    public static void addRecipes(RecipeOutput recipes) {
        var assembler = GTRecipeTypes.ASSEMBLER_RECIPES;
        assembler.recipeBuilder(id("telemetry/controller")).inputItems(GTMachines.HULL[GTValues.EV].asStack())
                .inputItems(CustomTags.EV_CIRCUITS, 4).inputItems(GTItems.SENSOR_EV.asStack(2))
                .inputItems(GroundSystems.CONSOLE.get().asItem())
                .outputItems(controller.asStack()).EUt(GTValues.VA[GTValues.EV]).duration(560).save(recipes);
        assembler.recipeBuilder(id("telemetry/pad")).inputItems(CustomTags.EV_CIRCUITS, 1)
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
        assembler.recipeBuilder(id("telemetry/photovoltaic_panel"))
                .inputItems(Propulsion.PV_CELL.get(), 4).inputItems(plate, GTMaterials.Steel, 2)
                .inputItems(plate, GTMaterials.Copper, 2).inputItems(net.minecraft.world.item.Items.GLASS)
                .outputItems(PANEL.get().asItem()).EUt(GTValues.VA[GTValues.HV]).duration(300).save(recipes);
        assembler.recipeBuilder(id("telemetry/photovoltaic_station"))
                .inputItems(plate, GTMaterials.Copper, 4).inputItems(Propulsion.PV_CELL.get(), 4)
                .inputItems(CustomTags.MV_CIRCUITS, 2).outputItems(solar.asStack())
                .EUt(GTValues.VA[GTValues.HV]).duration(600).save(recipes);
    }
}
