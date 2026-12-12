package cn.minerealms.ImmersiveAstra.environment;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.List;

public final class HabitatBlocks {
    private static final DeferredRegister<BlockEntityType<?>> TILES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, ExampleMod.MODID);
    private static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(ForgeRegistries.MENU_TYPES, ExampleMod.MODID);
    public static final RegistryObject<MenuType<HabitatPanel>> PANEL =
            MENUS.register("habitat_panel", () -> IForgeMenuType.create(HabitatPanel::read));
    public static final RegistryObject<Block> SHELTER = regulator("habitat_regulator", HabitatController.Kind.SHELTER);
    public static final RegistryObject<Block> GREENHOUSE = regulator("habitat_greenhouse", HabitatController.Kind.GREENHOUSE);
    public static final RegistryObject<Block> OASIS = regulator("habitat_oasis", HabitatController.Kind.OASIS);
    public static final RegistryObject<Block> DISTRICT = regulator("habitat_district", HabitatController.Kind.DISTRICT);
    public static final RegistryObject<Block> PYLON = ExampleMod.BLOCKS.register("habitat_field_pylon",
            () -> new Block(properties().lightLevel(state -> 7)));
    static final RegistryObject<BlockEntityType<HabitatController>> CONTROLLER = TILES.register("habitat_controller",
            () -> BlockEntityType.Builder.of(HabitatController::new, SHELTER.get(), GREENHOUSE.get(), OASIS.get(),
                    DISTRICT.get()).build(null));

    private HabitatBlocks() {}

    public static void register(IEventBus bus) {
        TILES.register(bus);
        MENUS.register(bus);
        ExampleMod.ITEMS.register("habitat_field_pylon", () -> new BlockItem(PYLON.get(), new Item.Properties()));
    }

    public static List<Block> creative() { return List.of(SHELTER.get(), GREENHOUSE.get(), OASIS.get(), DISTRICT.get(), PYLON.get()); }

    private static RegistryObject<Block> regulator(String name, HabitatController.Kind kind) {
        RegistryObject<Block> block = ExampleMod.BLOCKS.register(name, () -> new HabitatRegulatorBlock(kind, properties()));
        ExampleMod.ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    private static BlockBehaviour.Properties properties() {
        return BlockBehaviour.Properties.of().strength(4, 9).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK);
    }
}
