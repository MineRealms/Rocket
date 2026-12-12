package cn.minerealms.ImmersiveAstra.venus;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

final class VenusCaveFeature extends Feature<VenusCaveFeature.Config> {
    static final TagKey<Block> HOST = TagKey.create(Registries.BLOCK, VenusContent.id("venus_ore_host"));
    private static final int SCAN_DOWN = 19;

    record Config(Style style, boolean relicCache) implements FeatureConfiguration {
        static final Codec<Config> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Style.CODEC.fieldOf("style").forGetter(Config::style),
                Codec.BOOL.optionalFieldOf("relic_cache", false).forGetter(Config::relicCache)
        ).apply(instance, Config::new));
    }

    enum Style implements StringRepresentable {
        SULFUR("sulfur", "venus_sulfur_caverns", Blocks.CALCITE, Blocks.YELLOW_TERRACOTTA,
                Blocks.ORANGE_STAINED_GLASS, Blocks.CUT_SANDSTONE, Blocks.OCHRE_FROGLIGHT, Blocks.YELLOW_STAINED_GLASS),
        BASALT("basalt", "venus_basalt_rifts", Blocks.BASALT, Blocks.BLACKSTONE,
                Blocks.DRIPSTONE_BLOCK, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.PEARLESCENT_FROGLIGHT, Blocks.GRAY_STAINED_GLASS),
        NICKEL("nickel", "venus_nickel_galleries", Blocks.TUFF, Blocks.CALCITE,
                Blocks.DEEPSLATE, Blocks.WEATHERED_CUT_COPPER, Blocks.VERDANT_FROGLIGHT, Blocks.CYAN_STAINED_GLASS);

        static final Codec<Style> CODEC = StringRepresentable.fromEnum(Style::values);

        final String name;
        final ResourceKey<Biome> biome;
        final Block floor;
        final Block matrix;
        final Block formation;
        final Block brick;
        final Block lamp;
        final Block glass;

        Style(String name, String biomePath, Block floor, Block matrix, Block formation, Block brick, Block lamp, Block glass) {
            this.name = name;
            this.biome = ResourceKey.create(Registries.BIOME, VenusContent.id(biomePath));
            this.floor = floor;
            this.matrix = matrix;
            this.formation = formation;
            this.brick = brick;
            this.lamp = lamp;
            this.glass = glass;
        }

        @Override public String getSerializedName() {
            return name;
        }
    }

    VenusCaveFeature() {
        super(Config.CODEC);
    }

    @Override public boolean place(FeaturePlaceContext<Config> context) {
        var level = context.level();
        var config = context.config();
        var style = config.style();
        var origin = context.origin();
        var foot = findFloor(level, origin, style);
        if (config.relicCache()) {
            if (foot != null && placeCache(level, foot, style, context.random().nextLong())) return true;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                var nearby = findFloor(level, origin.relative(side, 3), style);
                if (nearby != null && placeCache(level, nearby, style, context.random().nextLong())) return true;
            }
            return false;
        }
        if (foot == null) return false;

        var random = context.random();
        setBlock(level, foot.below(), style.floor.defaultBlockState());
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var edge = foot.relative(side);
            if (naturalFloor(level, edge)) {
                setBlock(level, edge.below(), style.matrix.defaultBlockState());
                if (random.nextInt(3) == 0) {
                    setBlock(level, edge, style.formation.defaultBlockState());
                    if (style == Style.BASALT && level.isEmptyBlock(edge.above(2)) && random.nextBoolean())
                        setBlock(level, edge.above(), style.formation.defaultBlockState());
                }
            }
        }
        if (style != Style.BASALT && random.nextInt(4) == 0) {
            setBlock(level, foot.below(), style.lamp.defaultBlockState());
            setBlock(level, foot, style.glass.defaultBlockState());
        }
        return true;
    }

    private static BlockPos findFloor(WorldGenLevel level, BlockPos origin, Style style) {
        int bottom = Math.max(22, origin.getY() - SCAN_DOWN);
        var cursor = origin.mutable();
        for (int y = origin.getY(); y >= bottom; y--) {
            cursor.setY(y);
            if (naturalFloor(level, cursor) && level.getBiome(cursor).is(style.biome)) return cursor.immutable();
        }
        return null;
    }

    private boolean placeCache(WorldGenLevel level, BlockPos foot, Style style, long seed) {
        Direction entrance = null;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (naturalFloor(level, foot.relative(side))) {
                entrance = side;
                break;
            }
        }
        if (entrance == null) return false;
        var barrel = Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP);
        setBlock(level, foot, barrel);
        if (!(level.getBlockEntity(foot) instanceof RandomizableContainerBlockEntity storage)) return false;
        storage.setLootTable(net.minecraft.resources.ResourceKey.create(Registries.LOOT_TABLE, VenusContent.id("chests/venus_" + style.name + "_relic_cache")), seed);
        setBlock(level, foot.below(), style.brick.defaultBlockState());
        boolean marked = false;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (side == entrance) continue;
            var shoulder = foot.relative(side);
            if (!naturalFloor(level, shoulder)) continue;
            setBlock(level, shoulder.below(), style.brick.defaultBlockState());
            if (!marked) {
                setBlock(level, shoulder, style.brick.defaultBlockState());
                setBlock(level, shoulder.above(), style.lamp.defaultBlockState());
                marked = true;
            }
        }
        return true;
    }

    private static boolean naturalFloor(WorldGenLevel level, BlockPos foot) {
        return level.getBlockState(foot.below()).is(HOST) && level.isEmptyBlock(foot) && level.isEmptyBlock(foot.above());
    }
}
