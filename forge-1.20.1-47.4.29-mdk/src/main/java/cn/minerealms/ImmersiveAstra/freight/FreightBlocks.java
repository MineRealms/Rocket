package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.List;
import java.util.function.Consumer;

public final class FreightBlocks {
    public enum Role { SEND, RECEIVE, CONSOLE, PROCESSOR, RELAY }

    private static final DeferredRegister<BlockEntityType<?>> TILES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, ExampleMod.MODID);
    public static final RegistryObject<Block> SEND = port("freight_dispatch_bus", Role.SEND);
    public static final RegistryObject<Block> RECEIVE = port("freight_receiving_bus", Role.RECEIVE);
    public static final RegistryObject<Block> CONSOLE = port("freight_console", Role.CONSOLE);
    public static final RegistryObject<Block> PROCESSOR = port("freight_signal_processor", Role.PROCESSOR);
    public static final RegistryObject<Block> RELAY = port("freight_signal_relay", Role.RELAY);
    public static final RegistryObject<Block> RED_WIRE = wire("freight_red_signal_wire");
    public static final RegistryObject<Block> GREEN_WIRE = wire("freight_green_signal_wire");
    public static final RegistryObject<Item> LINKER = ExampleMod.ITEMS.register("freight_linker",
            () -> new FreightLinkItem(new Item.Properties().stacksTo(1)));
    static final RegistryObject<BlockEntityType<FreightPortBlockEntity>> PORT = TILES.register("freight_port",
            () -> BlockEntityType.Builder.of(FreightPortBlockEntity::new, SEND.get(), RECEIVE.get(), CONSOLE.get(),
                    PROCESSOR.get(), RELAY.get()).build(null));

    private FreightBlocks() {}

    public static void register(IEventBus bus) {
        TILES.register(bus);
        if (net.minecraftforge.fml.ModList.get().isLoaded("ae2")) FreightAe2.register(bus);
    }

    private static RegistryObject<Block> port(String id, Role role) {
        RegistryObject<Block> block = ExampleMod.BLOCKS.register(id, () -> new FreightPortBlock(role,
                BlockBehaviour.Properties.of().strength(4, 8).requiresCorrectToolForDrops()
                        .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
        ExampleMod.ITEMS.register(id, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    private static RegistryObject<Block> wire(String id) {
        RegistryObject<Block> block = ExampleMod.BLOCKS.register(id, FreightSignalWire::new);
        ExampleMod.ITEMS.register(id, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    public static List<Item> displayItems() {
        var items = new java.util.ArrayList<Item>();
        for (var block : List.of(SEND, RECEIVE, CONSOLE, PROCESSOR, RELAY, RED_WIRE, GREEN_WIRE)) items.add(block.get().asItem());
        items.add(LINKER.get());
        if (net.minecraftforge.fml.ModList.get().isLoaded("ae2")) items.add(FreightAe2.BRIDGE.get().asItem());
        return List.copyOf(items);
    }

    public static void recipes(Consumer<FinishedRecipe> provider) {
        var assembler = GTRecipeTypes.ASSEMBLER_RECIPES;
        assembler.recipeBuilder(id("dispatch_bus"))
                .inputItems(GTMachines.ITEM_IMPORT_BUS[GTValues.HV].asStack()).inputItems(CustomTags.HV_CIRCUITS, 1)
                .outputItems(SEND.get().asItem()).EUt(GTValues.VA[GTValues.HV]).duration(160).save(provider);
        assembler.recipeBuilder(id("receiving_bus"))
                .inputItems(GTMachines.ITEM_EXPORT_BUS[GTValues.HV].asStack()).inputItems(CustomTags.HV_CIRCUITS, 1)
                .outputItems(RECEIVE.get().asItem()).EUt(GTValues.VA[GTValues.HV]).duration(160).save(provider);
        assembler.recipeBuilder(id("linker"))
                .inputItems(com.gregtechceu.gtceu.common.data.GTItems.TOOL_DATA_STICK.asStack())
                .inputItems(CustomTags.HV_CIRCUITS, 1).outputItems(LINKER.get())
                .EUt(GTValues.VA[GTValues.HV]).duration(100).save(provider);
        assembler.recipeBuilder(id("console"))
                .inputItems(GTMachines.HULL[GTValues.EV].asStack()).inputItems(CustomTags.EV_CIRCUITS, 1)
                .inputItems(cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenter.WALL_DISPLAY.get().asItem())
                .outputItems(CONSOLE.get().asItem()).EUt(GTValues.VA[GTValues.EV]).duration(240).save(provider);
        assembler.recipeBuilder(id("signal_processor")).inputItems(GTMachines.HULL[GTValues.IV].asStack())
                .inputItems(CustomTags.IV_CIRCUITS, 2).inputItems(LINKER.get())
                .outputItems(PROCESSOR.get().asItem()).EUt(GTValues.VA[GTValues.IV]).duration(280).save(provider);
        assembler.recipeBuilder(id("signal_relay")).inputItems(GTMachines.HULL[GTValues.LuV].asStack())
                .inputItems(CustomTags.LuV_CIRCUITS, 2).inputItems(PROCESSOR.get().asItem())
                .outputItems(RELAY.get().asItem()).EUt(GTValues.VA[GTValues.LuV]).duration(320).save(provider);
        assembler.recipeBuilder(id("red_signal_wire")).inputItems(net.minecraft.world.item.Items.REDSTONE, 2)
                .inputItems(net.minecraft.world.item.Items.COPPER_INGOT, 2).outputItems(RED_WIRE.get().asItem(), 16)
                .EUt(GTValues.VA[GTValues.HV]).duration(80).save(provider);
        assembler.recipeBuilder(id("green_signal_wire")).inputItems(net.minecraft.world.item.Items.GREEN_DYE, 2)
                .inputItems(net.minecraft.world.item.Items.COPPER_INGOT, 2).outputItems(GREEN_WIRE.get().asItem(), 16)
                .EUt(GTValues.VA[GTValues.HV]).duration(80).save(provider);
        if (net.minecraftforge.fml.ModList.get().isLoaded("ae2")) FreightAe2.recipes(provider);
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "freight/" + name);
    }
}
