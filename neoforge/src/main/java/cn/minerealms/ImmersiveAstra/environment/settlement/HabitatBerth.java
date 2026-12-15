package cn.minerealms.ImmersiveAstra.environment.settlement;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/** Uses Forge's vanilla respawn extension so broken or unsafe berths fall back normally. */
public final class HabitatBerth extends Block {
    HabitatBerth(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                 BlockHitResult hit) {
        InteractionHand hand = InteractionHand.MAIN_HAND;
        var stack = player.getItemInHand(hand);
        if (!stack.isEmpty() && !stack.is(HabitatCivic.RATION.get())) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer actor) {
            if (!canUse(server, pos, actor.blockPosition())) {
                actor.displayClientMessage(Component.translatable("immersiveastra.habitat_civic.unsafe_berth"), true);
            } else if (stack.is(HabitatCivic.RATION.get())) {
                if (actor.getHealth() < actor.getMaxHealth()) {
                    if (!actor.getAbilities().instabuild) stack.shrink(1);
                    actor.heal(4f);
                    actor.displayClientMessage(Component.translatable("immersiveastra.habitat_civic.rested"), true);
                } else {
                    actor.displayClientMessage(Component.translatable("immersiveastra.habitat_civic.already_rested"), true);
                }
            } else if (HabitatCivic.offworld(server)) {
                actor.displayClientMessage(Component.translatable("immersiveastra.station_respawn_anchor.use_anchor"), true);
            } else {
                actor.setRespawnPosition(server.dimension(), pos, actor.getYRot(), false, true);
                if (pos.equals(actor.getRespawnPosition()) && server.dimension().equals(actor.getRespawnDimension())) {
                    actor.displayClientMessage(Component.translatable("immersiveastra.habitat_civic.berth_set"), true);
                }
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static boolean canUse(ServerLevel level, BlockPos berth, BlockPos actor) {
        return HabitatCivic.livable(level, actor.above())
                && safeLanding(level, berth, EntityType.PLAYER).isPresent();
    }

    @Override
    public Optional<ServerPlayer.RespawnPosAngle> getRespawnPosition(BlockState state, EntityType<?> type, LevelReader level, BlockPos pos,
                                           float orientation) {
        return level instanceof ServerLevel server ? safeLanding(server, pos, type).map(p -> new ServerPlayer.RespawnPosAngle(p, orientation)) : Optional.empty();
    }

    static Optional<Vec3> safeLanding(ServerLevel level, BlockPos berth, EntityType<?> type) {
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos feet = berth.relative(direction);
            if (!level.hasChunkAt(feet) || !level.getWorldBorder().isWithinBounds(feet)
                    || !level.isEmptyBlock(feet) || !level.isEmptyBlock(feet.above())
                    || !level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
                    || !HabitatCivic.livable(level, feet) || !HabitatCivic.livable(level, feet.above())) continue;
            Vec3 point = Vec3.atBottomCenterOf(feet);
            if (level.noCollision(type.getDimensions().makeBoundingBox(point))) return Optional.of(point);
        }
        return Optional.empty();
    }
}
