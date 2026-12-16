package cn.minerealms.ImmersiveAstra.elevator;

import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import java.util.*;
import java.util.function.*;

final class WarpParts {
    static final Map<String,Supplier<? extends Block>> blocks = new LinkedHashMap<>();
    static final Map<String,Supplier<? extends Item>> items = new LinkedHashMap<>();
    static final List<String> modules = List.of("thaumcraft","astralsorcery","botania","pollution","gtca","gtnn");
    static void register(BiFunction<String,Supplier<Block>,Supplier<? extends Block>> block,
                         BiFunction<String,Supplier<Item>,Supplier<? extends Item>> item){
        for(String name : List.of("warp_coil","warp_pillar","warp_cooler","warp_node")){
            var part = block.apply(name, () -> new Block(BlockBehaviour.Properties.of().strength(6,10)
                    .sound(SoundType.METAL).requiresCorrectToolForDrops()));
            blocks.put(name,part);
            items.put(name,item.apply(name,()->new BlockItem(part.get(),new Item.Properties())));
        }
        for(String name : List.of("phase_substrate","magnetic_shield_pack","phase_cartridge","raw_field_core"))
            items.put(name,item.apply(name,()->new Item(new Item.Properties())));
        for(String mod : modules)
            items.put("field_seal_"+mod,item.apply("field_seal_"+mod,()->new Item(new Item.Properties())));
    }
    static ItemStack stack(String name,int count){return new ItemStack(items.get(name).get(),count);}
    private WarpParts(){}
}
