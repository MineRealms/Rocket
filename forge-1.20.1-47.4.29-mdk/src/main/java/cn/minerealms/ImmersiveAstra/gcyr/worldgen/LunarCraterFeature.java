package cn.minerealms.ImmersiveAstra.gcyr.worldgen;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

public final class LunarCraterFeature extends Feature<NoneFeatureConfiguration> {
    private static final DeferredRegister<Feature<?>> FEATURES =
            DeferredRegister.create(ForgeRegistries.FEATURES, ExampleMod.MODID);
    private static final ResourceKey<Level> MOON =
            ResourceKey.create(Registries.DIMENSION, new ResourceLocation("gcyr", "luna"));
    private static final ResourceKey<Biome> MARE =
            ResourceKey.create(Registries.BIOME, new ResourceLocation("gcyr", "lunar_mare"));
    private static final ResourceKey<Biome> PLAINS =
            ResourceKey.create(Registries.BIOME, new ResourceLocation("gcyr", "lunar_plains"));
    private static final TagKey<Block> TERRAIN = TagKey.create(Registries.BLOCK,
            new ResourceLocation(ExampleMod.MODID, "lunar_crater_terrain"));

    private static final int MIN_RADIUS = 5;
    private static final int MAX_RADIUS = 19;
    private static final double RIM_WIDTH = 0.24;
    private static final int MAX_REACH = Mth.ceil(MAX_RADIUS * (1 + RIM_WIDTH));
    private static final int CHUNK_RADIUS = Mth.positiveCeilDiv(MAX_REACH, 16);
    private static final int CRATER_SALT = 0x416C756E;

    public static void register(IEventBus bus) {
        FEATURES.register("lunar_craters", LunarCraterFeature::new);
        FEATURES.register(bus);
    }

    private LunarCraterFeature() {
        super(NoneFeatureConfiguration.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        if (!level.getLevel().dimension().equals(MOON)) {
            return false;
        }

        ChunkPos chunk = new ChunkPos(context.origin());
        List<Crater> craters = nearbyCraters(context, chunk);
        if (craters.isEmpty()) {
            return false;
        }

        boolean changed = false;
        var pos = new BlockPos.MutableBlockPos();
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) {
            for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
                int offset = 0;
                for (Crater crater : craters) {
                    int contribution = crater.heightOffset(x, z);
                    // Intersecting bowls retain the deepest cut. Rims don't fill a nearby bowl.
                    offset = offset < 0 || contribution < 0
                            ? Math.min(offset, contribution) : Math.max(offset, contribution);
                }
                if (offset != 0) {
                    changed |= shapeColumn(level, pos, x, z, offset);
                }
            }
        }
        return changed;
    }

    private static List<Crater> nearbyCraters(FeaturePlaceContext<?> context, ChunkPos chunk) {
        WorldGenLevel level = context.level();
        var biomeSource = context.chunkGenerator().getBiomeSource();
        var sampler = level.getLevel().getChunkSource().randomState().sampler();
        List<Crater> craters = new ArrayList<>();

        // Every affected chunk derives the same crater from its origin chunk. No neighboring
        // terrain is read or written, so the profile can cross chunk boundaries in any order.
        for (int cx = chunk.x - CHUNK_RADIUS; cx <= chunk.x + CHUNK_RADIUS; cx++) {
            for (int cz = chunk.z - CHUNK_RADIUS; cz <= chunk.z + CHUNK_RADIUS; cz++) {
                var random = new XoroshiroRandomSource(level.getSeed() ^ Mth.getSeed(cx, CRATER_SALT, cz));
                double roll = random.nextDouble();
                if (roll >= 1.0 / 7) {
                    continue;
                }
                int x = (cx << 4) + random.nextInt(16);
                int z = (cz << 4) + random.nextInt(16);
                int radius = MIN_RADIUS + (int) (random.nextDouble() * random.nextDouble()
                        * (MAX_RADIUS - MIN_RADIUS + 1));
                double reach = radius * (1 + RIM_WIDTH);
                if (x + reach < chunk.getMinBlockX() || x - reach > chunk.getMaxBlockX()
                        || z + reach < chunk.getMinBlockZ() || z - reach > chunk.getMaxBlockZ()) {
                    continue;
                }

                // GCYR selects the two lunar biomes by erosion, which is independent of height.
                var biome = biomeSource.getNoiseBiome(QuartPos.fromBlock(x), 0, QuartPos.fromBlock(z), sampler);
                if (biome.is(PLAINS) || (biome.is(MARE) && roll < 1.0 / 25)) {
                    double angle = random.nextDouble() * Math.PI;
                    double axisRatio = 0.85 + random.nextDouble() * 0.15;
                    craters.add(new Crater(x, z, radius, Math.cos(angle), Math.sin(angle), axisRatio));
                }
            }
        }
        return craters;
    }

    private static boolean shapeColumn(WorldGenLevel level, BlockPos.MutableBlockPos pos,
                                       int x, int z, int offset) {
        int surface = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
        int target = surface + offset;
        if (level.isOutsideBuildHeight(surface) || level.isOutsideBuildHeight(target)) {
            return false;
        }
        var material = level.getBlockState(pos.set(x, surface, z));
        if (!material.is(TERRAIN)) {
            return false;
        }

        if (offset < 0) {
            // Stop at cave roofs and any non-terrain blocks. Leave a solid floor below the cut.
            for (int y = surface - 1; y >= target; y--) {
                if (!level.getBlockState(pos.setY(y)).is(TERRAIN)) {
                    return false;
                }
            }
            for (int y = surface; y > target; y--) {
                level.setBlock(pos.setY(y), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        } else {
            for (int y = surface + 1; y <= target; y++) {
                level.setBlock(pos.setY(y), material, Block.UPDATE_CLIENTS);
            }
        }
        return true;
    }

    private record Crater(int x, int z, int radius, double cos, double sin, double axisRatio) {
        int heightOffset(int columnX, int columnZ) {
            int dx = columnX - x;
            int dz = columnZ - z;
            double major = (dx * cos + dz * sin) / radius;
            double minor = (dz * cos - dx * sin) / (radius * axisRatio);
            double distanceSquared = major * major + minor * minor;
            double bowl = Math.max(0.0, 1.0 - distanceSquared);
            double rim = Math.max(0.0, 1.0 - Math.abs(Math.sqrt(distanceSquared) - 1.0) / RIM_WIDTH);
            double depth = Math.max(2.0, radius * 0.35);
            double rimHeight = Mth.clamp(radius / 5.5, 1.0, 2.5);
            return (int) Math.round(rimHeight * rim - depth * bowl);
        }
    }
}
