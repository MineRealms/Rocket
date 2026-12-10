package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import java.util.function.Supplier;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;

public final class SiteMaterials {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, ExampleMod.MODID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ExampleMod.MODID);

    public static void register(IEventBus bus) {
        material("dense_lunar_stone", Blocks.DEEPSLATE);
        material("selenic_panel", Blocks.POLISHED_DEEPSLATE);
        material("selenoglyph_tile", Blocks.CHISELED_DEEPSLATE);
        material("mirror_mosaic", Blocks.CALCITE);
        material("mirror_mosaic_slab", () -> new SlabBlock(
                BlockBehaviour.Properties.copy(Blocks.CALCITE).requiresCorrectToolForDrops()));
        material("dense_martian_rock", Blocks.GRANITE);
        material("ferric_panel", Blocks.POLISHED_GRANITE);
        material("kiln_brick", Blocks.BRICKS);
        material("duct_grate", Blocks.POLISHED_BASALT);
        material("lunar_lightguide", () -> new Block(BlockBehaviour.Properties.copy(Blocks.CALCITE)
                .requiresCorrectToolForDrops().lightLevel(state -> 13)));
        material("fluted_lunar_pillar", () -> new RotatedPillarBlock(BlockBehaviour.Properties.copy(Blocks.DEEPSLATE)
                .requiresCorrectToolForDrops()));
        material("martian_firebrick", () -> new Block(BlockBehaviour.Properties.copy(Blocks.BRICKS)
                .requiresCorrectToolForDrops().strength(3.5f, 12.0f)));
        material("vent_louver", VentLouverBlock::new);
        material("martian_grow_lamp", () -> new Block(BlockBehaviour.Properties.copy(Blocks.BRICKS)
                .requiresCorrectToolForDrops().lightLevel(state -> 15)));
        BLOCKS.register(bus);
        ITEMS.register(bus);
    }

    private static void material(String name, Block stone) {
        material(name, () -> new Block(BlockBehaviour.Properties.copy(stone).requiresCorrectToolForDrops()));
    }

    private static void material(String name, Supplier<Block> factory) {
        var block = BLOCKS.register(name, factory);
        ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
    }

    public static void displayItems(CreativeModeTab.Output output) {
        if (ModList.get().isLoaded("gcyr")) ITEMS.getEntries().forEach(item -> output.accept(item.get()));
    }

    private SiteMaterials() {}
}
