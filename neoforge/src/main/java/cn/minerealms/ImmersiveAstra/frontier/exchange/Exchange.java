package cn.minerealms.ImmersiveAstra.frontier.exchange;

import cn.minerealms.ImmersiveAstra.Astra;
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
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.List;

public final class Exchange {
    static final ResourceLocation MARS = ResourceLocation.parse("gcyr:mars");
    static final ResourceLocation CERES = id("ceres");
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(BuiltInRegistries.BLOCK, Astra.MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(BuiltInRegistries.ITEM, Astra.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> TILES = DeferredRegister.create(BuiltInRegistries.BLOCK_ENTITY_TYPE, Astra.MOD_ID);
    private static final DeferredRegister<EntityType<?>> MOBS = DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, Astra.MOD_ID);
    private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(BuiltInRegistries.MOB_EFFECT, Astra.MOD_ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(BuiltInRegistries.MENU, Astra.MOD_ID);
    public static final DeferredHolder<MenuType<?>, MenuType<ExchangeMenu>> MENU = MENUS.register("exchange_storage",
            () -> IMenuTypeExtension.create(ExchangeMenu::new));

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, path); }

    static BlockBehaviour.Properties stone() {
        float hardness = Blocks.OBSIDIAN.defaultDestroyTime() * 100;
        return BlockBehaviour.Properties.ofFullCopy(Blocks.QUARTZ_BRICKS).strength(hardness, 1200)
                .pushReaction(PushReaction.BLOCK);
    }

    public static final DeferredHolder<Block, Block> WHITE_BRICKS = BLOCKS.register("exchange_white_bricks", () -> new Block(stone()));
    static final DeferredHolder<Block, Block> CORE = BLOCKS.register("exchange_core", ExchangeSite.Core::new);
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ExchangeSite.Marker>> MARKER = TILES.register("exchange_core",
            () -> BlockEntityType.Builder.of(ExchangeSite.Marker::new, CORE.get()).build(null));
    static final DeferredHolder<Block, Block> DESK = terminal("exchange_key_chest");
    static final DeferredHolder<Block, Block> VAULT = terminal("exchange_vault");
    static final DeferredHolder<Block, Block> LIFT = terminal("exchange_lift");
    static final DeferredHolder<Block, Block> DRAW = terminal("exchange_lottery");
    private static DeferredHolder<Block, Block> terminal(String name) { return BLOCKS.register(name, ExchangeTerminal::new); }
    static final DeferredHolder<Item, Item> BRICK_ITEM = ITEMS.register("exchange_white_bricks",
            () -> new BlockItem(WHITE_BRICKS.get(), new Item.Properties()));
    static final DeferredHolder<Item, Item> KEY = ITEMS.register("exchange_key", () -> new Item(new Item.Properties().stacksTo(1)));

    public static final DeferredHolder<MobEffect, MobEffect> WANTED = EFFECTS.register("interstellar_wanted",
            () -> new MobEffect(MobEffectCategory.HARMFUL, 0xc93429) {
                @Override public void fillEffectCures(java.util.Set<net.neoforged.neoforge.common.EffectCure> cures,
                        net.minecraft.world.effect.MobEffectInstance effect) {}
            });

    public static final DeferredHolder<EntityType<?>, EntityType<ExchangeMerchant>> TRADER = merchant("interstellar_trader");
    public static final DeferredHolder<EntityType<?>, EntityType<ExchangeMerchant>> BROKER = merchant("ceres_black_marketeer");
    public static final DeferredHolder<EntityType<?>, EntityType<ExchangeGuard>> GUARD = MOBS.register("exchange_guard",
            () -> EntityType.Builder.of(ExchangeGuard::new, MobCategory.CREATURE).sized(.67f, 1.9f)
                    .clientTrackingRange(9).build(id("exchange_guard").toString()));
    private static DeferredHolder<EntityType<?>, EntityType<ExchangeMerchant>> merchant(String name) {
        return MOBS.register(name, () -> EntityType.Builder.of(ExchangeMerchant::new, MobCategory.CREATURE)
                .sized(.65f, 1.87f).clientTrackingRange(9).build(id(name).toString()));
    }
    private static final List<DeferredHolder<Item, Item>> EGGS = List.of(egg(TRADER, 0x287c79, 0xfcd36d),
            egg(GUARD, 0x293348, 0xc24441), egg(BROKER, 0x322542, 0xb5ed75));
    private static DeferredHolder<Item, Item> egg(DeferredHolder<EntityType<?>, ? extends EntityType<? extends net.minecraft.world.entity.Mob>> mob,
                                             int base, int spot) {
        return ITEMS.register(mob.getId().getPath() + "_spawn_egg",
                () -> new DeferredSpawnEggItem(mob, base, spot, new Item.Properties()));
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
