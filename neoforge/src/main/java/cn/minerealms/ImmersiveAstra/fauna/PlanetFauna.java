package cn.minerealms.ImmersiveAstra.fauna;

import cn.minerealms.ImmersiveAstra.Astra;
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
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class PlanetFauna {
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, Astra.MOD_ID);
    private static final ResourceKey<Level> PROXIMA = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath("gcyr", "proxima_centauri_b"));
    private static final TagKey<Biome> MEADOW = TagKey.create(Registries.BIOME, id("proxima_meadow"));
    private static final TagKey<Biome> DARK_SIDE = TagKey.create(Registries.BIOME, id("proxima_dark_side"));
    private static final TagKey<Block> MEADOW_FLOOR = TagKey.create(Registries.BLOCK, id("proxima_meadow_floor"));
    private static final TagKey<Block> DARK_SIDE_FLOOR = TagKey.create(Registries.BLOCK, id("proxima_dark_side_floor"));

    public static final DeferredHolder<EntityType<?>, EntityType<Mossback>> MOSSBACK = ENTITIES.register("mossback",
            () -> EntityType.Builder.of(Mossback::new, MobCategory.CREATURE).sized(0.96f, 0.86f)
                    .clientTrackingRange(6).build(id("mossback").toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<RedlightSkimmer>> SKIMMER = ENTITIES.register("redlight_skimmer",
            () -> EntityType.Builder.of(RedlightSkimmer::new, MobCategory.AMBIENT).sized(0.48f, 0.26f)
                    .clientTrackingRange(4).updateInterval(3).build(id("redlight_skimmer").toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<IceshellStalker>> STALKER = ENTITIES.register("iceshell_stalker",
            () -> EntityType.Builder.of(IceshellStalker::new, MobCategory.MONSTER).sized(0.86f, 0.65f)
                    .clientTrackingRange(6).build(id("iceshell_stalker").toString()));

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
        VenusFireBatVent.register(bus);
        OuterLife.register(bus);
        bus.addListener(PlanetFauna::attributes);
        bus.addListener(PlanetFauna::placements);
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        event.put(MOSSBACK.get(), Mossback.attributes().build());
        event.put(SKIMMER.get(), RedlightSkimmer.attributes().build());
        event.put(STALKER.get(), IceshellStalker.attributes().build());
    }

    private static void placements(RegisterSpawnPlacementsEvent event) {
        event.register(MOSSBACK.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                (type, level, reason, pos, random) -> checkHabitat(type, level, reason, pos, random),
                RegisterSpawnPlacementsEvent.Operation.REPLACE);
        event.register(SKIMMER.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                (type, level, reason, pos, random) -> checkHabitat(type, level, reason, pos, random),
                RegisterSpawnPlacementsEvent.Operation.REPLACE);
        event.register(STALKER.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                (type, level, reason, pos, random) -> checkHabitat(type, level, reason, pos, random),
                RegisterSpawnPlacementsEvent.Operation.REPLACE);
    }

    static boolean checkHabitat(EntityType<?> type, ServerLevelAccessor level, MobSpawnType reason,
                                BlockPos pos, RandomSource random) {
        boolean hostile = type == STALKER.get();
        if (!level.getLevel().dimension().equals(PROXIMA)
                || !level.getLevel().getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)
                || !level.getBiome(pos).is(hostile ? DARK_SIDE : MEADOW)
                || !level.getBlockState(pos.below()).is(hostile ? DARK_SIDE_FLOOR : MEADOW_FLOOR)
                || !level.getBlockState(pos).isAir() || !level.getBlockState(pos.above()).isAir()) return false;

        if (hostile && (level.getDifficulty() == Difficulty.PEACEFUL
                || level.getBrightness(LightLayer.BLOCK, pos) > 3
                || level.getLevel().getNearestPlayer(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 32, false) != null))
            return false;

        if (reason == MobSpawnType.CHUNK_GENERATION) return type == MOSSBACK.get();
        // A sole entry in a biome category otherwise wins every weighted draw.
        boolean skimmer = type == SKIMMER.get();
        if (random.nextInt(hostile ? 64 : skimmer ? 16 : 2) != 0) return false;
        int limit = hostile ? 1 : skimmer ? 3 : 6;
        int radius = hostile ? 64 : 32;
        return level.getLevel().getEntities(type, new AABB(pos).inflate(radius, 32, radius),
                entity -> entity.isAlive()).size() < limit;
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, path);
    }

    private PlanetFauna() {}
}
