package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.GlassBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.registries.RegistryObject;

public final class StationBlocks {
    public static final RegistryObject<Block> CASING = ExampleMod.BLOCKS.register("s0_casing",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(4, 10)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.METAL)));

    public static final RegistryObject<Item> CASING_ITEM = ExampleMod.ITEMS.register("s0_casing",
            () -> new BlockItem(CASING.get(), new Item.Properties()));

    public static final RegistryObject<Block> FLOOR = ExampleMod.BLOCKS.register("s0_floor",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(4, 10)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.METAL)));

    public static final RegistryObject<Item> FLOOR_ITEM = ExampleMod.ITEMS.register("s0_floor",
            () -> new BlockItem(FLOOR.get(), new Item.Properties()));

    public static final RegistryObject<Block> WINDOW = ExampleMod.BLOCKS.register("s0_window",
            () -> new GlassBlock(BlockBehaviour.Properties.copy(Blocks.GLASS)
                    .strength(3, 8)
                    .noOcclusion()
                    .requiresCorrectToolForDrops()));

    public static final RegistryObject<Item> WINDOW_ITEM = ExampleMod.ITEMS.register("s0_window",
            () -> new BlockItem(WINDOW.get(), new Item.Properties()));
    public static final RegistryObject<Block> BULKHEAD = ExampleMod.BLOCKS.register("s0_pressure_bulkhead", StationBulkhead::new);
    public static final RegistryObject<Item> BULKHEAD_ITEM = ExampleMod.ITEMS.register("s0_pressure_bulkhead",
            () -> new BlockItem(BULKHEAD.get(), new Item.Properties()));

    public static final RegistryObject<Block> LUNAR_COLLAR = ExampleMod.BLOCKS.register("s0_lunar_collar", StationLunarPort.CollarBlock::new);

    public static final RegistryObject<Item> LUNAR_COLLAR_ITEM = ExampleMod.ITEMS.register("s0_lunar_collar",
            () -> new BlockItem(LUNAR_COLLAR.get(), new Item.Properties()));

    private StationBlocks() {}

    public static void init() {}
}
