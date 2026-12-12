package cn.minerealms.ImmersiveAstra.venus;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

final class VenusStrataBiomeSource extends BiomeSource {
    static final MapCodec<VenusStrataBiomeSource> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            BiomeSource.CODEC.fieldOf("surface").forGetter(source -> source.surface),
            Biome.CODEC.fieldOf("sulfur_caverns").forGetter(source -> source.sulfurCaverns),
            Biome.CODEC.fieldOf("basalt_rifts").forGetter(source -> source.basaltRifts),
            Biome.CODEC.fieldOf("nickel_galleries").forGetter(source -> source.nickelGalleries)
    ).apply(instance, VenusStrataBiomeSource::new));

    private static final int HIGHEST_CAVE = 84;
    private static final double MINIMUM_DEPTH = 0.22;
    private final BiomeSource surface;
    private final Holder<Biome> sulfurCaverns;
    private final Holder<Biome> basaltRifts;
    private final Holder<Biome> nickelGalleries;

    VenusStrataBiomeSource(BiomeSource surface, Holder<Biome> sulfurCaverns, Holder<Biome> basaltRifts,
                           Holder<Biome> nickelGalleries) {
        this.surface = surface;
        this.sulfurCaverns = sulfurCaverns;
        this.basaltRifts = basaltRifts;
        this.nickelGalleries = nickelGalleries;
    }

    @Override protected MapCodec<? extends BiomeSource> codec() {
        return CODEC;
    }

    @Override protected Stream<Holder<Biome>> collectPossibleBiomes() {
        return Stream.concat(surface.possibleBiomes().stream(), Stream.of(sulfurCaverns, basaltRifts, nickelGalleries));
    }

    @Override public Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ, Climate.Sampler sampler) {
        int y = QuartPos.toBlock(quartY);
        if (y >= HIGHEST_CAVE) return surface.getNoiseBiome(quartX, quartY, quartZ, sampler);
        int x = QuartPos.toBlock(quartX);
        int z = QuartPos.toBlock(quartZ);
        var point = new DensityFunction.SinglePointContext(x, y, z);
        if (sampler.depth().compute(point) < MINIMUM_DEPTH) return surface.getNoiseBiome(quartX, quartY, quartZ, sampler);

        double ridge = sampler.weirdness().compute(point);
        // The nickel layer reaches above Y=20 even in valleys filled with lava.
        if (y < 40 + Mth.clamp(ridge, -1, 1) * 10) return nickelGalleries;
        var localClimate = new DensityFunction.SinglePointContext(x * 3, y, z * 3);
        double warmth = sampler.temperature().compute(localClimate);
        return warmth + ridge * 0.20 >= 0 ? sulfurCaverns : basaltRifts;
    }
}
