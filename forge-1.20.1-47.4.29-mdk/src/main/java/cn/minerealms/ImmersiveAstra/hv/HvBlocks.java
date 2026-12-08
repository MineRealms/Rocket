package cn.minerealms.ImmersiveAstra.hv;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.registries.RegistryObject;

public final class HvBlocks {
    public static final RegistryObject<Block> PHOTOVOLTAIC_PANEL=ExampleMod.BLOCKS.register("hv_photovoltaic_panel",()->new Block(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLUE).strength(3,8).requiresCorrectToolForDrops()));
    public static final RegistryObject<Item> PHOTOVOLTAIC_PANEL_ITEM=ExampleMod.ITEMS.register("hv_photovoltaic_panel",()->new BlockItem(PHOTOVOLTAIC_PANEL.get(),new Item.Properties()));
    private HvBlocks(){}
    public static void init(){}
}
