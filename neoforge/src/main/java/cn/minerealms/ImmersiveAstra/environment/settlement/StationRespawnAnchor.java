package cn.minerealms.ImmersiveAstra.environment.settlement;

import cn.minerealms.ImmersiveAstra.station.StationSystems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import java.util.Optional;

public final class StationRespawnAnchor extends Block {
    StationRespawnAnchor(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                       BlockHitResult hit) {
        if (level instanceof ServerLevel server && player instanceof ServerPlayer actor) {
            if (!StationSystems.permitsRespawnBinding(server, pos, actor.getUUID())) {
                actor.displayClientMessage(Component.translatable("immersiveastra.station_respawn_anchor.ev_required"), true);
            } else if (HabitatBerth.safeLanding(server, pos, EntityType.PLAYER).isEmpty()) {
                actor.displayClientMessage(Component.translatable("immersiveastra.station_respawn_anchor.no_landing"), true);
            } else {
                actor.setRespawnPosition(server.dimension(), pos, actor.getYRot(), false, false);
                if (pos.equals(actor.getRespawnPosition()) && server.dimension().equals(actor.getRespawnDimension())) {
                    actor.displayClientMessage(Component.translatable("immersiveastra.station_respawn_anchor.bound"), true);
                }
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public Optional<ServerPlayer.RespawnPosAngle> getRespawnPosition(BlockState state, EntityType<?> type, LevelReader level,
                                             BlockPos pos, float orientation) {
        if (!(level instanceof ServerLevel server) || !StationSystems.prepareRespawnStation(server, pos)) {
            return Optional.empty();
        }
        // A player can die in a different dimension, with the anchor at the edge of a cold chunk.
        for (Direction direction : Direction.Plane.HORIZONTAL) server.getChunkAt(pos.relative(direction));
        return HabitatBerth.safeLanding(server, pos, type).map(point -> new ServerPlayer.RespawnPosAngle(point, orientation));
    }
}
