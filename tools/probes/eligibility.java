net.minecraft.server.MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
net.minecraft.server.level.ServerPlayer player = server.getPlayerList().getPlayers().get(0);
boolean originalDebug = com.example.examplemod.Config.debugElytraSpaceFlight;
boolean originalGliding = player.isFallFlying();
try {
    if (net.minecraftforge.fml.ModList.get().isLoaded("imm_ptl_core"))
        throw new IllegalStateException("This independence check requires a client without Immersive Portals");
    com.example.examplemod.transition.FlightTransferCoordinator.reset("eligibility fixture");
    com.example.examplemod.transition.FlightTransferCoordinator.configure(server, true, com.example.examplemod.Config.flightTransitionAltitude);
    com.example.examplemod.Config.debugElytraSpaceFlight = true;
    player.stopFallFlying();
    if (com.example.examplemod.transition.FlightTransferCoordinator.canCross(player, com.example.examplemod.dimension.SpaceDimension.SPACE_DIMENSION))
        throw new IllegalStateException("Unprepared non-gliding player accepted");
    player.startFallFlying();
    if (com.example.examplemod.transition.FlightTransferCoordinator.canCross(player, com.example.examplemod.dimension.SpaceDimension.SPACE_DIMENSION))
        throw new IllegalStateException("Unprepared gliding player accepted");
    double height = com.example.examplemod.Config.flightTransitionAltitude;
    double mapped = com.example.examplemod.flight.FlightMath.mappedY(height + 3, true, height);
    if (Math.abs(mapped - 67) > 0.000001 || Math.abs(com.example.examplemod.flight.FlightMath.mappedY(mapped, false, height) - height - 3) > 0.000001)
        throw new IllegalStateException("Incorrect reversible altitude mapping");
    com.example.examplemod.transition.FlightTransferCoordinator.configure(server, false, height);
    if (com.example.examplemod.transition.FlightTransferCoordinator.leaseCount() != 0
            || com.example.examplemod.transition.FlightTransferCoordinator.canCross(player, com.example.examplemod.dimension.SpaceDimension.SPACE_DIMENSION))
        throw new IllegalStateException("Disable failed to release leases and deny crossing");
    return "PASS: IP absent, unprepared players denied, reversible mapping, disable cleanup";
} finally {
    com.example.examplemod.Config.debugElytraSpaceFlight = originalDebug;
    if (originalGliding) player.startFallFlying(); else player.stopFallFlying();
    com.example.examplemod.transition.FlightTransferCoordinator.configure(server, true, com.example.examplemod.Config.flightTransitionAltitude);
}
