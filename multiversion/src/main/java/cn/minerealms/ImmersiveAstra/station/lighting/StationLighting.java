package cn.minerealms.ImmersiveAstra.station.lighting;

import net.minecraft.world.inventory.MenuType;
import com.gregtechceu.gtceu.common.recipe.builder.GTRecipeBuilder;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import com.gregtechceu.gtceu.api.tag.TagPrefix;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import com.gregtechceu.gtceu.api.capability.GTCapability;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class StationLighting {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("immersiveastra");
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("immersiveastra");
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "immersiveastra");
    private static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, "immersiveastra");

    public static final DeferredHolder<net.minecraft.world.level.block.Block, FixtureBlock> PANEL = fixture("station_light_panel", FixtureBlock.Shape.PANEL, 1);
    public static final DeferredHolder<net.minecraft.world.level.block.Block, FixtureBlock> INDUSTRIAL = fixture("station_light_industrial", FixtureBlock.Shape.INDUSTRIAL, 1);
    public static final DeferredHolder<net.minecraft.world.level.block.Block, FixtureBlock> STRIP_2 = fixture("station_light_strip_2", FixtureBlock.Shape.STRIP, 2);
    public static final DeferredHolder<net.minecraft.world.level.block.Block, FixtureBlock> STRIP_3 = fixture("station_light_strip_3", FixtureBlock.Shape.STRIP, 3);
    public static final DeferredHolder<net.minecraft.world.level.block.Block, FixtureBlock> STRIP_4 = fixture("station_light_strip_4", FixtureBlock.Shape.STRIP, 4);
    public static final DeferredHolder<net.minecraft.world.level.block.Block, FixtureBlock> DECK = fixture("station_light_deck", FixtureBlock.Shape.DECK, 1);

    public static final DeferredHolder<Item, Item> PANEL_ITEM = fixtureItem(PANEL);
    public static final DeferredHolder<Item, Item> INDUSTRIAL_ITEM = fixtureItem(INDUSTRIAL);
    public static final DeferredHolder<Item, Item> STRIP_2_ITEM = fixtureItem(STRIP_2);
    public static final DeferredHolder<Item, Item> STRIP_3_ITEM = fixtureItem(STRIP_3);
    public static final DeferredHolder<Item, Item> STRIP_4_ITEM = fixtureItem(STRIP_4);
    public static final DeferredHolder<Item, Item> DECK_ITEM = fixtureItem(DECK);
    public static final DeferredHolder<Item, Item> DIMMER = ITEMS.register("lighting_dimmer", DimmerItem::new);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FixtureEntity>> FIXTURE = ENTITIES.register("station_light",
            () -> BlockEntityType.Builder.of(FixtureEntity::new, PANEL.get(), INDUSTRIAL.get(), STRIP_2.get(),
                    STRIP_3.get(), STRIP_4.get(), DECK.get()).build(null));
    public static final DeferredHolder<MenuType<?>, MenuType<DimmerMenu>> DIMMER_MENU =
            MENUS.register("lighting_dimmer", () -> IMenuTypeExtension.create(DimmerMenu::read));

    private StationLighting() {}

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
        MENUS.register(bus);
        ITEMS.register(bus);
        BLOCKS.register(bus);
        bus.addListener(DimmerNetwork::register);
        bus.addListener((RegisterCapabilitiesEvent event) -> {
            event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, FIXTURE.get(), (fixture, side) -> {
                FixtureEntity root = fixture.controller();
                return root == null ? null : root.forgePower;
            });
            event.registerBlockEntity(GTCapability.CAPABILITY_ENERGY_CONTAINER, FIXTURE.get(), (fixture, side) -> {
                FixtureEntity root = fixture.controller();
                return root == null ? null : root.gregPower;
            });
        });
    }

    public static void display(CreativeModeTab.Output output) {
        output.accept(PANEL_ITEM.get());
        output.accept(INDUSTRIAL_ITEM.get());
        output.accept(STRIP_2_ITEM.get());
        output.accept(STRIP_3_ITEM.get());
        output.accept(STRIP_4_ITEM.get());
        output.accept(DECK_ITEM.get());
        output.accept(DIMMER.get());
    }

    public static boolean isMountedLight(net.minecraft.world.level.block.state.BlockState state) {
        return state.getBlock() instanceof FixtureBlock fixture && fixture.shape != FixtureBlock.Shape.DECK;
    }

    private static DeferredHolder<net.minecraft.world.level.block.Block, FixtureBlock> fixture(String id, FixtureBlock.Shape shape, int length) {
        return BLOCKS.register(id, () -> new FixtureBlock(shape, length));
    }

    private static DeferredHolder<Item, Item> fixtureItem(DeferredHolder<net.minecraft.world.level.block.Block, FixtureBlock> block) {
        return ITEMS.register(block.getId().getPath(), () -> new BlockItem(block.get(), new Item.Properties()));
    }

    public static void addRecipes(RecipeOutput output) {
        var variants = java.util.List.of(PANEL_ITEM, INDUSTRIAL_ITEM, STRIP_2_ITEM, STRIP_3_ITEM, STRIP_4_ITEM, DECK_ITEM);
        int[] lengths = {1, 1, 2, 3, 4, 1};
        for (int i = 0; i < variants.size(); i++) {
            var lamp = variants.get(i);
            GTRecipeBuilder.of(lamp.getId(), GTRecipeTypes.ASSEMBLER_RECIPES).circuitMeta(11 + i)
                    .inputItems(TagPrefix.plate, GTMaterials.Aluminium, 2 * lengths[i])
                    .inputItems(TagPrefix.wireFine, GTMaterials.Copper, 4 * lengths[i])
                    .inputItems(GTItems.EMITTER_LV.get(), lengths[i])
                    .inputFluids(GTMaterials.Glass.getFluid(144 * lengths[i]))
                    .outputItems(lamp.get()).duration(100 * lengths[i]).EUt(30).save(output);
        }
        GTRecipeBuilder.of(DIMMER.getId(), GTRecipeTypes.ASSEMBLER_RECIPES)
                .inputItems(TagPrefix.plate, GTMaterials.Aluminium, 2)
                .inputItems(GTItems.EMITTER_MV.get()).inputItems(GTItems.SENSOR_MV.get())
                .inputItems(GTItems.INTEGRATED_CIRCUIT_HV.get()).outputItems(DIMMER.get())
                .duration(200).EUt(120).save(output);
    }
}
