package cn.minerealms.ImmersiveAstra.frontier.gear;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class FrontierGear {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ExampleMod.MODID);
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, ExampleMod.MODID);
    private static final DeferredRegister<BlockEntityType<?>> TILES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, ExampleMod.MODID);

    public static final RegistryObject<Item> HORN = ITEMS.register("veil_deer_night_horn", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> WALL_PASS = ITEMS.register("wall_pass_device", WallPassItem::new);
    public static final RegistryObject<Item> COLLECTOR = ITEMS.register("solar_energy_collector", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> LASER = ITEMS.register("solar_fire_laser", SolarLaserItem::new);
    public static final RegistryObject<Block> TURRET = BLOCKS.register("solar_fire_turret",
            () -> new SolarTurret.TurretBlock(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK)));
    static final RegistryObject<BlockEntityType<SolarTurret>> TURRET_ENTITY = TILES.register("solar_fire_turret",
            () -> BlockEntityType.Builder.of(SolarTurret::new, TURRET.get()).build(null));
    private static final RegistryObject<Item> TURRET_ITEM = ITEMS.register("solar_fire_turret",
            () -> new BlockItem(TURRET.get(), new Item.Properties()));

    public static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, path); }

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
