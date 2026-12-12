package cn.minerealms.ImmersiveAstra.frontier.mercury;

import cn.minerealms.ImmersiveAstra.Astra;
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
import net.minecraft.world.entity.SpawnPlacementTypes;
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
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class MercuryFrontier {
    static final ResourceKey<Level> MERCURY = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("gcyr:mercury"));
    static final TagKey<Block> REGOLITH = TagKey.create(Registries.BLOCK, id("mercury_regolith"));
    static final TagKey<Block> FEED = TagKey.create(Registries.BLOCK, id("mercury_feed"));
    private static final TagKey<Biome> DELTAS = TagKey.create(Registries.BIOME, id("mercury_deltas"));
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, Astra.MOD_ID);
    private static final List<DeferredHolder<Item, Item>> CONTENT = new ArrayList<>();

    static final DeferredHolder<Block, Block> BASALT = masonry("mercury_sintered_basalt", false, 0);
    static final DeferredHolder<Block, Block> BRICKS = masonry("mercury_pitch_bricks", false, 0);
    static final DeferredHolder<Block, Block> PLATE = masonry("mercury_cermet_plate", true, 0);
    static final DeferredHolder<Block, Block> GRID = masonry("mercury_radiator", true, 0);
    static final DeferredHolder<Block, Block> BUS = masonry("mercury_heat_bus", true, 4);
    static final DeferredHolder<Block, Block> LAMP = masonry("mercury_arc_lamp", true, 14);
    static final DeferredHolder<Block, Block> DIAL = masonry("mercury_sun_dial", true, 8);
    static final DeferredHolder<Block, Block> TILE = masonry("mercury_iridescent_tile", false, 3);
    static final DeferredHolder<Block, Block> FIN = block("mercury_cooling_fin", () -> new OreSorter(true));
    static final DeferredHolder<Block, Block> SORTER = block("mercury_ore_sorter", () -> new OreSorter(false));
    static final DeferredHolder<Item, Item> FERRULE = item("mercury_ceramic_ferrule", () -> new Item(new Item.Properties()));
    static final DeferredHolder<Item, Item> SAMPLE = item("mercury_prism_grit", () -> new Item(new Item.Properties()));

    static final DeferredHolder<EntityType<?>, EntityType<DeltaMob>> CLERK =
            mob("mercury_solar_clerk", MobCategory.CREATURE, .8f, 1.65f, 0x494755, 0x66eee9);
    static final DeferredHolder<EntityType<?>, EntityType<DeltaMob>> DRILL =
            mob("mercury_drill_walker", MobCategory.MONSTER, 1.4f, 1.4f, 0x6b3931, 0xff9b34);
    static final DeferredHolder<EntityType<?>, EntityType<DeltaMob>> BEETLE =
            mob("mercury_scree_beetle", MobCategory.CREATURE, .62f, .44f, 0x302f3d, 0xbc8872);
    static final DeferredHolder<EntityType<?>, EntityType<DeltaMob>> SPIDER =
            mob("mercury_rift_spider", MobCategory.MONSTER, .94f, .65f, 0x222437, 0xf27426);

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, path); }

    private static DeferredHolder<Block, Block> masonry(String name, boolean metal, int light) {
        return block(name, () -> new Block(Block.Properties.of().mapColor(MapColor.COLOR_GRAY)
                .sound(metal ? SoundType.METAL : SoundType.DEEPSLATE).strength(2.5f, 6f)
                .requiresCorrectToolForDrops().lightLevel(s -> light)));
    }

    private static DeferredHolder<Block, Block> block(String name, Supplier<Block> factory) {
        DeferredHolder<Block, Block> block = Astra.BLOCKS.register(name, factory);
        item(name, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    private static DeferredHolder<Item, Item> item(String name, Supplier<Item> factory) {
        DeferredHolder<Item, Item> item = Astra.ITEMS.register(name, factory);
        CONTENT.add(item);
        return item;
    }

    private static DeferredHolder<EntityType<?>, EntityType<DeltaMob>> mob(String name, MobCategory category, float width,
                                                             float height, int base, int detail) {
        DeferredHolder<EntityType<?>, EntityType<DeltaMob>> type = ENTITIES.register(name, () -> EntityType.Builder.<DeltaMob>of(DeltaMob::new, category)
                .sized(width, height).fireImmune().clientTrackingRange(7).build(id(name).toString()));
        item(name + "_spawn_egg", () -> new DeferredSpawnEggItem(type, base, detail, new Item.Properties()));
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

    private static void placements(RegisterSpawnPlacementsEvent event) {
        for (var entity : List.of(BEETLE, SPIDER)) {
            event.register(entity.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    MercuryFrontier::habitat, RegisterSpawnPlacementsEvent.Operation.REPLACE);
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
