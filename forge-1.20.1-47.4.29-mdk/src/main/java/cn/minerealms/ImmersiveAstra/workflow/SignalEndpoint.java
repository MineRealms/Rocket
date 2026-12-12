package cn.minerealms.ImmersiveAstra.workflow;

import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import com.gregtechceu.gtceu.api.pipenet.IPipeNode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import java.util.UUID;

interface SignalEndpoint {
    UUID id();
    UUID owner();
    UUID center();
    BlockPos position();
    boolean bind(TelemetryAssets.Registered core, UUID actor);
    boolean detach(UUID actor);
    default boolean radioRelay() { return false; }
    default boolean relay() { return false; }

    default boolean registered(ServerLevel level, TelemetryAssets.Registered core) {
        return core.owner().equals(owner()) && core.id().equals(center())
                && WorkflowStore.matchesAddress(WorkflowStore.get(level.getServer()).endpoints(core.id()).get(id()),
                level, position());
    }

    static SignalEndpoint at(ServerLevel level, BlockPos pos, UUID id) {
        if (!level.hasChunkAt(pos)) return null;
        var tile = level.getBlockEntity(pos);
        if (tile instanceof WorkflowSignalPort.Port port && id.equals(port.id())) return port;
        if (tile instanceof IPipeNode<?, ?> pipe) {
            for (var side : Direction.values()) {
                if (pipe.getCoverContainer().getCoverAtSide(side) instanceof SignalEndpoint endpoint
                        && id.equals(endpoint.id())) return endpoint;
            }
        }
        return null;
    }

    static SignalEndpoint clicked(ServerLevel level, BlockPos pos, net.minecraft.world.entity.player.Player player) {
        var tile = level.getBlockEntity(pos);
        if (tile instanceof WorkflowSignalPort.Port port) return port;
        if (tile instanceof IPipeNode<?, ?> pipe) {
            var holder = pipe.getCoverContainer();
            var side = com.gregtechceu.gtceu.api.capability.ICoverable.rayTraceCoverableSide(holder, player);
            if (side != null && holder.getCoverAtSide(side) instanceof SignalEndpoint endpoint) return endpoint;
        }
        return null;
    }
}
