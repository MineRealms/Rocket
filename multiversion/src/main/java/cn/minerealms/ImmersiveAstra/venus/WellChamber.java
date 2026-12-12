package cn.minerealms.ImmersiveAstra.venus;

import static cn.minerealms.ImmersiveAstra.venus.DeepVenus.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

final class WellChamber extends Feature<NoneFeatureConfiguration> {
    WellChamber() { super(NoneFeatureConfiguration.CODEC); }

    @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        var level = context.level();
        if (!level.getLevel().dimension().equals(VenusContent.VENUS)) return false;
        var origin = context.origin();
        // Keep all edits in the decorating chunk, even when the cave mouth is off centre.
        var center = new BlockPos((origin.getX() & ~15) + 8, origin.getY(), (origin.getZ() & ~15) + 8);
        for (int y = origin.getY(); y >= Math.max(23, origin.getY() - 22); y--) {
            var pos = center.atY(y);
            var biome = level.getBiome(pos);
            if (!VenusUnderground.isCave(biome)) continue;
            for (var side : Direction.Plane.HORIZONTAL) {
                var mouth = pos.relative(side, 6);
                if (!level.isEmptyBlock(mouth) || !level.isEmptyBlock(mouth.above())
                        || !level.getBlockState(mouth.below()).is(VenusCaveFeature.HOST)) continue;
                if (!fits(level, pos)) break;
                var kind = biome.is(VenusCaveFeature.Style.SULFUR.biome) ? SURVEY.get()
                        : biome.is(VenusCaveFeature.Style.BASALT.biome) ? CHOIR.get() : ALTAR.get();
                build(level, pos, kind);
                return true;
            }
        }
        return false;
    }

    private static boolean fits(WorldGenLevel level, BlockPos center) {
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-6,-1,-6), center.offset(6,5,6))) {
            var state = level.getBlockState(pos);
            if (!state.isAir() && !state.is(VenusCaveFeature.HOST)) return false;
        }
        return true;
    }

    static void build(LevelAccessor level, BlockPos center, Block site) {
        Block light = LIGHT.get(), tile = TILE.get(), band = BAND.get();
        boolean survey = site == SURVEY.get();
        boolean choir = site == CHOIR.get();
        Block accent = survey ? GLASS.get() : choir ? CHANT.get() : CONDUIT.get();
        for (int x=-6; x<=6; x++) {
            for (int z=-6; z<=6; z++) {
                int a = Math.abs(x), b = Math.abs(z);
                int edge = Math.max(a,b), across = Math.min(a,b);
                boolean arch = edge == 6 && across <= 1;
                boolean pillar = a == 4 && b == 4;
                for (int y=-1; y<=5; y++) {
                    Block material = Blocks.AIR;
                    if (y == -1) {
                        material = edge == 3 ? band : tile;
                        if (across == 0 && edge < 3) material = accent;
                        if ((edge == 3 && across == 3) || (edge == 5 && across == 0)) material = light;
                    } else if (y == 5) {
                        material = edge == 2 ? light : edge == 3 ? band : tile;
                    } else if (pillar || (edge == 6 && (!arch || y >= 3))) {
                        material = y == 0 || y == 3 ? band : tile;
                        if ((pillar && y == 2) || (edge == 6 && y == 3 && across == 0)) material = light;
                        if ((pillar && y == 1) || (edge == 6 && across == 2 && y < 3)) material = accent;
                        if (y == 4 && across == 0) material = accent;
                    } else if (y == 4 && (a == 4 || b == 4)) material = band;
                    else if (y == 4 && edge == 2 && across == 2) material = accent;
                    else if (edge == 5 && across >= 3 && y < 2) material = y == 1 ? band : tile;
                    else if (survey && edge == 3 && across == 2 && y < 2) material = y == 0 ? tile : accent;
                    else if (choir && edge == 3 && across == 3 && (y == 4 || y == 3)) material = accent;
                    else if (!survey && !choir && edge == 5 && across == 2 && y <= 3) material = accent;
                    level.setBlock(center.offset(x,y,z), material.defaultBlockState(), 2);
                }
            }
        }
        if (site == ALTAR.get()) {
            level.setBlock(center.west(3), AMBER.get().defaultBlockState(), 2);
            level.setBlock(center.north(3), SLATE.get().defaultBlockState(), 2);
            level.setBlock(center.east(3), NICKEL.get().defaultBlockState(), 2);
        }
        level.setBlock(center, site.defaultBlockState(), 2);
        level.scheduleTick(center, site, 20);
    }
}
