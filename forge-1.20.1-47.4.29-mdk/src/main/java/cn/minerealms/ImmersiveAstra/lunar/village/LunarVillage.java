package cn.minerealms.ImmersiveAstra.lunar.village;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.common.IPlantable;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class LunarVillage {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, ExampleMod.MODID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ExampleMod.MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ExampleMod.MODID);

    static final RegistryObject<Block> REGOLITH_WALL = stone("rammed_lunar_regolith", Blocks.STONE);
    static final RegistryObject<Block> PAVING = stone("lunar_paving", Blocks.ANDESITE);
    static final RegistryObject<Block> ANORTHOSITE = stone("anorthosite_plaster", Blocks.STONE);
    static final RegistryObject<Block> GLOWSTONE = stone("lunar_vein_light", Blocks.SEA_LANTERN);
    static final RegistryObject<Block> SOIL = BLOCKS.register("cultivated_regolith",
            () -> new Block(BlockBehaviour.Properties.copy(Blocks.DIRT)) {
                @Override public boolean canSustainPlant(BlockState state, BlockGetter level, BlockPos pos,
                                                         Direction side, IPlantable plant) {
                    return side == Direction.UP && plant instanceof LunarCrop;
                }
            });
    static {
        ITEMS.register("cultivated_regolith", () -> new BlockItem(SOIL.get(), new Item.Properties()));
    }

    static final RegistryObject<LunarCrop> DUSTROOT_CROP = BLOCKS.register("dustroot_crop",
            () -> new LunarCrop(() -> LunarVillage.DUSTROOT_SEEDS.get(), BlockBehaviour.Properties.copy(Blocks.CARROTS)));
    static final RegistryObject<LunarCrop> SILVERMOSS_CROP = BLOCKS.register("silvermoss_crop",
            () -> new LunarCrop(() -> LunarVillage.SILVERMOSS_SPORES.get(), BlockBehaviour.Properties.copy(Blocks.WHEAT)));
    static final RegistryObject<Item> DUSTROOT_SEEDS = ITEMS.register("dustroot_seeds",
            () -> new ItemNameBlockItem(DUSTROOT_CROP.get(), new Item.Properties()));
    static final RegistryObject<Item> SILVERMOSS_SPORES = ITEMS.register("silvermoss_spores",
            () -> new ItemNameBlockItem(SILVERMOSS_CROP.get(), new Item.Properties()));
    static final RegistryObject<Item> DUSTROOT = ITEMS.register("dustroot",
            () -> new Item(new Item.Properties().food(new FoodProperties.Builder().nutrition(4).saturationMod(0.35f).build())));
    static final RegistryObject<Item> SILVERMOSS = ITEMS.register("silvermoss", () -> new Item(new Item.Properties()));
    static final RegistryObject<Item> PRISM = ITEMS.register("moonshade_prism", LunarCurios.Prism::new);
    static final RegistryObject<Item> WHISTLE = ITEMS.register("lunar_echo_whistle", LunarCurios.Whistle::new);
    static final RegistryObject<Item> MINERAL = ITEMS.register("singing_lunar_shard", () -> new Item(new Item.Properties()));

    public static final RegistryObject<EntityType<LunarVillager>> VILLAGER = ENTITIES.register("lunar_villager",
            () -> EntityType.Builder.of(LunarVillager::new, MobCategory.CREATURE)
                    .sized(0.6f, 2.35f).clientTrackingRange(8).build(id("lunar_villager").toString()));
    private static final RegistryObject<Item> EGG = ITEMS.register("lunar_villager_spawn_egg",
            () -> new ForgeSpawnEggItem(VILLAGER, 0x66788d, 0xb6a4a8, new Item.Properties()));

    private static RegistryObject<Block> stone(String name, Block properties) {
        var block = BLOCKS.register(name, () -> new Block(BlockBehaviour.Properties.copy(properties)));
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
        if (event.getTabKey() == net.minecraft.world.item.CreativeModeTabs.SPAWN_EGGS) event.accept(EGG);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, path);
    }

    private LunarVillage() {}
}
