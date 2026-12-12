package cn.minerealms.ImmersiveAstra.lunar.village;

import cn.minerealms.ImmersiveAstra.Astra;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemNameBlockItem;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class LunarVillage {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, Astra.MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, Astra.MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, Astra.MOD_ID);

    static final DeferredHolder<Block, Block> REGOLITH_WALL = stone("rammed_lunar_regolith", Blocks.STONE);
    static final DeferredHolder<Block, Block> PAVING = stone("lunar_paving", Blocks.ANDESITE);
    static final DeferredHolder<Block, Block> ANORTHOSITE = stone("anorthosite_plaster", Blocks.STONE);
    static final DeferredHolder<Block, Block> GLOWSTONE = stone("lunar_vein_light", Blocks.SEA_LANTERN);
    static final DeferredHolder<Block, Block> SOIL = BLOCKS.register("cultivated_regolith",
            () -> new Block(BlockBehaviour.Properties.ofFullCopy(Blocks.DIRT)) {
                @Override public TriState canSustainPlant(BlockState state, BlockGetter level, BlockPos pos,
                                                         Direction side, BlockState plant) {
                    return side == Direction.UP && plant.getBlock() instanceof LunarCrop ? TriState.TRUE : TriState.FALSE;
                }
            });
    static {
        ITEMS.register("cultivated_regolith", () -> new BlockItem(SOIL.get(), new Item.Properties()));
    }

    static final DeferredHolder<net.minecraft.world.level.block.Block, LunarCrop> DUSTROOT_CROP = BLOCKS.register("dustroot_crop",
            () -> new LunarCrop(() -> LunarVillage.DUSTROOT_SEEDS.get(), BlockBehaviour.Properties.ofFullCopy(Blocks.CARROTS)));
    static final DeferredHolder<net.minecraft.world.level.block.Block, LunarCrop> SILVERMOSS_CROP = BLOCKS.register("silvermoss_crop",
            () -> new LunarCrop(() -> LunarVillage.SILVERMOSS_SPORES.get(), BlockBehaviour.Properties.ofFullCopy(Blocks.WHEAT)));
    static final DeferredHolder<Item, Item> DUSTROOT_SEEDS = ITEMS.register("dustroot_seeds",
            () -> new ItemNameBlockItem(DUSTROOT_CROP.get(), new Item.Properties()));
    static final DeferredHolder<Item, Item> SILVERMOSS_SPORES = ITEMS.register("silvermoss_spores",
            () -> new ItemNameBlockItem(SILVERMOSS_CROP.get(), new Item.Properties()));
    static final DeferredHolder<Item, Item> DUSTROOT = ITEMS.register("dustroot",
            () -> new Item(new Item.Properties().food(new FoodProperties.Builder().nutrition(4).saturationModifier(0.35f).build())));
    static final DeferredHolder<Item, Item> SILVERMOSS = ITEMS.register("silvermoss", () -> new Item(new Item.Properties()));
    static final DeferredHolder<Item, Item> PRISM = ITEMS.register("moonshade_prism", LunarCurios.Prism::new);
    static final DeferredHolder<Item, Item> WHISTLE = ITEMS.register("lunar_echo_whistle", LunarCurios.Whistle::new);
    static final DeferredHolder<Item, Item> MINERAL = ITEMS.register("singing_lunar_shard", () -> new Item(new Item.Properties()));

    public static final DeferredHolder<EntityType<?>, EntityType<LunarVillager>> VILLAGER = ENTITIES.register("lunar_villager",
            () -> EntityType.Builder.of(LunarVillager::new, MobCategory.CREATURE)
                    .sized(0.6f, 2.35f).clientTrackingRange(8).build(id("lunar_villager").toString()));
    private static final DeferredHolder<Item, Item> EGG = ITEMS.register("lunar_villager_spawn_egg",
            () -> new DeferredSpawnEggItem(VILLAGER, 0x66788d, 0xb6a4a8, new Item.Properties()));

    private static DeferredHolder<Block, Block> stone(String name, Block properties) {
        var block = BLOCKS.register(name, () -> new Block(BlockBehaviour.Properties.ofFullCopy(properties)));
        ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        bus.addListener(LunarVillage::attributes);
        bus.addListener(LunarVillage::spawnEgg);
    }

    public static void displayItems(CreativeModeTab.Output output) {
        ITEMS.getEntries().forEach(entry -> output.accept(entry.get()));
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        event.put(VILLAGER.get(), LunarVillager.attributes().build());
    }

    private static void spawnEgg(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == net.minecraft.world.item.CreativeModeTabs.SPAWN_EGGS) event.accept(EGG.get());
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, path);
    }

    private LunarVillage() {}
}
