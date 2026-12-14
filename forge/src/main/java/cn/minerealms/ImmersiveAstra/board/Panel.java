package cn.minerealms.ImmersiveAstra.board;

import net.minecraft.core.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;

public final class Panel extends Block implements EntityBlock {
    public static final DirectionProperty FACE = BlockStateProperties.HORIZONTAL_FACING;
    public final boolean digital;

    Panel(boolean digital) {
        super(Properties.of().strength(1.5f).sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK));
        this.digital = digital;
        registerDefaultState(defaultBlockState().setValue(FACE, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACE);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        var side = c.getClickedFace();
        return defaultBlockState().setValue(FACE, side.getAxis().isVertical() ? c.getHorizontalDirection().getOpposite() : side);
    }

    @Override public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext ctx) {
        return switch (state.getValue(FACE)) {
            case NORTH -> box(0,0,14,16,16,16);
            case SOUTH -> box(0,0,0,16,16,2);
            case EAST -> box(0,0,0,2,16,16);
            default -> box(14,0,0,16,16,16);
        };
    }

    @Override public void setPlacedBy(Level world, BlockPos pos, BlockState state, LivingEntity who, ItemStack stack) {
        if (world instanceof ServerLevel level && who instanceof ServerPlayer player)
            Boards.get(level).place(player, pos, state.getValue(FACE), digital);
    }

    @Override public void onRemove(BlockState state, Level world, BlockPos pos, BlockState next, boolean moving) {
        if (world instanceof ServerLevel level && !state.equals(next)) Boards.get(level).remove(pos);
        super.onRemove(state, world, pos, next, moving);
    }

    @Override public InteractionResult use(BlockState state, Level world, BlockPos pos, Player actor,
            InteractionHand hand, BlockHitResult hit) {
        if (hit.getDirection() != state.getValue(FACE)) return InteractionResult.PASS;
        if (actor instanceof ServerPlayer player) Boards.get(player.serverLevel()).open(player, pos, state.getValue(FACE), digital);
        return InteractionResult.sidedSuccess(world.isClientSide);
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Tile(pos, state); }

    static final class Tile extends BlockEntity {
        Tile(BlockPos pos, BlockState state) { super(Boards.TYPE.get(), pos, state); }
    }
}
