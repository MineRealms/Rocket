package cn.minerealms.ImmersiveAstra.frontier.exchange;

import cn.minerealms.ImmersiveAstra.IA;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.*;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.*;

import java.util.List;

public final class Exchange {
    static final ResourceLocation MARS = ResourceLocation.parse("gcyr:mars");
    static final ResourceLocation CERES = id("ceres");
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, IA.MODID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, IA.MODID);
    private static final DeferredRegister<BlockEntityType<?>> TILES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, IA.MODID);
    private static final DeferredRegister<EntityType<?>> MOBS = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, IA.MODID);
    private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(ForgeRegistries.MOB_EFFECTS, IA.MODID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, IA.MODID);
    public static final RegistryObject<MenuType<ExchangeMenu>> MENU = MENUS.register("exchange_storage",
            () -> IForgeMenuType.create(ExchangeMenu::new));

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(IA.MODID, path); }

    static BlockBehaviour.Properties stone() {
        float hardness = Blocks.OBSIDIAN.defaultDestroyTime() * 100;
        return BlockBehaviour.Properties.copy(Blocks.QUARTZ_BRICKS).strength(hardness, 1200)
                .pushReaction(PushReaction.BLOCK);
    }

    public static final RegistryObject<Block> WHITE_BRICKS = BLOCKS.register("exchange_white_bricks", () -> new Block(stone()));
    static final RegistryObject<Block> CORE = BLOCKS.register("exchange_core", ExchangeSite.Core::new);
    static final RegistryObject<BlockEntityType<ExchangeSite.Marker>> MARKER = TILES.register("exchange_core",
            () -> BlockEntityType.Builder.of(ExchangeSite.Marker::new, CORE.get()).build(null));
    static final RegistryObject<Block> DESK = terminal("exchange_key_chest");
    static final RegistryObject<Block> VAULT = terminal("exchange_vault");
    static final RegistryObject<Block> LIFT = terminal("exchange_lift");
    static final RegistryObject<Block> DRAW = terminal("exchange_lottery");
    private static RegistryObject<Block> terminal(String name) { return BLOCKS.register(name, ExchangeTerminal::new); }
    static final RegistryObject<Item> BRICK_ITEM = ITEMS.register("exchange_white_bricks",
            () -> new BlockItem(WHITE_BRICKS.get(), new Item.Properties()));
    static final RegistryObject<Item> KEY = ITEMS.register("exchange_key", () -> new Item(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<MobEffect> WANTED = EFFECTS.register("interstellar_wanted",
            () -> new MobEffect(MobEffectCategory.HARMFUL, 0xc93429) {
                @Override public List<ItemStack> getCurativeItems() { return List.of(); }
            });

    public static final RegistryObject<EntityType<ExchangeMerchant>> TRADER = merchant("interstellar_trader");
    public static final RegistryObject<EntityType<ExchangeMerchant>> BROKER = merchant("ceres_black_marketeer");
    public static final RegistryObject<EntityType<ExchangeGuard>> GUARD = MOBS.register("exchange_guard",
            () -> EntityType.Builder.of(ExchangeGuard::new, MobCategory.CREATURE).sized(.67f, 1.9f)
                    .clientTrackingRange(9).build(id("exchange_guard").toString()));
    private static RegistryObject<EntityType<ExchangeMerchant>> merchant(String name) {
        return MOBS.register(name, () -> EntityType.Builder.of(ExchangeMerchant::new, MobCategory.CREATURE)
                .sized(.65f, 1.87f).clientTrackingRange(9).build(id(name).toString()));
    }
    private static final List<RegistryObject<Item>> EGGS = List.of(egg(TRADER, 0x287c79, 0xfcd36d),
            egg(GUARD, 0x293348, 0xc24441), egg(BROKER, 0x322542, 0xb5ed75));
    private static RegistryObject<Item> egg(RegistryObject<? extends EntityType<? extends net.minecraft.world.entity.Mob>> mob,
                                             int base, int spot) {
        return ITEMS.register(mob.getId().getPath() + "_spawn_egg",
                () -> new ForgeSpawnEggItem(mob, base, spot, new Item.Properties()));
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        TILES.register(bus);
        ITEMS.register(bus);
        MOBS.register(bus);
        EFFECTS.register(bus);
        MENUS.register(bus);
        bus.addListener((EntityAttributeCreationEvent event) -> {
            event.put(TRADER.get(), ExchangeMerchant.attributes().build());
            event.put(BROKER.get(), ExchangeMerchant.attributes().build());
            event.put(GUARD.get(), ExchangeGuard.attributes().build());
        });
    }

    public static void displayItems(CreativeModeTab.Output output) {
        output.accept(BRICK_ITEM.get());
        output.accept(KEY.get());
        EGGS.forEach(egg -> output.accept(egg.get()));
    }
}
