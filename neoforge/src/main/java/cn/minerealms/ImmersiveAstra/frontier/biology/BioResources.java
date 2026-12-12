package cn.minerealms.ImmersiveAstra.frontier.biology;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.civilization.Civilization;
import cn.minerealms.ImmersiveAstra.venus.VenusContent;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class BioResources {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, Astra.MOD_ID);
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, Astra.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Astra.MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, Astra.MOD_ID);
    private static final DeferredRegister<RecipeSerializer<?>> RECIPES =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, Astra.MOD_ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, Astra.MOD_ID);

    private static final ResourceLocation MOTH_ID = id("mirror_moth");
    private static final TagKey<Item> SULFUR_ORES = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("c", "ores/sulfur"));

    public static final DeferredHolder<Item, Item> SALT_SAMPLE = plain("salt_swarm_sample");
    public static final DeferredHolder<Item, Item> FAT = ITEMS.register("high_energy_biofat", BiofuelItem::new);
    public static final DeferredHolder<Item, Item> SULFUR = ITEMS.register("magic_sulfur", () -> new Item(new Item.Properties()) {
        @Override public void appendHoverText(ItemStack stack, TooltipContext context,
                                             List<Component> tooltip, TooltipFlag flag) {
            var donor = sulfurDonor(stack);
            if (donor.equals("sulfur_glider") || donor.equals("mirror_moth"))
                tooltip.add(Component.translatable("biology.immersiveastra.sulfur_source",
                        Component.translatable("entity.immersiveastra." + donor)).withStyle(ChatFormatting.GRAY));
        }
    });
    public static final DeferredHolder<Item, Item> SULFUR_DRINK = ITEMS.register("bottled_magic_sulfur", SulfurDrinkItem::new);
    public static final DeferredHolder<Item, Item> CRYSTAL = plain("crystal_bug_crystal");
    public static final DeferredHolder<Item, Item> CELL = plain("cloning_cell_sample");
    public static final DeferredHolder<Item, Item> COMPOUND = plain("universal_repair_compound");

    public static final DeferredHolder<Block, Block> CLONER = BLOCKS.register("cloning_machine",
            () -> new CloningMachineBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.IRON_BLOCK)));
    public static final DeferredHolder<Item, Item> CLONER_ITEM = blockItem("cloning_machine", CLONER);
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CloningMachine>> CLONER_ENTITY = BLOCK_ENTITIES.register("cloning_machine",
            () -> BlockEntityType.Builder.of(CloningMachine::new, CLONER.get()).build(null));
    static final DeferredHolder<MenuType<?>, MenuType<CloningMenu>> CLONER_MENU = MENUS.register("cloning_machine",
            () -> IMenuTypeExtension.create((id, inventory, buffer) -> new CloningMenu(id, inventory, null)));
    public static final DeferredHolder<Block, Block> GENERATOR = BLOCKS.register("biofuel_generator",
            () -> new BiofuelGenerator.BlockForm(BlockBehaviour.Properties.ofFullCopy(Blocks.IRON_BLOCK)));
    private static final DeferredHolder<Item, Item> GENERATOR_ITEM = blockItem("biofuel_generator", GENERATOR);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BiofuelGenerator>> GENERATOR_ENTITY = BLOCK_ENTITIES.register(
            "biofuel_generator", () -> BlockEntityType.Builder.of(BiofuelGenerator::new, GENERATOR.get()).build(null));

    public static final DeferredHolder<EntityType<?>, EntityType<CrystalBug>> CRYSTAL_BUG = ENTITIES.register("crystal_bug",
            () -> EntityType.Builder.of(CrystalBug::new, MobCategory.CREATURE).sized(.65F, .42F)
                    .clientTrackingRange(7).build(id("crystal_bug").toString()));
    static final DeferredHolder<Item, Item> SALT_EGG = egg("salt_swarm", Civilization.SALT_SWARM, 0x9c7866, 0xf5ddd4);
    static final DeferredHolder<Item, Item> ICE_EGG = egg("ice_pack_beast", Civilization.ICE_PACK_BEAST, 0x4a6c82, 0xe8f0ee);
    static final DeferredHolder<Item, Item> CRYSTAL_EGG = egg("crystal_bug", CRYSTAL_BUG, 0x804b3a, 0x72dfcb);
    static final DeferredHolder<Item, Item> GLIDER_EGG = egg("sulfur_glider", VenusContent.GLIDER, 0xa4612f, 0xf7ba46);
    static final DeferredHolder<Item, Item> MOTH_EGG = egg("mirror_moth", VenusContent::mirrorMoth,
            0x412f45, 0xea8cea);
    static final DeferredHolder<net.minecraft.world.item.crafting.RecipeSerializer<?>, SimpleCraftingRecipeSerializer<RepairRecipe>> REPAIR =
            RECIPES.register("repair_with_compound", () -> new SimpleCraftingRecipeSerializer<>(RepairRecipe::new));

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, path); }

    static String sulfurDonor(ItemStack stack) {
        return stack.is(SULFUR.get()) && stack.has(DataComponents.CUSTOM_DATA) ? stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getString("AstraDonor") : "";
    }

    private static DeferredHolder<Item, Item> plain(String name) {
        return ITEMS.register(name, () -> new Item(new Item.Properties()));
    }

    private static DeferredHolder<Item, Item> blockItem(String name, DeferredHolder<Block, Block> block) {
        return ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
    }

    private static DeferredHolder<Item, Item> egg(String name, Supplier<? extends EntityType<? extends Mob>> entity,
                                            int shell, int spots) {
        return ITEMS.register(name + "_spawn_egg", () -> new DeferredSpawnEggItem(entity, shell, spots, new Item.Properties()));
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        BLOCK_ENTITIES.register(bus);
        RECIPES.register(bus);
        MENUS.register(bus);
        bus.addListener((net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent event) ->
                event.registerBlockEntity(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK,
                        GENERATOR_ENTITY.get(), (generator, side) -> generator.power));
        bus.addListener((EntityAttributeCreationEvent event) -> event.put(CRYSTAL_BUG.get(), CrystalBug.attributes().build()));
    }

    public static void displayItems(CreativeModeTab.Output out) {
        for (var item : List.of(SALT_SAMPLE, FAT, SULFUR, SULFUR_DRINK, CRYSTAL, CELL, COMPOUND, CLONER_ITEM, GENERATOR_ITEM,
                SALT_EGG, ICE_EGG, CRYSTAL_EGG, GLIDER_EGG, MOTH_EGG)) out.accept(item.get());
    }

    @SubscribeEvent public static void sulfurOre(LivingDropsEvent event) {
        var mob = event.getEntity();
        if (!event.isRecentlyHit() || !(mob.getType() == VenusContent.GLIDER.get()
                || MOTH_ID.equals(BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType())))) return;
        var player = event.getSource().getEntity();
        if (!(player instanceof net.minecraft.world.entity.player.Player) && mob.getKillCredit() == null) return;
        // Select a registered sulfur ore in the pack. The vanilla powder drops have their own loot tables.
        var ore = BuiltInRegistries.ITEM.getTag(SULFUR_ORES).stream().flatMap(set -> set.stream())
                .map(net.minecraft.core.Holder::value).findFirst().orElse(null);
        if (ore == null) {
            var gtOre = ResourceLocation.fromNamespaceAndPath("gtceu", "sulfur_ore");
            if (BuiltInRegistries.ITEM.containsKey(gtOre)) ore = BuiltInRegistries.ITEM.get(gtOre);
        }
        if (ore != null && !new ItemStack(ore).isEmpty())
            event.getDrops().add(new net.minecraft.world.entity.item.ItemEntity(mob.level(), mob.getX(), mob.getY(), mob.getZ(),
                    new ItemStack(ore)));
    }

    private BioResources() {}
}
