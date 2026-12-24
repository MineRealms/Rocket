package cn.minerealms.ImmersiveAstra.frontier.agriculture;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.common.CommonHooks;

final class CavernCrop extends CropBlock {
    private final boolean lantern;

    CavernCrop(boolean lantern) {
        super(Properties.ofFullCopy(Blocks.WHEAT).noOcclusion().lightLevel(s -> lantern ? s.getValue(AGE) : 0));
        this.lantern = lantern;
    }

    @Override protected ItemLike getBaseSeedId() {
        return lantern ? MartianAgriculture.SEED.get() : MartianAgriculture.TUBER.get();
    }

    @Override protected boolean mayPlaceOn(BlockState soil, BlockGetter level, BlockPos pos) {
        return soil.is(MartianAgriculture.BED.get()) || soil.is(MartianAgriculture.MARL.get())
                || soil.getBlock() instanceof FarmBlock;
    }

    @Override public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        var soil = level.getBlockState(pos.below());
        var support = soil.canSustainPlant(level, pos.below(), Direction.UP, state);
        return support == TriState.TRUE || support == TriState.DEFAULT && mayPlaceOn(soil, level, pos.below());
    }

    private boolean fertile(LevelReader level, BlockPos pos) {
        BlockState soil = level.getBlockState(pos.below());
        if (soil.is(MartianAgriculture.MARL.get())) {
            return MartianAgriculture.nativeCavePlant(level, pos);
        }
        if (level.getRawBrightness(pos, 0) < 9) return false;
        if (soil.is(MartianAgriculture.BED.get())) return MartianAgriculture.bedGrowthAllowed(level, pos);
        return canSurvive(level.getBlockState(pos), level, pos)
                && (soil.getBlock() instanceof FarmBlock ? soil.getValue(FarmBlock.MOISTURE) > 0
                        : soil.isFertile(level, pos.below()));
    }

    private void advance(Level level, BlockPos pos, BlockState state, int amount) {
        int age = Math.min(getMaxAge(), getAge(state) + amount);
        if (!level.setBlock(pos, getStateForAge(age), Block.UPDATE_CLIENTS)) return;
        MartianAgriculture.cropGrown(level, pos);
    }

    @Override public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (isMaxAge(state) || !level.isAreaLoaded(pos, 1) || !fertile(level, pos)) return;
        var soil = level.getBlockState(pos.below());
        int interval = soil.is(MartianAgriculture.BED.get()) ? 3 : soil.is(MartianAgriculture.MARL.get()) ? 12 : 6;
        if (CommonHooks.canCropGrow(level, pos, state, random.nextInt(interval) == 0)) {
            advance(level, pos, state, 1);
            CommonHooks.fireCropGrowPost(level, pos, state);
        }
    }

    @Override public boolean isValidBonemealTarget(LevelReader level, BlockPos pos, BlockState state) {
        return !isMaxAge(state) && fertile(level, pos);
    }

    @Override public void growCrops(Level level, BlockPos pos, BlockState state) {
        if (!isMaxAge(state) && fertile(level, pos)) advance(level, pos, state, getBonemealAgeIncrease(level));
    }

    @Override public ItemInteractionResult useItemOn(ItemStack heldStack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!isMaxAge(state) || !player.getItemInHand(hand).isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide) {
            level.setBlockAndUpdate(pos, getStateForAge(lantern ? 2 : 0));
            var produce = lantern ? MartianAgriculture.FRUIT.get() : MartianAgriculture.TUBER.get();
            popResource(level, pos, new ItemStack(produce, 1 + level.random.nextInt(2)));
            if (lantern && level.random.nextInt(3) == 0) popResource(level, pos, new ItemStack(getBaseSeedId()));
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }
}
