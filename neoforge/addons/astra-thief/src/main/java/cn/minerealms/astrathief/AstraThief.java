package cn.minerealms.astrathief;

import cn.minerealms.astrathief.storage.NpcStorageLids;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.registries.DeferredHolder;

@Mod(AstraThief.ID)
public final class AstraThief {
    public static final String ID = "astrathief";
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(BuiltInRegistries.ITEM, ID);
    private static final DeferredRegister<MapCodec<? extends BiomeModifier>> BIOME_MODIFIERS =
            DeferredRegister.create(net.neoforged.neoforge.registries.NeoForgeRegistries.Keys.BIOME_MODIFIER_SERIALIZERS, ID);
    public static final DeferredHolder<EntityType<?>, EntityType<ThiefEntity>> THIEF = ENTITIES.register("thief",
            () -> EntityType.Builder.of(ThiefEntity::new, MobCategory.MONSTER).sized(0.6f, 1.95f)
                    .clientTrackingRange(8).build(id("thief").toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<ThiefEntity>> MARTIAN_THIEF = ENTITIES.register("martian_thief",
            () -> EntityType.Builder.of(ThiefEntity::new, MobCategory.MONSTER).sized(.6f, 1.95f)
                    .clientTrackingRange(8).build(id("martian_thief").toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<ThiefEntity>> VENUSIAN_THIEF = ENTITIES.register("venusian_thief",
            () -> EntityType.Builder.of(ThiefEntity::new, MobCategory.MONSTER).sized(.6f, 1.95f).fireImmune()
                    .clientTrackingRange(8).build(id("venusian_thief").toString()));
    static final DeferredHolder<Item, Item> EGG = ITEMS.register("thief_spawn_egg",
            () -> new DeferredSpawnEggItem(THIEF, 0x30342b, 0xa8835f, new Item.Properties()));
    static final DeferredHolder<Item, Item> MARTIAN_EGG = ITEMS.register("martian_thief_spawn_egg",
            () -> new DeferredSpawnEggItem(MARTIAN_THIEF, 0x954b32, 0xe4dfd1, new Item.Properties()));
    static final DeferredHolder<Item, Item> VENUSIAN_EGG = ITEMS.register("venusian_thief_spawn_egg",
            () -> new DeferredSpawnEggItem(VENUSIAN_THIEF, 0xc3893a, 0x38343a, new Item.Properties()));
    // Keep this serialized ID for data packs that refer to the original modifier.
    static final DeferredHolder<MapCodec<? extends BiomeModifier>, MapCodec<ThiefSpawn.Modifier>> SPAWN_MODIFIER =
            BIOME_MODIFIERS.register("skeleton_ratio", () -> MapCodec.unit(new ThiefSpawn.Modifier()));

    public AstraThief(net.neoforged.bus.api.IEventBus bus, ModContainer context) {
        ENTITIES.register(bus);
        ITEMS.register(bus);
        BIOME_MODIFIERS.register(bus);
        bus.addListener(AstraThief::attributes);
        bus.addListener(AstraThief::spawnPlacements);
        bus.addListener(AstraThief::creativeItems);
        bus.addListener(ThiefStorage::connectBandfolk);
        NeoForge.EVENT_BUS.addListener(ThiefValues::refreshGems);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, ThiefStorage::playerPlaced);
        NpcStorageLids.register(NeoForge.EVENT_BUS);
        context.registerConfig(ModConfig.Type.COMMON, ThiefConfig.SPEC);
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        event.put(THIEF.get(), ThiefEntity.attributes().build());
        event.put(MARTIAN_THIEF.get(), ThiefEntity.attributes().build());
        event.put(VENUSIAN_THIEF.get(), ThiefEntity.attributes().build());
    }

    private static void spawnPlacements(RegisterSpawnPlacementsEvent event) {
        for (var type : java.util.List.of(THIEF.get(), MARTIAN_THIEF.get(), VENUSIAN_THIEF.get()))
            event.register(type, net.minecraft.world.entity.SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING,
                    ThiefSpawn::canSpawn, RegisterSpawnPlacementsEvent.Operation.REPLACE);
    }

    private static void creativeItems(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) {
            event.accept(EGG.get());
            event.accept(MARTIAN_EGG.get());
            event.accept(VENUSIAN_EGG.get());
        }
    }

    public static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(ID, name);
    }
}
