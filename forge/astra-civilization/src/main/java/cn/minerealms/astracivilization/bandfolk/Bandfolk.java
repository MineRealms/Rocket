package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcStorageLids;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.event.entity.EntityAttributeModificationEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.InterModComms;
import net.minecraftforge.fml.event.lifecycle.InterModEnqueueEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import java.util.function.ToIntBiFunction;
import java.util.function.BiPredicate;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.MissingMappingsEvent;
import net.minecraftforge.registries.RegistryObject;

@Mod(Bandfolk.ID)
public final class Bandfolk {
    public static final String ID = "bandfolk";
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, ID);
    private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(ForgeRegistries.MOB_EFFECTS, ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);
    public static final RegistryObject<Item> LEDGER = ITEMS.register("ledger", BandLedger::new);
    public static final RegistryObject<Item> HANDBOOK = ITEMS.register("handbook", CrewHandbook::new);
    public static final RegistryObject<Item> SEAL = ITEMS.register("seal", BandSeal::new);
    public static final RegistryObject<Item> RECALL_STAFF = ITEMS.register("recall_staff", CrewRecall::new);
    public static final RegistryObject<MobEffect> HIRING_RIGHT = EFFECTS.register("hiring_right",
            () -> new MobEffect(MobEffectCategory.BENEFICIAL, 0x43BD84) {});
    public static final RegistryObject<EntityType<RebelEntity>> REBEL = ENTITIES.register("rebel",
            () -> EntityType.Builder.of(RebelEntity::new, MobCategory.MONSTER).sized(0.6F, 1.95F)
                    .clientTrackingRange(8).build(ID + ":rebel"));
    public static final RegistryObject<MenuType<BandMenu>> MENU = MENUS.register("ledger", () -> IForgeMenuType.create(BandMenu::new));
    static final RegistryObject<MenuType<HandEquipmentMenu>> EQUIPMENT_MENU = MENUS.register("equipment",
            () -> IForgeMenuType.create((id, inventory, buffer) -> new HandEquipmentMenu(id, inventory, null)));
    private static final RegistryObject<CreativeModeTab> TAB = TABS.register("bandfolk", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.bandfolk")).icon(() -> LEDGER.get().getDefaultInstance())
            .displayItems((params, out) -> {
                out.accept(HANDBOOK.get());
                out.accept(LEDGER.get());
                out.accept(SEAL.get());
                out.accept(RECALL_STAFF.get());
                out.accept(RebelSites.BRICK_ITEM.get());
            })
            .build());

    public Bandfolk(FMLJavaModLoadingContext context) {
        var bus = context.getModEventBus();
        ITEMS.register(bus);
        MENUS.register(bus);
        EFFECTS.register(bus);
        ENTITIES.register(bus);
        TABS.register(bus);
        RebelSites.register(bus);
        RebelSpawns.register(bus);
        BandConfig.load();
        BandNetwork.register();
        cn.minerealms.astracivilization.storage.ResidentPose.register(ID,
                mob -> mob instanceof HandEntity hand && hand.mind != null ? hand.mind.social : null);
        bus.addListener((EntityAttributeModificationEvent event) -> {
            if (!event.has(EntityType.VILLAGER, Attributes.ATTACK_DAMAGE))
                event.add(EntityType.VILLAGER, Attributes.ATTACK_DAMAGE, 1);
        });
        bus.addListener((InterModEnqueueEvent event) -> {
            InterModComms.sendTo("astrathief", "storage_access",
                    () -> (ToIntBiFunction<ServerLevel, BlockPos>) BandfolkApi::thiefStorageAccess);
            InterModComms.sendTo("astrathief", "protected_land",
                    () -> (BiPredicate<ServerLevel, BlockPos>) VillageTerritories::protectsTerrain);
        });
        bus.addListener((EntityAttributeCreationEvent event) -> event.put(REBEL.get(), RebelEntity.attributes().build()));
        NpcStorageLids.register(MinecraftForge.EVENT_BUS);
        MinecraftForge.EVENT_BUS.addListener(Bandfolk::remapOldHand);
        MinecraftForge.EVENT_BUS.addListener(ZombieRaidGoal::keepCurrentTarget);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, HandFollow::onDamage);
        MinecraftForge.EVENT_BUS.addListener(ModCommands::register);
        MinecraftForge.EVENT_BUS.addListener(WorkshopRecipes::reload);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,
                (net.minecraftforge.event.entity.EntityMobGriefingEvent e) -> {
                    if (e.getEntity() instanceof HandEntity resident && resident.protectedResident())
                        e.setResult(net.minecraftforge.eventbus.api.Event.Result.DENY);
                });
        MinecraftForge.EVENT_BUS.addListener(CrewRecall::tick);
        MinecraftForge.EVENT_BUS.addListener(CrewRecall::stopped);
    }

    private static void remapOldHand(MissingMappingsEvent event) {
        for (var mapping : event.getMappings(Registries.ENTITY_TYPE, ID))
            if (mapping.getKey().getPath().equals("hand")) mapping.remap(EntityType.VILLAGER);
        for (var mapping : event.getMappings(Registries.ITEM, ID))
            if (mapping.getKey().getPath().equals("hand_spawn_egg")) mapping.remap(Items.VILLAGER_SPAWN_EGG);
    }
}
