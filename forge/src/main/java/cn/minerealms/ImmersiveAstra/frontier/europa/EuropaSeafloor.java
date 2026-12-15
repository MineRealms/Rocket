package cn.minerealms.ImmersiveAstra.frontier.europa;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.KelpBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

final class EuropaSeafloor extends Feature<NoneFeatureConfiguration> {
    EuropaSeafloor() { super(NoneFeatureConfiguration.CODEC); }

    @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        return plant(context.level(), context.origin().atY(Europa.SEAFLOOR_PLANTS_Y), context.random());
    }

    static boolean plant(LevelAccessor level, BlockPos pos, RandomSource random) {
        if (!water(level, pos) || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP))
            return false;
        int choice = random.nextInt(8);
        if (choice < 2) {
            int height = 1;
            int wanted = 3 + random.nextInt(6);
            while (height < wanted && water(level, pos.above(height))) height++;
            if (height >= 2) {
                for (int i = 0; i < height - 1; i++)
                    level.setBlock(pos.above(i), Blocks.KELP_PLANT.defaultBlockState(), Block.UPDATE_CLIENTS);
                return level.setBlock(pos.above(height - 1), Blocks.KELP.defaultBlockState().setValue(KelpBlock.AGE,
                        14 + random.nextInt(9)), Block.UPDATE_CLIENTS);
            }
        } else if (choice < 5 && water(level, pos.above())) {
            var grass = Blocks.TALL_SEAGRASS.defaultBlockState();
            level.setBlock(pos, grass.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER), Block.UPDATE_CLIENTS);
            return level.setBlock(pos.above(), grass.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
        }
        return level.setBlock(pos, Blocks.SEAGRASS.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    private static boolean water(LevelAccessor level, BlockPos pos) {
        return level.getBlockState(pos).is(Blocks.WATER) && level.getFluidState(pos).isSource();
    }
}
