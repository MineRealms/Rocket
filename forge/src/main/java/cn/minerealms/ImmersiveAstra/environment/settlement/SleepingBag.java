package cn.minerealms.ImmersiveAstra.environment.settlement;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/** A placeable bed that uses a block model and never invokes the vanilla bed explosion. */
public final class SleepingBag extends BedBlock {
    private static final VoxelShape PAD = box(0, 0, 0, 16, 4, 16);

    SleepingBag(Properties properties) {
        super(DyeColor.CYAN, properties);
    }

    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override @Nullable public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return null; }

    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return PAD;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                       BlockHitResult hit) {
        if (player instanceof ServerPlayer actor) {
            BlockPos head = state.getValue(PART) == BedPart.HEAD ? pos : pos.relative(state.getValue(FACING));
            BlockState headState = level.getBlockState(head);
            if (!headState.is(this) || headState.getValue(PART) != BedPart.HEAD) return InteractionResult.PASS;
            if (headState.getValue(OCCUPIED)) {
                actor.displayClientMessage(Component.translatable("block.minecraft.bed.occupied"), true);
            } else {
                actor.startSleepInBed(head).ifLeft(problem -> {
                    if (problem.getMessage() != null) actor.displayClientMessage(problem.getMessage(), true);
                });
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
