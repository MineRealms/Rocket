// Read-only snapshot for a development client. Flight and cabin poses are sampled at tick end.
var client = net.minecraft.client.Minecraft.getInstance();
var result = new java.util.concurrent.CompletableFuture<String>();
client.execute(() -> {
    try {
        var sample = new com.google.gson.JsonObject();
        var level = client.level;
        var player = client.player;
        sample.addProperty("screen", client.screen == null ? "none" : client.screen.getClass().getSimpleName());
        sample.addProperty("shaderpack", cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge.isActive());
        if (level != null && player != null) {
            var camera = client.gameRenderer.getMainCamera();
            var vehicle = player.getVehicle();
            var altitude = cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge.altitude();
            var cabin = cn.minerealms.ImmersiveAstra.client.render.CabinSky.localSun(1);
            var sun = cabin != null ? cabin
                    : cn.minerealms.ImmersiveAstra.client.render.PlanetVisuals.profile(level) != null
                    ? cn.minerealms.ImmersiveAstra.client.render.PlanetVisuals.sunDirection(level)
                    : cn.minerealms.ImmersiveAstra.client.render.AtmosphereRenderer.sunDirection(1, altitude);
            sample.addProperty("tick", level.getGameTime());
            sample.addProperty("dimension", level.dimension().location().toString());
            sample.addProperty("vehicle", vehicle == null ? "none" : vehicle.getClass().getSimpleName());
            sample.addProperty("firstPerson", client.options.getCameraType().isFirstPerson());
            sample.addProperty("stationView", cn.minerealms.ImmersiveAstra.client.render.ClientStationScene.active());
            sample.addProperty("cabinView", cabin != null);
            sample.addProperty("sunX", sun.x());
            sample.addProperty("sunY", sun.y());
            sample.addProperty("sunZ", sun.z());
            if (vehicle instanceof cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity lift)
                sample.addProperty("travelBlocks", lift.distanceUp(camera.getPosition().y));
            if (cn.minerealms.ImmersiveAstra.client.render.EarthOrbitVisuals.supported(level.dimension())) {
                double radii = cn.minerealms.ImmersiveAstra.client.render.EarthOrbitVisuals.earth(altitude).length();
                sample.addProperty("earthDegrees", 2 * Math.toDegrees(Math.asin(1 / Math.max(1, radii))));
                sample.addProperty("groundLight", cn.minerealms.ImmersiveAstra.client.render.ClientStationScene.groundLight());
            }
        }
        result.complete(sample.toString());
    } catch (Throwable error) {
        result.completeExceptionally(error);
    }
});
return result.get(10, java.util.concurrent.TimeUnit.SECONDS);
