package cn.minerealms.ImmersiveAstra.workflow;

import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import java.util.function.Supplier;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.common.NeoForge;
import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.AstraGTAddon;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetrySystems;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.RotationState;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.multiblock.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.util.RelativeDirection;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import com.gregtechceu.gtceu.data.tag.CustomTags;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ItemLike;
import net.neoforged.bus.api.IEventBus;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

import static com.gregtechceu.gtceu.api.multiblock.Predicates.*;

public final class WorkflowFacilities {
    enum Kind {
        FLIGHT("flight", "Flight Control Annex", GTValues.EV, 192),
        LOGISTICS("logistics", "Orbital Logistics Allocator", GTValues.EV, 256),
        SIGNALS("signals", "Telemetry Signal Exchange", GTValues.EV, 480);

        final String id, title;
        final int tier, draw;
        Kind(String id, String title, int tier, int draw) {
            this.id = id;
            this.title = title;
            this.tier = tier;
            this.draw = draw;
        }
    }

    private static final EnumMap<Kind, MultiblockMachineDefinition> MACHINES = new EnumMap<>(Kind.class);
    public static final Supplier<Item> LINK =
            Astra.ITEMS.register("workflow_linker", WorkflowLinker::new);
    public static final Supplier<Item> INSPECTOR =
            Astra.ITEMS.register("signal_network_inspector", SignalNetworkInspector::new);

    static final Supplier<Item> COIL =
            Astra.ITEMS.register("signal_wire_coil", SignalCoil::new);
    static final Supplier<Item> METER =
            Astra.ITEMS.register("pipe_signal_meter", () -> SignalPipeCover.item(false));
    static final Supplier<Item> GATE =
            Astra.ITEMS.register("pipe_signal_gate", () -> SignalPipeCover.item(true));

    private WorkflowFacilities() {}

