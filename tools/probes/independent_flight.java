net.minecraft.server.MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
String action = args.length == 0 ? "state" : String.valueOf(args[0]);
java.util.concurrent.CompletableFuture<String> result = new java.util.concurrent.CompletableFuture<>();
Runnable operation = () -> {
    try {
        net.minecraft.server.level.ServerPlayer player = server.getPlayerList().getPlayers().get(0);
        cn.minerealms.ImmersiveAstra.rocket.RocketEntity rocket = player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.rocket.RocketEntity ? (cn.minerealms.ImmersiveAstra.rocket.RocketEntity) player.getVehicle() : null;
        if (action.equals("bundle-on") || action.equals("bundle-off")) {
            java.lang.reflect.Field connectionField = java.util.Arrays.stream(player.f_8906_.getClass().getDeclaredFields())
                    .filter(field -> field.getType() == net.minecraft.network.Connection.class).findFirst().orElseThrow();
            connectionField.setAccessible(true);
            Object connection = connectionField.get(player.f_8906_);
            java.lang.reflect.Field channelField = java.util.Arrays.stream(connection.getClass().getDeclaredFields())
                    .filter(field -> field.getType() == io.netty.channel.Channel.class).findFirst().orElseThrow();
            channelField.setAccessible(true);
            io.netty.channel.Channel channel = (io.netty.channel.Channel) channelField.get(connection);
            if (action.equals("bundle-on")) {
                java.util.concurrent.atomic.AtomicInteger count = new java.util.concurrent.atomic.AtomicInteger();
                System.getProperties().put("immersiveastra.independent.bundledRespawns", count);
                channel.eventLoop().submit(() -> channel.pipeline().addLast("rocket_validation_bundle", new io.netty.channel.ChannelOutboundHandlerAdapter() {
                    @Override public void write(io.netty.channel.ChannelHandlerContext context, Object message, io.netty.channel.ChannelPromise promise) {
                        if (message instanceof net.minecraft.network.protocol.game.ClientboundRespawnPacket) {
                            count.incrementAndGet();
                            context.write(new net.minecraft.network.protocol.game.ClientboundBundlePacket(java.util.Collections.singletonList((net.minecraft.network.protocol.game.ClientboundRespawnPacket) message)), promise);
                        } else context.write(message, promise);
                    }
                })).syncUninterruptibly();
                result.complete("bundle fixture installed");
            } else {
                channel.eventLoop().submit(() -> {
                    if (channel.pipeline().get("rocket_validation_bundle") != null) channel.pipeline().remove("rocket_validation_bundle");
                }).syncUninterruptibly();
                var count = (java.util.concurrent.atomic.AtomicInteger) System.getProperties().remove("immersiveastra.independent.bundledRespawns");
                result.complete("{\"bundledRespawns\":" + (count == null ? 0 : count.get()) + "}");
            }
            return;
        }
        if (action.equals("safety-setup")) {
            if (rocket != null) throw new IllegalStateException("Leave the owned fixture first");
            System.setProperty("immersiveastra.independent.debugFlag", Boolean.toString(cn.minerealms.ImmersiveAstra.Config.debugElytraSpaceFlight));
            System.setProperty("immersiveastra.independent.rocketFlag", Boolean.toString(cn.minerealms.ImmersiveAstra.Config.rocketSpaceFlight));
            player.stopFallFlying(); player.setNoGravity(false);
            player.getAbilities().flying = true; player.onUpdateAbilities();
            player.teleportTo(server.getLevel(cn.minerealms.ImmersiveAstra.dimension.SpaceDimension.SPACE_DIMENSION), player.getX(), 300, player.getZ(), 0, 0);
            player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            result.complete("space safety fixture above preparation range"); return;
        }
        if (action.equals("safety-drop")) {
            if (!player.level().dimension().equals(cn.minerealms.ImmersiveAstra.dimension.SpaceDimension.SPACE_DIMENSION)) throw new IllegalStateException("Start in Space");
            cn.minerealms.ImmersiveAstra.Config.debugElytraSpaceFlight = false;
            cn.minerealms.ImmersiveAstra.Config.rocketSpaceFlight = false;
            player.teleportTo(player.serverLevel(), player.getX(), -160, player.getZ(), 0, 0);
            player.setDeltaMovement(new net.minecraft.world.phys.Vec3(0, -2, 0));
            result.complete("below-void fixture; both ascent flags disabled"); return;
        }
        if (action.equals("restore-flags")) {
            cn.minerealms.ImmersiveAstra.Config.debugElytraSpaceFlight = Boolean.parseBoolean(System.getProperty("immersiveastra.independent.debugFlag"));
            cn.minerealms.ImmersiveAstra.Config.rocketSpaceFlight = Boolean.parseBoolean(System.getProperty("immersiveastra.independent.rocketFlag"));
            result.complete("restored ascent flags"); return;
        }
        if (action.equals("rocket-fixture")) {
            if (rocket == null || rocket.phase() != cn.minerealms.ImmersiveAstra.rocket.MissionPhase.PAD) throw new IllegalStateException("Start seated on the validation pad");
            System.setProperty("immersiveastra.independent.original", rocket.getUUID().toString());
            cn.minerealms.ImmersiveAstra.rocket.RocketEntity fixture = new cn.minerealms.ImmersiveAstra.rocket.RocketEntity(cn.minerealms.ImmersiveAstra.rocket.RocketRegistry.ROCKET.get(), server.overworld());
            fixture.restoreFrom(rocket);
            fixture.setUUID(java.util.UUID.randomUUID());
            java.lang.reflect.Field flight = cn.minerealms.ImmersiveAstra.rocket.RocketEntity.class.getDeclaredField("flightId");
            flight.setAccessible(true); flight.set(fixture, java.util.UUID.randomUUID());
            cn.minerealms.ImmersiveAstra.network.RocketNetwork.confirmEgress(player, rocket.flightId());
            cn.minerealms.ImmersiveAstra.rocket.RocketEntity source = rocket;
            cn.minerealms.ImmersiveAstra.rocket.RocketEvents.withAuthorizedDismount(source, player::stopRiding);
            if (!server.overworld().addFreshEntity(fixture) || !fixture.board(player)) throw new IllegalStateException("Fixture boarding failed");
            fixture.testState("coast");
            System.setProperty("immersiveastra.test.craft", fixture.getUUID().toString());
            result.complete("coast fixture near boundary; subsequent crossing uses live coordinator"); return;
        }
        if (action.equals("return-fixture")) {
            if (rocket == null || !player.level().dimension().equals(cn.minerealms.ImmersiveAstra.dimension.SpaceDimension.SPACE_DIMENSION)) throw new IllegalStateException("Start in space on the fixture");
            cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.logout(player);
            rocket.testState("reentry");
            rocket.setPos(rocket.getX(), 100, rocket.getZ()); rocket.setDeltaMovement(new net.minecraft.world.phys.Vec3(0, -2, 0));
            result.complete("reentry fixture above return boundary; subsequent crossing uses live coordinator"); return;
        }
        if (action.equals("unboard-fixture") || action.equals("restore-pad")) {
            cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.logout(player);
            if (rocket != null) {
                if (!rocket.getUUID().toString().equals(System.getProperty("immersiveastra.test.craft"))) throw new IllegalStateException("Not the owned fixture");
                cn.minerealms.ImmersiveAstra.network.RocketNetwork.confirmEgress(player, rocket.flightId());
                cn.minerealms.ImmersiveAstra.rocket.RocketEntity source = rocket;
                cn.minerealms.ImmersiveAstra.rocket.RocketEvents.withAuthorizedDismount(source, player::stopRiding);
                rocket.discard();
            }
            if (action.equals("restore-pad")) {
                java.util.UUID original = java.util.UUID.fromString(System.getProperty("immersiveastra.independent.original"));
                cn.minerealms.ImmersiveAstra.rocket.RocketEntity pad = (cn.minerealms.ImmersiveAstra.rocket.RocketEntity) server.overworld().getEntity(original);
                if (pad == null) throw new IllegalStateException("Original pad is not loaded");
                player.teleportTo(server.overworld(), pad.getX(), pad.getY(), pad.getZ(), 180, 0);
                if (!pad.board(player)) throw new IllegalStateException("Original pad boarding failed");
                System.setProperty("immersiveastra.test.craft", pad.getUUID().toString());
            }
            result.complete(action); return;
        }
        com.google.gson.JsonObject state = new com.google.gson.JsonObject();
        state.addProperty("dimension", player.level().dimension().location().toString());
        state.addProperty("player", player.getUUID().toString()); state.addProperty("y", player.getY());
        state.addProperty("leases", cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.leaseCount());
        state.addProperty("status", cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.status(player));
        state.addProperty("ipLoaded", net.minecraftforge.fml.ModList.get().isLoaded("imm_ptl_core"));
        state.addProperty("clothLoaded", net.minecraftforge.fml.ModList.get().isLoaded("cloth_config"));
        state.addProperty("health", player.getHealth()); state.addProperty("alive", player.isAlive());
        state.addProperty("noGravity", player.isNoGravity());
        state.addProperty("gliding", player.isFallFlying());
        state.addProperty("debugFlag", cn.minerealms.ImmersiveAstra.Config.debugElytraSpaceFlight);
        state.addProperty("rocketFlag", cn.minerealms.ImmersiveAstra.Config.rocketSpaceFlight);
        if (rocket != null) {
            state.addProperty("vehicle", rocket.getUUID().toString()); state.addProperty("flight", rocket.flightId().toString());
            state.addProperty("phase", rocket.phase().name()); state.addProperty("parts", rocket.parts());
            state.addProperty("fuel", rocket.telemetry().getDouble("Fuel"));
            state.addProperty("velocityY", rocket.getDeltaMovement().y);
        }
        result.complete(state.toString());
    } catch (Throwable error) { result.completeExceptionally(error); }
};
if (server.isSameThread()) operation.run(); else server.execute(operation);
return result.get(30, java.util.concurrent.TimeUnit.SECONDS);
