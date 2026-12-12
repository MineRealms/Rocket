package cn.minerealms.ImmersiveAstra.frontier.gear;

import cn.minerealms.ImmersiveAstra.Astra;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class FrontierGear {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, Astra.MOD_ID);
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, Astra.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> TILES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Astra.MOD_ID);

    public static final DeferredHolder<Item, Item> HORN = ITEMS.register("veil_deer_night_horn", () -> new Item(new Item.Properties()));
    public static final DeferredHolder<Item, Item> WALL_PASS = ITEMS.register("wall_pass_device", WallPassItem::new);
    public static final DeferredHolder<Item, Item> COLLECTOR = ITEMS.register("solar_energy_collector", () -> new Item(new Item.Properties()));
    public static final DeferredHolder<Item, Item> LASER = ITEMS.register("solar_fire_laser", SolarLaserItem::new);
    public static final DeferredHolder<Block, Block> TURRET = BLOCKS.register("solar_fire_turret",
            () -> new SolarTurret.TurretBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.IRON_BLOCK)));
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SolarTurret>> TURRET_ENTITY = TILES.register("solar_fire_turret",
            () -> BlockEntityType.Builder.of(SolarTurret::new, TURRET.get()).build(null));
    private static final DeferredHolder<Item, Item> TURRET_ITEM = ITEMS.register("solar_fire_turret",
            () -> new BlockItem(TURRET.get(), new Item.Properties()));

    public static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, path); }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TILES.register(bus);
    }

    public static void displayItems(CreativeModeTab.Output out) {
        for (var entry : List.of(HORN, WALL_PASS, COLLECTOR, LASER, TURRET_ITEM)) out.accept(entry.get());
    }

    private FrontierGear() {}
}
