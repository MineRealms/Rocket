package com.example.examplemod.compat.immptl;

import com.example.examplemod.network.FlightNetwork;
import com.example.examplemod.transition.FlightTransferCoordinator;
import com.example.examplemod.transition.FlightVehicle;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import qouteall.imm_ptl.core.portal.Portal;

/** Invisible flight boundary; the player path transfers its direct spacecraft as one group. */
public final class DebugFlightPortal extends Portal {
    public DebugFlightPortal(EntityType<?> type, Level level) {
        super(type, level);
    }

    @Override
    public boolean canTeleportEntity(Entity entity) {
        // The client follows server-synced portal existence, not its local COMMON config.
        return entity instanceof Player player
                && player.isAlive()
                && !player.isSpectator()
                && (player.getVehicle() instanceof FlightVehicle vehicle && vehicle.canCrossBoundary()
                    || !player.isPassenger() && (level().dimension().equals(ImmersivePortalsBackend.SPACE_DIMENSION) || player.isFallFlying()))
                && (level().isClientSide ? FlightNetwork.clientCanCross(player, dimensionTo)
                    : player instanceof ServerPlayer serverPlayer && FlightTransferCoordinator.canCross(serverPlayer, dimensionTo))
                && super.canTeleportEntity(entity);
    }
}
