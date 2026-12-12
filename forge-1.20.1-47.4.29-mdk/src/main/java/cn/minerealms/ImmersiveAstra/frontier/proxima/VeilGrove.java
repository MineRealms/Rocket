package cn.minerealms.ImmersiveAstra.frontier.proxima;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

final class VeilGrove extends Feature<NoneFeatureConfiguration> {
    VeilGrove() { super(NoneFeatureConfiguration.CODEC); }

    @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        var level = context.level();
        var random = context.random();
        var origin = context.origin();
        if (!level.getLevel().dimension().location().equals(ResourceLocation.parse("gcyr:proxima_centauri_b"))) return false;
        String biome = level.getBiome(origin).unwrapKey().map(k -> k.location().getPath()).orElse("");
        boolean night = biome.endsWith("dark_side") || biome.endsWith("underground");
        boolean meadow = biome.endsWith("_middle");
        if (biome.endsWith("underground")) {
            // Probe a short column for cave floors rather than filling every cavity.
            for (int i = 0; i < 12 && origin.getY() > level.getMinBuildHeight()+1 && !floor(level, origin); i++)
                origin = origin.below();
        }
        if (!floor(level, origin)) return false;
        boolean tree = meadow && random.nextInt(3) != 0 && canopy(level, origin, random);
        var plant = night ? ProximaFrontier.FUNGUS.get() : ProximaFrontier.SHRUB.get();
        int placed = 0;
        for (int i = 0; i < 5; i++) {
            var base = i == 0 ? origin : origin.offset(random.nextInt(9)-4, 0, random.nextInt(9)-4);
            for (int y = 2; y >= -2; y--) {
                var p = base.above(y);
                if (!floor(level, p)) continue;
                setBlock(level, p, plant.defaultBlockState().setValue(Forage.AGE, random.nextInt(3)));
                placed++;
                break;
            }
        }
        return tree || placed > 0;
    }

    private boolean floor(WorldGenLevel level, BlockPos p) {
        return level.isEmptyBlock(p) && level.getBlockState(p.below()).is(ProximaFrontier.SOIL);
    }

    static boolean cultivate(ServerLevel level, BlockPos root, Player planter) {
        if (!level.getBlockState(root).is(ProximaFrontier.FROND.get())
                || root.getY()+9 >= level.getMaxBuildHeight()) return false;
        var soil = level.getBlockState(root.below());
        if (!soil.is(ProximaFrontier.SOIL) && !soil.is(BlockTags.DIRT)) return false;
        // Full clearance before editing. Even the largest crown stays inside this prism.
        for (var pos : BlockPos.betweenClosed(root.offset(-4,0,-4), root.offset(4,9,4))) {
            if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)
                    || !level.mayInteract(planter, pos) || (!root.equals(pos) && !level.isEmptyBlock(pos))) return false;
        }
        return canopy(level, root, level.random);
    }

    private static boolean canopy(LevelAccessor level, BlockPos p, RandomSource random) {
        int height = 5 + random.nextInt(4);
        if (p.getY()+height+1 >= level.getMaxBuildHeight()) return false;
        for (int y = 1; y <= height+1; y++) if (!level.isEmptyBlock(p.above(y))) return false;
        for (int y = 0; y <= height; y++) level.setBlock(p.above(y), ProximaFrontier.TRUNK.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        var tip = p.above(height);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            int length = random.nextInt(2)+2;
            for (int i = 1; i <= length; i++) {
                var branch = tip.relative(side, i).below(2);
                if (!level.isEmptyBlock(branch)) break;
                level.setBlock(branch, ProximaFrontier.TRUNK.get().defaultBlockState()
                        .setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, side.getAxis()), Block.UPDATE_CLIENTS);
            }
        }
        // Two overlapping whorls with asymmetrical drooping tips.
        for (int y = -2; y <= 1; y++) {
            int radius = y == -1 ? 4 : y == 1 ? 1 : 3;
            for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
                int r = x*x+z*z;
                if (r > radius*radius + random.nextInt(3)) continue;
                var leaf = tip.offset(x, y, z);
                if (level.isEmptyBlock(leaf)) level.setBlock(leaf, ProximaFrontier.FROND.get().defaultBlockState(), Block.UPDATE_CLIENTS);
                if (y == -2 && r >= 8 && random.nextInt(3) == 0 && level.isEmptyBlock(leaf.below()))
                    level.setBlock(leaf.below(), ProximaFrontier.FROND.get().defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        return true;
    }
}
