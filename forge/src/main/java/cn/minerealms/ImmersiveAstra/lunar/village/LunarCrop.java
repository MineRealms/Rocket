package cn.minerealms.ImmersiveAstra.lunar.village;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Supplier;

final class LunarCrop extends CropBlock {
    private final Supplier<? extends ItemLike> seed;

    LunarCrop(Supplier<? extends ItemLike> seed, Properties properties) {
        super(properties);
        this.seed = seed;
    }

    @Override protected ItemLike getBaseSeedId() {
        return seed.get();
    }

    @Override public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        // Lunar seedlings stay planted in regolith in darkness. The normal random tick still needs light to grow.
        return level.getBlockState(pos.below()).is(LunarVillage.SOIL.get()) || super.canSurvive(state, level, pos);
    }

    @Override protected boolean mayPlaceOn(BlockState soil, BlockGetter level, BlockPos pos) {
        return soil.is(LunarVillage.SOIL.get()) || super.mayPlaceOn(soil, level, pos);
    }
}
