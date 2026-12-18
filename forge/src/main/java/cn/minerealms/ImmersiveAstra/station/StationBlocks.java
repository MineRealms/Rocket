package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.IA;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.registries.RegistryObject;

public final class StationBlocks {
    public static final RegistryObject<Block> CASING = IA.BLOCKS.register("s0_casing",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(4, 10)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.METAL)));

    public static final RegistryObject<Item> CASING_ITEM = IA.ITEMS.register("s0_casing",
            () -> new BlockItem(CASING.get(), new Item.Properties()));

    public static final RegistryObject<Block> RIB = IA.BLOCKS.register("s0_rib",
            () -> new Block(BlockBehaviour.Properties.copy(CASING.get())));
    public static final RegistryObject<Item> RIB_ITEM = IA.ITEMS.register("s0_rib",
            () -> new BlockItem(RIB.get(), new Item.Properties()));
    public static final RegistryObject<Block> SOLAR_BASE = IA.BLOCKS.register("s0_solar_base",
            () -> new Block(BlockBehaviour.Properties.copy(CASING.get())));
    public static final RegistryObject<Item> SOLAR_BASE_ITEM = IA.ITEMS.register("s0_solar_base",
            () -> new BlockItem(SOLAR_BASE.get(), new Item.Properties()));
    public static final RegistryObject<Block> THERMAL = IA.BLOCKS.register("s0_thermal",
            () -> new Block(BlockBehaviour.Properties.copy(CASING.get())));
    public static final RegistryObject<Item> THERMAL_ITEM = IA.ITEMS.register("s0_thermal",
            () -> new BlockItem(THERMAL.get(), new Item.Properties()));
    public static final RegistryObject<Block> SHIELD = IA.BLOCKS.register("s0_shield",
            () -> new Block(BlockBehaviour.Properties.copy(CASING.get())));
    public static final RegistryObject<Item> SHIELD_ITEM = IA.ITEMS.register("s0_shield",
            () -> new BlockItem(SHIELD.get(), new Item.Properties()));
    public static final RegistryObject<Item> BLANKET = IA.ITEMS.register("s0_mli_blanket", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> STRING = IA.ITEMS.register("hv_pv_string", () -> new Item(new Item.Properties()));

    public static final RegistryObject<Block> FLOOR = IA.BLOCKS.register("s0_floor",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(4, 10)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.METAL)));

    public static final RegistryObject<Item> FLOOR_ITEM = IA.ITEMS.register("s0_floor",
            () -> new BlockItem(FLOOR.get(), new Item.Properties()));

    public static final RegistryObject<Block> WINDOW = IA.BLOCKS.register("s0_window",
            () -> new StationWindow(BlockBehaviour.Properties.copy(Blocks.GLASS)
                    .strength(3, 8)
                    .noOcclusion()
                    .requiresCorrectToolForDrops()));

    public static final RegistryObject<Item> WINDOW_ITEM = IA.ITEMS.register("s0_window",
            () -> new BlockItem(WINDOW.get(), new Item.Properties()));
    public static final RegistryObject<Block> BULKHEAD = IA.BLOCKS.register("s0_pressure_bulkhead", StationBulkhead::new);
    public static final RegistryObject<Item> BULKHEAD_ITEM = IA.ITEMS.register("s0_pressure_bulkhead",
            () -> new BlockItem(BULKHEAD.get(), new Item.Properties()));

    public static final RegistryObject<Block> LUNAR_COLLAR = IA.BLOCKS.register("s0_lunar_collar", StationLunarPort.CollarBlock::new);

    public static final RegistryObject<Item> LUNAR_COLLAR_ITEM = IA.ITEMS.register("s0_lunar_collar",
            () -> new BlockItem(LUNAR_COLLAR.get(), new Item.Properties()));

    private StationBlocks() {}

    public static void init() {}
}
