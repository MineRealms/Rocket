package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetrySystems;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import com.gregtechceu.gtceu.data.tag.CustomTags;
import java.util.List;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class FreightBlocks {
    public enum Role { SEND, RECEIVE, CONSOLE, PROCESSOR, RELAY }

    private static final DeferredRegister<BlockEntityType<?>> TILES =
            DeferredRegister.create(net.minecraft.core.registries.Registries.BLOCK_ENTITY_TYPE, Astra.MOD_ID);
    public static final DeferredHolder<Block, Block> SEND = port("freight_dispatch_bus", Role.SEND);
    public static final DeferredHolder<Block, Block> RECEIVE = port("freight_receiving_bus", Role.RECEIVE);
    public static final DeferredHolder<Block, Block> CONSOLE = port("freight_console", Role.CONSOLE);
    public static final DeferredHolder<Block, Block> PROCESSOR = port("freight_signal_processor", Role.PROCESSOR);
    public static final DeferredHolder<Block, Block> RELAY = port("freight_signal_relay", Role.RELAY);
    public static final DeferredHolder<Block, Block> RED_WIRE = wire("freight_red_signal_wire");
    public static final DeferredHolder<Block, Block> GREEN_WIRE = wire("freight_green_signal_wire");
    public static final DeferredHolder<Item, Item> LINKER = Astra.ITEMS.register("freight_linker",
            () -> new FreightLinkItem(new Item.Properties().stacksTo(1)));
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FreightPortBlockEntity>> PORT = TILES.register("freight_port",
            () -> BlockEntityType.Builder.of(FreightPortBlockEntity::new, SEND.get(), RECEIVE.get(), CONSOLE.get(),
                    PROCESSOR.get(), RELAY.get()).build(null));

    private FreightBlocks() {}

    public static void register(IEventBus bus) {
        TILES.register(bus);
        TelemetrySystems.bindFreight((server, allowed, viewer) -> FreightData.get(server).displayViews(server, allowed, viewer).stream()
                .map(v -> new TelemetrySystems.Freight(v.name(), v.status(), v.pending(), v.delivered())).toList());
        bus.addListener(FreightPortBlockEntity::registerCapabilities);
        if (net.neoforged.fml.ModList.get().isLoaded("ae2")) FreightAe2.register(bus);
    }

    private static DeferredHolder<Block, Block> port(String id, Role role) {
        DeferredHolder<Block, Block> block = Astra.BLOCKS.register(id, () -> new FreightPortBlock(role,
                BlockBehaviour.Properties.of().strength(4, 8).requiresCorrectToolForDrops()
                        .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
        Astra.ITEMS.register(id, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    private static DeferredHolder<Block, Block> wire(String id) {
        DeferredHolder<Block, Block> block = Astra.BLOCKS.register(id, FreightSignalWire::new);
        Astra.ITEMS.register(id, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    public static List<Item> displayItems() {
        var items = new java.util.ArrayList<Item>();
        for (var block : List.of(SEND, RECEIVE, CONSOLE, PROCESSOR, RED_WIRE, GREEN_WIRE)) items.add(block.get().asItem());
        items.add(LINKER.get());
        items.add(ReturnDock.definition().getBlock().asItem());
        items.add(ReturnDock.heavyDefinition().getBlock().asItem());
        items.add(ReturnDock.RECOVERED_CAPSULE.get());
        if (net.neoforged.fml.ModList.get().isLoaded("ae2")) items.add(FreightAe2.BRIDGE.get().asItem());
        return List.copyOf(items);
    }

    public static void recipes(RecipeOutput provider) {
        var assembler = GTRecipeTypes.ASSEMBLER_RECIPES;
        assembler.recipeBuilder(id("dispatch_bus"))
                .inputItems(GTMachines.ITEM_IMPORT_BUS[GTValues.HV].asStack()).inputItems(CustomTags.HV_CIRCUITS, 1)
                .outputItems(SEND.get().asItem()).EUt(GTValues.VA[GTValues.HV]).duration(160).save(provider);
        assembler.recipeBuilder(id("receiving_bus"))
                .inputItems(GTMachines.ITEM_EXPORT_BUS[GTValues.HV].asStack()).inputItems(CustomTags.HV_CIRCUITS, 1)
                .outputItems(RECEIVE.get().asItem()).EUt(GTValues.VA[GTValues.HV]).duration(160).save(provider);
        assembler.recipeBuilder(id("linker"))
                .inputItems(com.gregtechceu.gtceu.data.item.GTItems.TOOL_DATA_STICK.asStack())
                .inputItems(CustomTags.HV_CIRCUITS, 1).outputItems(LINKER.get())
                .EUt(GTValues.VA[GTValues.HV]).duration(100).save(provider);
        assembler.recipeBuilder(id("console")).circuitMeta(24)
                .inputItems(GTMachines.HULL[GTValues.EV].asStack()).inputItems(CustomTags.EV_CIRCUITS, 1)
                .inputItems(cn.minerealms.ImmersiveAstra.telemetry.TelemetrySystems.WALL_DISPLAY.get().asItem())
                .outputItems(CONSOLE.get().asItem()).EUt(GTValues.VA[GTValues.EV]).duration(240).save(provider);
        assembler.recipeBuilder(id("signal_processor")).inputItems(GTMachines.HULL[GTValues.IV].asStack())
                .inputItems(CustomTags.IV_CIRCUITS, 2).inputItems(LINKER.get())
                .outputItems(PROCESSOR.get().asItem()).EUt(GTValues.VA[GTValues.IV]).duration(280).save(provider);
        assembler.recipeBuilder(id("red_signal_wire")).circuitMeta(23).inputItems(net.minecraft.world.item.Items.REDSTONE, 2)
                .inputItems(net.minecraft.world.item.Items.COPPER_INGOT, 2).outputItems(RED_WIRE.get().asItem(), 16)
                .EUt(GTValues.VA[GTValues.HV]).duration(80).save(provider);
        assembler.recipeBuilder(id("green_signal_wire")).inputItems(net.minecraft.world.item.Items.GREEN_DYE, 2)
                .inputItems(net.minecraft.world.item.Items.COPPER_INGOT, 2).outputItems(GREEN_WIRE.get().asItem(), 16)
                .EUt(GTValues.VA[GTValues.HV]).duration(80).save(provider);
        if (net.neoforged.fml.ModList.get().isLoaded("ae2")) FreightAe2.recipes(provider);
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "freight/" + name);
    }
}
