package cn.minerealms.ImmersiveAstra.frontier.agriculture;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.IPlantable;
import net.minecraftforge.common.PlantType;

final class HydroponicBed extends MartianAgriculture.Substrate implements EntityBlock {
    static final IntegerProperty MOISTURE = IntegerProperty.create("moisture", 0, 4);

    HydroponicBed() {
        super(Properties.copy(Blocks.CUT_COPPER).strength(2.5f).requiresCorrectToolForDrops());
        registerDefaultState(defaultBlockState().setValue(MOISTURE, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(MOISTURE);
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new HydroponicBedEntity(pos, state); }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide || type != MartianAgriculture.BED_ENTITY.get() ? null
                : (world, pos, block, tile) -> HydroponicBedEntity.tick((HydroponicBedEntity) tile);
    }

    @Override public boolean canSustainPlant(BlockState state, BlockGetter level, BlockPos pos, Direction side, IPlantable plant) {
        return side == Direction.UP && plant.getPlantType(level, pos.above()) == PlantType.CROP
                && HydroponicCrops.supports(plant.getPlant(level, pos.above()));
    }

    @Override public boolean isFertile(BlockState state, BlockGetter level, BlockPos pos) { return state.getValue(MOISTURE) > 0; }

    @Override public boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return (state.getValue(MOISTURE) * 15 + 3) / 4;
    }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                           InteractionHand hand, BlockHitResult hit) {
        var held = player.getItemInHand(hand);
        boolean water = held.is(Items.WATER_BUCKET);
        boolean ice = held.is(Items.ICE);
        if (!water && !ice && !held.isEmpty()) return InteractionResult.PASS;
        int charge = state.getValue(MOISTURE);
        if (!level.isClientSide) {
            if ((water || ice) && MartianAgriculture.irrigateBed(level, pos, water ? 1000 : 500) > 0) {
                charge = level.getBlockState(pos).getValue(MOISTURE);
                if (!player.getAbilities().instabuild) {
                    if (water) player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, new ItemStack(Items.BUCKET)));
                    else held.shrink(1);
                }
            }
            player.displayClientMessage(Component.translatable("farm.immersiveastra.water", charge), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
