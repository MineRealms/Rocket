package cn.minerealms.ImmersiveAstra.frontier.agriculture;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

final class HydroponicBed extends MartianAgriculture.Substrate {
    static final IntegerProperty MOISTURE = IntegerProperty.create("moisture", 0, 4);

    HydroponicBed() {
        super(Properties.ofFullCopy(Blocks.CUT_COPPER).strength(2.5f).requiresCorrectToolForDrops());
        registerDefaultState(defaultBlockState().setValue(MOISTURE, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(MOISTURE);
    }

    @Override public boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return (state.getValue(MOISTURE) * 15 + 3) / 4;
    }

    @Override public ItemInteractionResult useItemOn(ItemStack heldStack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        var held = player.getItemInHand(hand);
        boolean water = held.is(Items.WATER_BUCKET);
        boolean ice = held.is(Items.ICE);
        if (!water && !ice && !held.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        int charge = state.getValue(MOISTURE);
        if (!level.isClientSide) {
            if ((water || ice) && charge < 4) {
                charge = Math.min(4, charge + (water ? 4 : 2));
                level.setBlockAndUpdate(pos, state.setValue(MOISTURE, charge));
                if (!player.getAbilities().instabuild) {
                    if (water) player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, new ItemStack(Items.BUCKET)));
                    else held.shrink(1);
                }
            }
            player.displayClientMessage(Component.translatable("farm.immersiveastra.water", charge), true);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }
}
