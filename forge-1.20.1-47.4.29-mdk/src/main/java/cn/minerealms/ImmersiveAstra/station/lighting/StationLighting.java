package cn.minerealms.ImmersiveAstra.station.lighting;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class StationLighting {
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, ExampleMod.MODID);
    private static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(ForgeRegistries.MENU_TYPES, ExampleMod.MODID);

    public static final RegistryObject<FixtureBlock> PANEL = fixture("station_light_panel", FixtureBlock.Shape.PANEL, 1);
    public static final RegistryObject<FixtureBlock> INDUSTRIAL = fixture("station_light_industrial", FixtureBlock.Shape.INDUSTRIAL, 1);
    public static final RegistryObject<FixtureBlock> STRIP_2 = fixture("station_light_strip_2", FixtureBlock.Shape.STRIP, 2);
    public static final RegistryObject<FixtureBlock> STRIP_3 = fixture("station_light_strip_3", FixtureBlock.Shape.STRIP, 3);
    public static final RegistryObject<FixtureBlock> STRIP_4 = fixture("station_light_strip_4", FixtureBlock.Shape.STRIP, 4);
    public static final RegistryObject<FixtureBlock> DECK = fixture("station_light_deck", FixtureBlock.Shape.DECK, 1);

    public static final RegistryObject<Item> PANEL_ITEM = fixtureItem(PANEL);
    public static final RegistryObject<Item> INDUSTRIAL_ITEM = fixtureItem(INDUSTRIAL);
    public static final RegistryObject<Item> STRIP_2_ITEM = fixtureItem(STRIP_2);
    public static final RegistryObject<Item> STRIP_3_ITEM = fixtureItem(STRIP_3);
    public static final RegistryObject<Item> STRIP_4_ITEM = fixtureItem(STRIP_4);
    public static final RegistryObject<Item> DECK_ITEM = fixtureItem(DECK);
    public static final RegistryObject<Item> DIMMER = ExampleMod.ITEMS.register("lighting_dimmer", DimmerItem::new);
    public static final RegistryObject<BlockEntityType<FixtureEntity>> FIXTURE = ENTITIES.register("station_light",
            () -> BlockEntityType.Builder.of(FixtureEntity::new, PANEL.get(), INDUSTRIAL.get(), STRIP_2.get(),
                    STRIP_3.get(), STRIP_4.get(), DECK.get()).build(null));
    public static final RegistryObject<MenuType<DimmerMenu>> DIMMER_MENU =
            MENUS.register("lighting_dimmer", () -> IForgeMenuType.create(DimmerMenu::read));

    private StationLighting() {}

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
        MENUS.register(bus);
        DimmerNetwork.register();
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

    private static RegistryObject<FixtureBlock> fixture(String id, FixtureBlock.Shape shape, int length) {
        return ExampleMod.BLOCKS.register(id, () -> new FixtureBlock(shape, length));
    }

    private static RegistryObject<Item> fixtureItem(RegistryObject<FixtureBlock> block) {
        return ExampleMod.ITEMS.register(block.getId().getPath(), () -> new BlockItem(block.get(), new Item.Properties()));
    }
}
