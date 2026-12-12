package cn.minerealms.ImmersiveAstra.orbitalmagic.thaum;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;

final class ThermoregulatorBlock extends BaseEntityBlock {
    @Override protected com.mojang.serialization.MapCodec<ThermoregulatorBlock> codec() { return com.mojang.serialization.MapCodec.unit(this); }
    ThermoregulatorBlock() {
        super(BlockBehaviour.Properties.of().strength(5, 12).sound(SoundType.METAL).requiresCorrectToolForDrops()
                .lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 4 : 0));
        registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.LIT);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new Thermoregulator(pos, state);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        var hand = InteractionHand.MAIN_HAND;
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !player.getItemInHand(hand).isEmpty()) {
            return InteractionResult.PASS;
        }
        if (player instanceof ServerPlayer serverPlayer && level.getBlockEntity(pos) instanceof Thermoregulator regulator) {
            regulator.toggle(serverPlayer);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
