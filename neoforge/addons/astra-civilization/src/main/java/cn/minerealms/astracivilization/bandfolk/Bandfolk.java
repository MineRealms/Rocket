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
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.InterModComms;
import net.neoforged.fml.event.lifecycle.InterModEnqueueEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import java.util.function.ToIntBiFunction;
import java.util.function.BiPredicate;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.registries.DeferredHolder;

@Mod(Bandfolk.ID)
public final class Bandfolk {
    public static final String ID = "bandfolk";
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(BuiltInRegistries.ITEM, ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(BuiltInRegistries.MENU, ID);
    private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(BuiltInRegistries.MOB_EFFECT, ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);
    public static final DeferredHolder<Item, Item> LEDGER = ITEMS.register("ledger", BandLedger::new);
    public static final DeferredHolder<Item, Item> HANDBOOK = ITEMS.register("handbook", CrewHandbook::new);
    public static final DeferredHolder<Item, Item> SEAL = ITEMS.register("seal", BandSeal::new);
    public static final DeferredHolder<Item, Item> RECALL_STAFF = ITEMS.register("recall_staff", CrewRecall::new);
    public static final DeferredHolder<MobEffect, MobEffect> HIRING_RIGHT = EFFECTS.register("hiring_right",
            () -> new MobEffect(MobEffectCategory.BENEFICIAL, 0x43BD84) {});
    public static final DeferredHolder<EntityType<?>, EntityType<RebelEntity>> REBEL = ENTITIES.register("rebel",
            () -> EntityType.Builder.of(RebelEntity::new, MobCategory.MONSTER).sized(0.6F, 1.95F)
                    .clientTrackingRange(8).build(ID + ":rebel"));
    public static final DeferredHolder<MenuType<?>, MenuType<BandMenu>> MENU = MENUS.register("ledger", () -> IMenuTypeExtension.create(BandMenu::new));
    static final DeferredHolder<MenuType<?>, MenuType<HandEquipmentMenu>> EQUIPMENT_MENU = MENUS.register("equipment",
            () -> IMenuTypeExtension.create((id, inventory, buffer) -> new HandEquipmentMenu(id, inventory, null)));
    private static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("bandfolk", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.bandfolk")).icon(() -> LEDGER.get().getDefaultInstance())
            .displayItems((params, out) -> { out.accept(HANDBOOK.get()); out.accept(LEDGER.get()); out.accept(SEAL.get()); out.accept(RECALL_STAFF.get()); out.accept(RebelSites.BRICK_ITEM.get()); })
            .build());

    public Bandfolk(net.neoforged.bus.api.IEventBus bus, ModContainer context) {
        ITEMS.addAlias(net.minecraft.resources.ResourceLocation.parse("bandfolk:hand_spawn_egg"),
                net.minecraft.resources.ResourceLocation.withDefaultNamespace("villager_spawn_egg"));
        ENTITIES.addAlias(net.minecraft.resources.ResourceLocation.parse("bandfolk:hand"),
                net.minecraft.resources.ResourceLocation.withDefaultNamespace("villager"));
        ITEMS.register(bus);
        MENUS.register(bus);
        EFFECTS.register(bus);
        ENTITIES.register(bus);
        TABS.register(bus);
        RebelSites.register(bus);
        RebelSpawns.register(bus);
        BandConfig.load();
        bus.addListener(BandNetwork::register);
        cn.minerealms.astracivilization.storage.ResidentPose.register(bus, ID,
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
        NpcStorageLids.register(NeoForge.EVENT_BUS);
        NeoForge.EVENT_BUS.addListener(ZombieRaidGoal::keepCurrentTarget);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, HandFollow::onDamage);
        NeoForge.EVENT_BUS.addListener(ModCommands::register);
        NeoForge.EVENT_BUS.addListener(CrewRecall::tick);
        NeoForge.EVENT_BUS.addListener(WorkshopRecipes::reload);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,
                (net.neoforged.neoforge.event.entity.EntityMobGriefingEvent e) -> {
                    if (e.getEntity() instanceof HandEntity resident && resident.protectedResident()) e.setCanGrief(false);
                });
        NeoForge.EVENT_BUS.addListener(CrewRecall::stopped);
    }

}
