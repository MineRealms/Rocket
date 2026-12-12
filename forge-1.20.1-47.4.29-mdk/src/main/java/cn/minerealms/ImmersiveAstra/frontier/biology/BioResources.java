package cn.minerealms.ImmersiveAstra.frontier.biology;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.civilization.Civilization;
import cn.minerealms.ImmersiveAstra.venus.VenusContent;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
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
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
public final class BioResources {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ExampleMod.MODID);
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, ExampleMod.MODID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, ExampleMod.MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ExampleMod.MODID);
    private static final DeferredRegister<RecipeSerializer<?>> RECIPES =
            DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, ExampleMod.MODID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, ExampleMod.MODID);

    private static final ResourceLocation MOTH_ID = id("mirror_moth");
    private static final TagKey<Item> SULFUR_ORES = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("forge", "ores/sulfur"));

    public static final RegistryObject<Item> SALT_SAMPLE = plain("salt_swarm_sample");
    public static final RegistryObject<Item> FAT = ITEMS.register("high_energy_biofat", BiofuelItem::new);
    public static final RegistryObject<Item> SULFUR = ITEMS.register("magic_sulfur", () -> new Item(new Item.Properties()) {
        @Override public void appendHoverText(ItemStack stack, @javax.annotation.Nullable Level level,
                                             List<Component> tooltip, TooltipFlag flag) {
            var donor = sulfurDonor(stack);
            if (donor.equals("sulfur_glider") || donor.equals("mirror_moth"))
                tooltip.add(Component.translatable("biology.immersiveastra.sulfur_source",
                        Component.translatable("entity.immersiveastra." + donor)).withStyle(ChatFormatting.GRAY));
        }
    });
    public static final RegistryObject<Item> SULFUR_DRINK = ITEMS.register("bottled_magic_sulfur", SulfurDrinkItem::new);
    public static final RegistryObject<Item> CRYSTAL = plain("crystal_bug_crystal");
    public static final RegistryObject<Item> CELL = plain("cloning_cell_sample");
    public static final RegistryObject<Item> COMPOUND = plain("universal_repair_compound");

    public static final RegistryObject<Block> CLONER = BLOCKS.register("cloning_machine",
            () -> new CloningMachineBlock(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK)));
    public static final RegistryObject<Item> CLONER_ITEM = blockItem("cloning_machine", CLONER);
    static final RegistryObject<BlockEntityType<CloningMachine>> CLONER_ENTITY = BLOCK_ENTITIES.register("cloning_machine",
            () -> BlockEntityType.Builder.of(CloningMachine::new, CLONER.get()).build(null));
    static final RegistryObject<MenuType<CloningMenu>> CLONER_MENU = MENUS.register("cloning_machine",
            () -> IForgeMenuType.create((id, inventory, buffer) -> new CloningMenu(id, inventory, null)));
    public static final RegistryObject<Block> GENERATOR = BLOCKS.register("biofuel_generator",
            () -> new BiofuelGenerator.BlockForm(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK)));
    private static final RegistryObject<Item> GENERATOR_ITEM = blockItem("biofuel_generator", GENERATOR);
    public static final RegistryObject<BlockEntityType<BiofuelGenerator>> GENERATOR_ENTITY = BLOCK_ENTITIES.register(
            "biofuel_generator", () -> BlockEntityType.Builder.of(BiofuelGenerator::new, GENERATOR.get()).build(null));

    public static final RegistryObject<EntityType<CrystalBug>> CRYSTAL_BUG = ENTITIES.register("crystal_bug",
            () -> EntityType.Builder.of(CrystalBug::new, MobCategory.CREATURE).sized(.65F, .42F)
                    .clientTrackingRange(7).build(id("crystal_bug").toString()));
    static final RegistryObject<Item> SALT_EGG = egg("salt_swarm", Civilization.SALT_SWARM, 0x9c7866, 0xf5ddd4);
    static final RegistryObject<Item> ICE_EGG = egg("ice_pack_beast", Civilization.ICE_PACK_BEAST, 0x4a6c82, 0xe8f0ee);
    static final RegistryObject<Item> CRYSTAL_EGG = egg("crystal_bug", CRYSTAL_BUG, 0x583765, 0xd595ed);
    static final RegistryObject<Item> GLIDER_EGG = egg("sulfur_glider", VenusContent.GLIDER, 0xa4612f, 0xf7ba46);
    static final RegistryObject<Item> MOTH_EGG = egg("mirror_moth", VenusContent::mirrorMoth,
            0x412f45, 0xea8cea);
    static final RegistryObject<SimpleCraftingRecipeSerializer<RepairRecipe>> REPAIR =
            RECIPES.register("repair_with_compound", () -> new SimpleCraftingRecipeSerializer<>(RepairRecipe::new));

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, path); }

    static String sulfurDonor(ItemStack stack) {
        return stack.is(SULFUR.get()) && stack.hasTag() ? stack.getTag().getString("AstraDonor") : "";
    }

    private static RegistryObject<Item> plain(String name) {
        return ITEMS.register(name, () -> new Item(new Item.Properties()));
    }

    private static RegistryObject<Item> blockItem(String name, RegistryObject<Block> block) {
        return ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
    }

    private static RegistryObject<Item> egg(String name, Supplier<? extends EntityType<? extends Mob>> entity,
                                            int shell, int spots) {
        return ITEMS.register(name + "_spawn_egg", () -> new ForgeSpawnEggItem(entity, shell, spots, new Item.Properties()));
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        BLOCK_ENTITIES.register(bus);
        RECIPES.register(bus);
        MENUS.register(bus);
        bus.addListener((EntityAttributeCreationEvent event) -> event.put(CRYSTAL_BUG.get(), CrystalBug.attributes().build()));
    }

    public static void displayItems(CreativeModeTab.Output out) {
        for (var item : List.of(SALT_SAMPLE, FAT, SULFUR, SULFUR_DRINK, CRYSTAL, CELL, COMPOUND, CLONER_ITEM, GENERATOR_ITEM,
                SALT_EGG, ICE_EGG, CRYSTAL_EGG, GLIDER_EGG, MOTH_EGG)) out.accept(item.get());
    }

    @SubscribeEvent public static void sulfurOre(LivingDropsEvent event) {
        var mob = event.getEntity();
        if (!event.isRecentlyHit() || !(mob.getType() == VenusContent.GLIDER.get()
                || MOTH_ID.equals(ForgeRegistries.ENTITY_TYPES.getKey(mob.getType())))) return;
        var player = event.getSource().getEntity();
        if (!(player instanceof net.minecraft.world.entity.player.Player) && mob.getKillCredit() == null) return;
        // Select a registered sulfur ore in the pack. The vanilla powder drops have their own loot tables.
        var tags = ForgeRegistries.ITEMS.tags();
        if (tags == null) return;
        var ore = tags.getTag(SULFUR_ORES).stream().findFirst().orElse(null);
        if (ore == null) {
            var gtOre = ResourceLocation.fromNamespaceAndPath("gtceu", "sulfur_ore");
            if (ForgeRegistries.ITEMS.containsKey(gtOre)) ore = ForgeRegistries.ITEMS.getValue(gtOre);
        }
        if (ore != null && !new ItemStack(ore).isEmpty())
            event.getDrops().add(new net.minecraft.world.entity.item.ItemEntity(mob.level(), mob.getX(), mob.getY(), mob.getZ(),
                    new ItemStack(ore)));
    }

    private BioResources() {}
}
