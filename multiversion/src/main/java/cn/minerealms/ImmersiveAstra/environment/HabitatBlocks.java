package cn.minerealms.ImmersiveAstra.environment;

import cn.minerealms.ImmersiveAstra.Astra;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.Registries;
import java.util.function.Supplier;

import java.util.List;

public final class HabitatBlocks {
    private static final DeferredRegister<BlockEntityType<?>> TILES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Astra.MOD_ID);
    private static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, Astra.MOD_ID);
    public static final java.util.function.Supplier<MenuType<HabitatPanel>> PANEL =
            MENUS.register("habitat_panel", () -> IMenuTypeExtension.create(HabitatPanel::read));
    public static final java.util.function.Supplier<Block> SHELTER = regulator("habitat_regulator", HabitatController.Kind.SHELTER);
    public static final java.util.function.Supplier<Block> GREENHOUSE = regulator("habitat_greenhouse", HabitatController.Kind.GREENHOUSE);
    public static final java.util.function.Supplier<Block> OASIS = regulator("habitat_oasis", HabitatController.Kind.OASIS);
    public static final java.util.function.Supplier<Block> DISTRICT = regulator("habitat_district", HabitatController.Kind.DISTRICT);
    public static final java.util.function.Supplier<Block> PYLON = Astra.BLOCKS.register("habitat_field_pylon",
            () -> new Block(properties().lightLevel(state -> 7)));
    static final java.util.function.Supplier<BlockEntityType<HabitatController>> CONTROLLER = TILES.register("habitat_controller",
            () -> BlockEntityType.Builder.of(HabitatController::new, SHELTER.get(), GREENHOUSE.get(), OASIS.get(),
                    DISTRICT.get()).build(null));

    private HabitatBlocks() {}

    public static void register(IEventBus bus) {
        bus.addListener(HabitatController::capabilities);
        TILES.register(bus);
        MENUS.register(bus);
        Astra.ITEMS.register("habitat_field_pylon", () -> new BlockItem(PYLON.get(), new Item.Properties()));
    }

    public static List<Block> creative() { return List.of(SHELTER.get(), GREENHOUSE.get(), OASIS.get(), DISTRICT.get(), PYLON.get()); }

    private static java.util.function.Supplier<Block> regulator(String name, HabitatController.Kind kind) {
        java.util.function.Supplier<Block> block = Astra.BLOCKS.register(name, () -> new HabitatRegulatorBlock(kind, properties()));
        Astra.ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    private static BlockBehaviour.Properties properties() {
        return BlockBehaviour.Properties.of().strength(4, 9).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK);
    }
}
