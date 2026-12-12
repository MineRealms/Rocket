package cn.minerealms.ImmersiveAstra.frontier.luna;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.POWERED;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class LunarChime extends Block {
    static final IntegerProperty TONE = IntegerProperty.create("tone", 0, 3);
    private static final VoxelShape SHAPE = box(1, 0, 2, 15, 16, 14);

    LunarChime() {
        super(Properties.ofFullCopy(Blocks.CALCITE).requiresCorrectToolForDrops().noOcclusion()
                .lightLevel(s -> s.getValue(POWERED) ? 14 : 4));
        registerDefaultState(defaultBlockState().setValue(POWERED, false).setValue(TONE, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(POWERED, TONE);
    }

    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override public ItemInteractionResult useItemOn(ItemStack heldStack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (level instanceof ServerLevel server && !player.isSpectator()) {
            if (player.isShiftKeyDown()) {
                state = state.cycle(TONE);
                server.setBlockAndUpdate(pos, state);
            }
            LunarResonance.play(server, pos, state.getValue(TONE));
            player.displayClientMessage(LunarResonance.message("tone", state.getValue(TONE)+1), true);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
        if (level instanceof ServerLevel server) {
            boolean power = server.hasNeighborSignal(pos);
            if (state.getValue(POWERED) != power) {
                server.setBlockAndUpdate(pos, state.setValue(POWERED, power));
                if (power) LunarResonance.play(server, pos, state.getValue(TONE));
            }
        }
    }
}