    public static void init(IEventBus eventBus) {
        WorkflowSignalPort.register(eventBus);
        SignalPipeCover.register(eventBus);
        WorkflowNetwork.register(eventBus);
        TelemetrySystems.bindWorkflow(WorkflowNetwork::open, SignalNetworkInspector::dashboard);
        NeoForge.EVENT_BUS.addListener(WorkflowFlights::tick);
        NeoForge.EVENT_BUS.addListener(WorkflowFlights::leave);
        eventBus.addListener(WorkflowFacilities::registerMachines);
        eventBus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.REDSTONE_BLOCKS)
                displayItems().forEach(event::accept);
        });
    }

    public static List<ItemLike> displayItems() {
        var items = new ArrayList<ItemLike>();
        MACHINES.values().forEach(machine -> items.add(machine.getBlock()));
        items.add(WorkflowSignalPort.PORT.get());
        items.add(LINK.get());
        items.add(INSPECTOR.get());
        items.add(COIL.get());
        items.add(WorkflowSignalPort.RELAY.get());
        items.add(WorkflowSignalPort.RADIO.get());
        items.add(METER.get());
        items.add(GATE.get());
        return items;
    }

    private static void registerMachines(RegisterEvent event) {
        if (!MACHINES.isEmpty()) return;
        for (Kind kind : Kind.values()) {
            var definition = AstraGTAddon.REGISTRATE.multiblock("workflow_" + kind.id,
                            holder -> new WorkflowExtension(holder, kind))
                    .tier(kind.tier).langValue(kind.title)
                    .rotationState(RotationState.NON_Y_AXIS).allowFlip(false).allowExtendedFacing(false)
                    .pattern(machine -> FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK)
                            .aisle("CCCCC", "CCSCC", "CLCLC", "CCCCC")
                            .aisle("CCCCC", "CRARC", "CAAAC", "CCCCC")
                            .aisle("CCCCC", "CRARC", "CAAAC", "CCCCC")
                            .aisle("CCCCC", "CEEEC", "CLCLC", "CCCCC")
                            .where('S', controller(blocks(machine.getBlock())))
                            .where('C', blocks(TelemetrySystems.SHELL.get())).where('R', blocks(TelemetrySystems.RACK.get()))
                            .where('L', blocks(TelemetrySystems.LIGHT.get())).where('A', air())
                            .where('E', blocks(GTMachines.ENERGY_INPUT_HATCH[kind.tier].getBlock()).setMinGlobalLimited(1).or(blocks(TelemetrySystems.SHELL.get())))
                            .build())
                    .workableCasingModel(ResourceLocation.parse("immersiveastra:block/telemetry_shell"),
                            ResourceLocation.parse("gtceu:block/multiblock/assembly_line")).register();
            MACHINES.put(kind, definition);
        }
    }

    public static void recipes(RecipeOutput provider) {
        var assembler = GTRecipeTypes.ASSEMBLER_RECIPES;
        for (Kind kind : Kind.values()) {
            var recipe = assembler.recipeBuilder(id("workflow/" + kind.id))
                    .inputItems(GTMachines.HULL[kind.tier].asStack()).inputItems(TelemetrySystems.RACK.get().asItem(), 4);
            switch (kind) {
                case FLIGHT -> recipe.inputItems(CustomTags.EV_CIRCUITS, 4).inputItems(GTItems.EMITTER_EV.asStack(2));
                case LOGISTICS -> recipe.inputItems(CustomTags.EV_CIRCUITS, 4)
                        .inputItems(cn.minerealms.ImmersiveAstra.freight.FreightBlocks.CONSOLE.get().asItem(), 2);
                case SIGNALS -> recipe.inputItems(CustomTags.EV_CIRCUITS, 4).inputItems(GTItems.SENSOR_EV.asStack(2));
            }
            recipe.outputItems(MACHINES.get(kind).asStack()).duration(560).EUt(GTValues.VA[kind.tier]).save(provider);
        }
        assembler.recipeBuilder(id("workflow/port")).inputItems(TelemetrySystems.SHELL.get().asItem(), 2)
                .inputItems(CustomTags.EV_CIRCUITS, 1).inputItems(net.minecraft.world.item.Items.REDSTONE, 4)
                .outputItems(WorkflowSignalPort.PORT.get().asItem(), 2).duration(180).EUt(GTValues.VA[GTValues.EV]).save(provider);
        assembler.recipeBuilder(id("workflow/coil")).inputItems(net.minecraft.world.item.Items.COPPER_INGOT, 2)
                .inputItems(net.minecraft.world.item.Items.PAPER, 4)
                .outputItems(COIL.get(), 4).duration(120).EUt(GTValues.VA[GTValues.HV]).save(provider);
        assembler.recipeBuilder(id("workflow/wire_relay")).inputItems(TelemetrySystems.SHELL.get().asItem())
                .inputItems(net.minecraft.world.item.Items.QUARTZ, 4).inputItems(COIL.get())
                .outputItems(WorkflowSignalPort.RELAY.get().asItem(), 2).duration(180).EUt(GTValues.VA[GTValues.EV]).save(provider);
        assembler.recipeBuilder(id("workflow/radio_relay")).inputItems(WorkflowSignalPort.RELAY.get().asItem())
                .inputItems(CustomTags.IV_CIRCUITS, 2).inputItems(GTItems.SENSOR_EV.asStack(2))
                .outputItems(WorkflowSignalPort.RADIO.get().asItem()).duration(280).EUt(GTValues.VA[GTValues.IV]).save(provider);
        assembler.recipeBuilder(id("workflow/pipe_meter")).inputItems(TelemetrySystems.SHELL.get().asItem())
                .inputItems(GTItems.SENSOR_EV.asStack()).inputItems(COIL.get())
                .outputItems(METER.get()).duration(180).EUt(GTValues.VA[GTValues.EV]).save(provider);
        assembler.recipeBuilder(id("workflow/pipe_gate")).inputItems(TelemetrySystems.SHELL.get().asItem())
                .inputItems(GTItems.ELECTRIC_MOTOR_EV.asStack()).inputItems(COIL.get())
                .outputItems(GATE.get()).duration(180).EUt(GTValues.VA[GTValues.EV]).save(provider);
        assembler.recipeBuilder(id("workflow/linker")).inputItems(GTItems.TOOL_DATA_STICK.asStack())
                .inputItems(CustomTags.EV_CIRCUITS, 1).inputItems(GTItems.SENSOR_EV.asStack())
                .outputItems(LINK.get()).duration(240).EUt(GTValues.VA[GTValues.EV]).save(provider);
        assembler.recipeBuilder(id("workflow/inspector")).inputItems(GTItems.TOOL_DATA_STICK.asStack())
                .inputItems(CustomTags.EV_CIRCUITS, 1).inputItems(GTItems.SENSOR_HV.asStack())
                .inputItems(net.minecraft.world.item.Items.SPYGLASS)
                .outputItems(INSPECTOR.get()).duration(240).EUt(GTValues.VA[GTValues.EV]).save(provider);
    }

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, path); }
}
