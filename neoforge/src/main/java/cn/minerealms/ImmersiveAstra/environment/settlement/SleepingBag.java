package cn.minerealms.ImmersiveAstra.environment.settlement;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.monster.Monster;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.CanPlayerSleepEvent;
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
    public InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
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

    static void allowAlienSleep(CanPlayerSleepEvent event) {
        if (!(event.getState().getBlock() instanceof SleepingBag)
                || event.getProblem() != Player.BedSleepingProblem.NOT_POSSIBLE_HERE) return;
        ServerPlayer player = event.getEntity();
        Level level = player.level();
        BlockPos head = event.getPos();
        BlockPos foot = head.relative(event.getState().getValue(FACING).getOpposite());
        if (!reachable(player, head) && !reachable(player, foot)) {
            event.setProblem(Player.BedSleepingProblem.TOO_FAR_AWAY);
        } else if (!level.getBlockState(head.above()).getCollisionShape(level, head.above()).isEmpty()
                || !level.getBlockState(foot.above()).getCollisionShape(level, foot.above()).isEmpty()) {
            event.setProblem(Player.BedSleepingProblem.OBSTRUCTED);
        } else if (level.isDay()) {
            event.setProblem(Player.BedSleepingProblem.NOT_POSSIBLE_NOW);
        } else {
            Vec3 center = Vec3.atBottomCenterOf(head);
            AABB search = new AABB(center, center).inflate(8, 5, 8);
            boolean threatened = !player.isCreative() && !level.getEntitiesOfClass(Monster.class, search,
                    monster -> monster.isPreventingPlayerRest(player)).isEmpty();
            event.setProblem(threatened ? Player.BedSleepingProblem.NOT_SAFE : null);
        }
    }

    private static boolean reachable(ServerPlayer player, BlockPos pos) {
        Vec3 center = Vec3.atBottomCenterOf(pos);
        return Math.abs(player.getX() - center.x) <= 3 && Math.abs(player.getY() - center.y) <= 2
                && Math.abs(player.getZ() - center.z) <= 3;
    }
}
