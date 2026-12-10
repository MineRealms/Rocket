package cn.minerealms.ImmersiveAstra.bandfolk;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(Bandfolk.ID)
public final class Bandfolk {
    public static final String ID = "bandfolk";
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);
    public static final RegistryObject<EntityType<HandEntity>> HAND = ENTITIES.register("hand", () ->
            EntityType.Builder.of(HandEntity::new, MobCategory.CREATURE).sized(0.6F, 1.95F).build(ID + ":hand"));
    public static final RegistryObject<Item> LEDGER = ITEMS.register("ledger", BandLedger::new);
    public static final RegistryObject<Item> SEAL = ITEMS.register("seal", BandSeal::new);
    public static final RegistryObject<Item> HAND_EGG = ITEMS.register("hand_spawn_egg", () ->
            new ForgeSpawnEggItem(HAND, 0x664632, 0xD9C592, new Item.Properties()));
    public static final RegistryObject<MenuType<BandMenu>> MENU = MENUS.register("ledger", () -> IForgeMenuType.create(BandMenu::new));
    private static final RegistryObject<CreativeModeTab> TAB = TABS.register("bandfolk", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.bandfolk")).icon(() -> LEDGER.get().getDefaultInstance())
            .displayItems((params, out) -> { out.accept(LEDGER.get()); out.accept(SEAL.get()); out.accept(HAND_EGG.get()); })
            .build());

    public Bandfolk(FMLJavaModLoadingContext context) {
        var bus = context.getModEventBus();
        ENTITIES.register(bus);
        ITEMS.register(bus);
        MENUS.register(bus);
        TABS.register(bus);
        BandConfig.load();
        bus.addListener((EntityAttributeCreationEvent event) -> event.put(HAND.get(), HandEntity.attributes().build()));
        bus.addListener(HandEntity::registerSpawns);
        MinecraftForge.EVENT_BUS.addListener(ModCommands::register);
    }
}
