package cn.minerealms.ImmersiveAstra.station.interior;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class HabitatFurnitureRegistration {
    private static final String ID = "immersiveastra";
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, ID);
    private static final DeferredRegister<BlockEntityType<?>> TILES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ID);
    private static final Map<HabitatFurniture.Kind, Supplier<Block>> FURNITURE = new EnumMap<>(HabitatFurniture.Kind.class);

    static {
        for (var kind : HabitatFurniture.Kind.values()) {
            var block = BLOCKS.register(kind.id, () -> HabitatFurnitureBlock.create(kind));
            FURNITURE.put(kind, block);
            ITEMS.register(kind.id, () -> new BlockItem(block.get(), new Item.Properties()));
        }
    }

    static final Supplier<Block> CHAIR = FURNITURE.get(HabitatFurniture.Kind.CHAIR);
    static final Supplier<Block> MEAL = FURNITURE.get(HabitatFurniture.Kind.MEAL);
    static final Supplier<BlockEntityType<HabitatStoragePlatform>> STORAGE = TILES.register("hab_storage",
            () -> BlockEntityType.Builder.of(HabitatStoragePlatform::new,
                    FURNITURE.get(HabitatFurniture.Kind.LOCKER).get(), FURNITURE.get(HabitatFurniture.Kind.CRATE).get()).build(null));
    static final Supplier<EntityType<HabitatSeat>> SEAT = ENTITIES.register("hab_seat",
            () -> EntityType.Builder.<HabitatSeat>of(HabitatSeat::new, MobCategory.MISC).sized(0.18F, 0.18F)
                    .noSummon().noSave().fireImmune().clientTrackingRange(8).build("immersiveastra:hab_seat"));

    private HabitatFurnitureRegistration() {}

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TILES.register(bus);
        ENTITIES.register(bus);
        bus.addListener((RegisterCapabilitiesEvent event) ->
                event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, STORAGE.get(), (tile, side) -> tile.automation));
    }
}
