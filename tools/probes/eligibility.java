net.minecraft.server.MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
net.minecraft.server.level.ServerPlayer player = server.getPlayerList().getPlayers().get(0);
boolean originalDebug = cn.minerealms.ImmersiveAstra.Config.debugElytraSpaceFlight;
boolean originalGliding = player.isFallFlying();
try {
    if (net.minecraftforge.fml.ModList.get().isLoaded("imm_ptl_core"))
        throw new IllegalStateException("This independence check requires a client without Immersive Portals");
    cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.reset("eligibility fixture");
    cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.configure(server, true, cn.minerealms.ImmersiveAstra.Config.flightTransitionAltitude);
    cn.minerealms.ImmersiveAstra.Config.debugElytraSpaceFlight = true;
    player.stopFallFlying();
    if (cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.canCross(player, cn.minerealms.ImmersiveAstra.dimension.SpaceDimension.SPACE_DIMENSION))
        throw new IllegalStateException("Unprepared non-gliding player accepted");
    player.startFallFlying();
    if (cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.canCross(player, cn.minerealms.ImmersiveAstra.dimension.SpaceDimension.SPACE_DIMENSION))
        throw new IllegalStateException("Unprepared gliding player accepted");
    double height = cn.minerealms.ImmersiveAstra.Config.flightTransitionAltitude;
    double mapped = cn.minerealms.ImmersiveAstra.flight.FlightMath.mappedY(height + 3, true, height);
    if (Math.abs(mapped - 67) > 0.000001 || Math.abs(cn.minerealms.ImmersiveAstra.flight.FlightMath.mappedY(mapped, false, height) - height - 3) > 0.000001)
        throw new IllegalStateException("Incorrect reversible altitude mapping");
    cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.configure(server, false, height);
    if (cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.leaseCount() != 0
            || cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.canCross(player, cn.minerealms.ImmersiveAstra.dimension.SpaceDimension.SPACE_DIMENSION))
        throw new IllegalStateException("Disable failed to release leases and deny crossing");
    return "PASS: IP absent, unprepared players denied, reversible mapping, disable cleanup";
} finally {
    cn.minerealms.ImmersiveAstra.Config.debugElytraSpaceFlight = originalDebug;
    if (originalGliding) player.startFallFlying(); else player.stopFallFlying();
    cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.configure(server, true, cn.minerealms.ImmersiveAstra.Config.flightTransitionAltitude);
}
