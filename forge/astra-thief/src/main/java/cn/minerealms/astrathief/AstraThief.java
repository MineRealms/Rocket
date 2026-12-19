package cn.minerealms.astrathief;

import cn.minerealms.astrathief.storage.NpcStorageLids;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.common.world.BiomeModifier;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(AstraThief.ID)
public final class AstraThief {
    public static final String ID = "astrathief";
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    private static final DeferredRegister<Codec<? extends BiomeModifier>> BIOME_MODIFIERS =
            DeferredRegister.create(ForgeRegistries.Keys.BIOME_MODIFIER_SERIALIZERS, ID);
    public static final RegistryObject<EntityType<ThiefEntity>> THIEF = ENTITIES.register("thief",
            () -> EntityType.Builder.of(ThiefEntity::new, MobCategory.MONSTER).sized(0.6f, 1.95f)
                    .clientTrackingRange(8).build(id("thief").toString()));
    public static final RegistryObject<EntityType<ThiefEntity>> MARTIAN_THIEF = ENTITIES.register("martian_thief",
            () -> EntityType.Builder.of(ThiefEntity::new, MobCategory.MONSTER).sized(0.6f, 1.95f)
                    .clientTrackingRange(8).build(id("martian_thief").toString()));
    public static final RegistryObject<EntityType<ThiefEntity>> VENUSIAN_THIEF = ENTITIES.register("venusian_thief",
            () -> EntityType.Builder.of(ThiefEntity::new, MobCategory.MONSTER).sized(0.6f, 1.95f).fireImmune()
                    .clientTrackingRange(8).build(id("venusian_thief").toString()));
    static final RegistryObject<Item> EGG = ITEMS.register("thief_spawn_egg",
            () -> new ForgeSpawnEggItem(THIEF, 0x30342b, 0xa8835f, new Item.Properties()));
    static final RegistryObject<Item> MARTIAN_EGG = ITEMS.register("martian_thief_spawn_egg",
            () -> new ForgeSpawnEggItem(MARTIAN_THIEF, 0x954b32, 0xe4dfd1, new Item.Properties()));
    static final RegistryObject<Item> VENUSIAN_EGG = ITEMS.register("venusian_thief_spawn_egg",
            () -> new ForgeSpawnEggItem(VENUSIAN_THIEF, 0xc3893a, 0x38343a, new Item.Properties()));
    // Keep this serialized ID for data packs that refer to the original modifier.
    static final RegistryObject<Codec<ThiefSpawn.Modifier>> SPAWN_MODIFIER =
            BIOME_MODIFIERS.register("skeleton_ratio", () -> Codec.unit(new ThiefSpawn.Modifier()));

    public AstraThief(FMLJavaModLoadingContext context) {
        var bus = context.getModEventBus();
        ENTITIES.register(bus);
        ITEMS.register(bus);
        BIOME_MODIFIERS.register(bus);
        bus.addListener(AstraThief::attributes);
        bus.addListener(AstraThief::spawnPlacements);
        bus.addListener(AstraThief::creativeItems);
        bus.addListener(ThiefStorage::connectBandfolk);
        MinecraftForge.EVENT_BUS.addListener(ThiefValues::refreshGems);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, ThiefStorage::playerPlaced);
        NpcStorageLids.register(MinecraftForge.EVENT_BUS);
        context.registerConfig(ModConfig.Type.COMMON, ThiefConfig.SPEC);
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        event.put(THIEF.get(), ThiefEntity.attributes().build());
        event.put(MARTIAN_THIEF.get(), ThiefEntity.attributes().build());
        event.put(VENUSIAN_THIEF.get(), ThiefEntity.attributes().build());
    }

    private static void spawnPlacements(SpawnPlacementRegisterEvent event) {
        for (var type : java.util.List.of(THIEF.get(), MARTIAN_THIEF.get(), VENUSIAN_THIEF.get()))
            event.register(type, SpawnPlacements.Type.ON_GROUND, Heightmap.Types.MOTION_BLOCKING,
                    ThiefSpawn::canSpawn, SpawnPlacementRegisterEvent.Operation.REPLACE);
    }

    private static void creativeItems(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) {
            event.accept(EGG);
            event.accept(MARTIAN_EGG);
            event.accept(VENUSIAN_EGG);
        }
    }

    public static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(ID, name);
    }
}
