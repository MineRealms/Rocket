package cn.minerealms.ImmersiveAstra.frontier.mercury;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class MercuryFrontier {
    static final ResourceKey<Level> MERCURY = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("gcyr:mercury"));
    static final TagKey<Block> REGOLITH = TagKey.create(Registries.BLOCK, id("mercury_regolith"));
    static final TagKey<Block> FEED = TagKey.create(Registries.BLOCK, id("mercury_feed"));
    private static final TagKey<Biome> DELTAS = TagKey.create(Registries.BIOME, id("mercury_deltas"));
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ExampleMod.MODID);
    private static final List<RegistryObject<Item>> CONTENT = new ArrayList<>();

    static final RegistryObject<Block> BASALT = masonry("mercury_sintered_basalt", false, 0);
    static final RegistryObject<Block> BRICKS = masonry("mercury_pitch_bricks", false, 0);
    static final RegistryObject<Block> PLATE = masonry("mercury_cermet_plate", true, 0);
    static final RegistryObject<Block> GRID = masonry("mercury_radiator", true, 0);
    static final RegistryObject<Block> BUS = masonry("mercury_heat_bus", true, 4);
    static final RegistryObject<Block> LAMP = masonry("mercury_arc_lamp", true, 14);
    static final RegistryObject<Block> DIAL = masonry("mercury_sun_dial", true, 8);
    static final RegistryObject<Block> TILE = masonry("mercury_iridescent_tile", false, 3);
    static final RegistryObject<Block> FIN = block("mercury_cooling_fin", () -> new OreSorter(true));
    static final RegistryObject<Block> SORTER = block("mercury_ore_sorter", () -> new OreSorter(false));
    static final RegistryObject<Item> FERRULE = item("mercury_ceramic_ferrule", () -> new Item(new Item.Properties()));
    static final RegistryObject<Item> SAMPLE = item("mercury_prism_grit", () -> new Item(new Item.Properties()));

    static final RegistryObject<EntityType<DeltaMob>> CLERK =
            mob("mercury_solar_clerk", MobCategory.CREATURE, .8f, 1.65f, 0x494755, 0x66eee9);
    static final RegistryObject<EntityType<DeltaMob>> DRILL =
            mob("mercury_drill_walker", MobCategory.MONSTER, 1.4f, 1.4f, 0x6b3931, 0xff9b34);
    static final RegistryObject<EntityType<DeltaMob>> BEETLE =
            mob("mercury_scree_beetle", MobCategory.CREATURE, .62f, .44f, 0x302f3d, 0xbc8872);
    static final RegistryObject<EntityType<DeltaMob>> SPIDER =
            mob("mercury_rift_spider", MobCategory.MONSTER, .94f, .65f, 0x222437, 0xf27426);

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, path); }

    private static RegistryObject<Block> masonry(String name, boolean metal, int light) {
        return block(name, () -> new Block(Block.Properties.of().mapColor(MapColor.COLOR_GRAY)
                .sound(metal ? SoundType.METAL : SoundType.DEEPSLATE).strength(2.5f, 6f)
                .requiresCorrectToolForDrops().lightLevel(s -> light)));
    }

    private static RegistryObject<Block> block(String name, Supplier<Block> factory) {
        RegistryObject<Block> block = ExampleMod.BLOCKS.register(name, factory);
        item(name, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    private static RegistryObject<Item> item(String name, Supplier<Item> factory) {
        RegistryObject<Item> item = ExampleMod.ITEMS.register(name, factory);
        CONTENT.add(item);
        return item;
    }

    private static RegistryObject<EntityType<DeltaMob>> mob(String name, MobCategory category, float width,
                                                             float height, int base, int detail) {
        RegistryObject<EntityType<DeltaMob>> type = ENTITIES.register(name, () -> EntityType.Builder.<DeltaMob>of(DeltaMob::new, category)
                .sized(width, height).fireImmune().clientTrackingRange(7).build(id(name).toString()));
        item(name + "_spawn_egg", () -> new ForgeSpawnEggItem(type, base, detail, new Item.Properties()));
        return type;
    }

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
        bus.addListener(MercuryFrontier::attributes);
        bus.addListener(MercuryFrontier::placements);
    }

    public static void displayItems(CreativeModeTab.Output output) {
        CONTENT.forEach(it -> output.accept(it.get()));
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        event.put(CLERK.get(), DeltaMob.attributes(40, .23, 5).build());
        event.put(DRILL.get(), DeltaMob.attributes(72, .21, 8).build());
        event.put(BEETLE.get(), DeltaMob.attributes(8, .25, 1).build());
        event.put(SPIDER.get(), DeltaMob.attributes(26, .28, 4).build());
    }

    private static void placements(SpawnPlacementRegisterEvent event) {
        for (var entity : List.of(BEETLE, SPIDER)) {
            event.register(entity.get(), SpawnPlacements.Type.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    MercuryFrontier::habitat, SpawnPlacementRegisterEvent.Operation.REPLACE);
        }
    }

    private static boolean habitat(EntityType<DeltaMob> type, ServerLevelAccessor level, MobSpawnType reason,
                                   BlockPos pos, RandomSource random) {
        boolean spider = type == SPIDER.get();
        if (!level.getLevel().dimension().equals(MERCURY) || !level.getBiome(pos).is(DELTAS)
                || !level.getLevel().getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)
                || !level.getBlockState(pos.below()).is(REGOLITH) || !level.isEmptyBlock(pos)
                || !level.isEmptyBlock(pos.above())) return false;
        if (spider && (level.getDifficulty() == Difficulty.PEACEFUL || level.canSeeSky(pos)
                || level.getMaxLocalRawBrightness(pos) > 7)) return false;
        if (reason == MobSpawnType.CHUNK_GENERATION) return !spider;
        return random.nextInt(spider ? 16 : 3) == 0
                && level.getLevel().getEntities(type, new AABB(pos).inflate(32), DeltaMob::isAlive).size() < (spider ? 2 : 5);
    }

    private MercuryFrontier() {}
}
