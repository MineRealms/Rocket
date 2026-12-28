package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.client.flight.ClientFlightState;
import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import cn.minerealms.ImmersiveAstra.flight.AscentProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.lang.reflect.Method;
import java.util.function.DoubleSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** Oculus remains optional. Its public uniform interfaces are resolved only when its mixins run. */
public final class ShaderpackBridge {
    private static final Method PACK_ACTIVE = findActiveMethod();
    private static final Method PACK_NAME = findPackNameMethod();
    private static final Object OVERWORLD_PIPELINE = findOverworldPipeline();
    private static int uniformRegistrations;
    private static int terrainPatchReuses;
    private static ResourceKey<Level> handoffTarget;
    private static Vec3 handoffTranslation = Vec3.ZERO;
    private static Vec3 historyTranslation = Vec3.ZERO;
    private static long historyEpoch;
    private static long cameraHistoryRebases;

    private ShaderpackBridge() {}

    /** Call immediately before adopting the validated target world, never during preparation. */
    public static void beginFlightHandoff(ResourceKey<Level> target, Vec3 translation) {
        abortFlightHandoff();
        var level = Minecraft.getInstance().level;
        if (level == null || target == null || translation == null || !Double.isFinite(translation.x)
                || !Double.isFinite(translation.y) || !Double.isFinite(translation.z)
                || !EarthOrbitVisuals.handoff(level.dimension(), target)) return;
        handoffTarget = target;
        handoffTranslation = translation;
        FlightSky.begin(target, altitude());
        ClientStationScene.beginFlightHandoff(target);
    }

    /** Translation is destination minus source coordinates, excluding the intervening flight motion. */
    public static void finishFlightHandoff() {
        var level = Minecraft.getInstance().level;
        if (handoffTarget == null || level == null || !handoffTarget.equals(level.dimension())) {
            abortFlightHandoff();
            return;
        }
        if (sharedPipelineDimension() != null && isActive()) historyTranslation = historyTranslation.add(handoffTranslation);
        FlightSky.finish();
        ClientStationScene.finishFlightHandoff();
        handoffTarget = null;
        handoffTranslation = Vec3.ZERO;
    }

    public static void abortFlightHandoff() {
        handoffTarget = null;
        handoffTranslation = Vec3.ZERO;
        FlightSky.abort();
        ClientStationScene.abortFlightHandoff();
    }

    /** Ordinary respawn, disconnect and configuration reset must invalidate retained frame history. */
    public static void resetContinuity() {
        abortFlightHandoff();
        resetCameraHistory();
        FlightSky.reset();
        ClientStationScene.resetContinuity();
    }

    /** A shader reload discards GPU history but leaves the in-flight sky intact. */
    public static void resetCameraHistory() {
        historyTranslation = Vec3.ZERO;
        historyEpoch++;
    }

    public static long cameraHistoryEpoch() { return historyEpoch; }
    public static Vec3 cameraHistoryTranslation() { return historyTranslation; }
    public static long cameraHistoryRebases() { return cameraHistoryRebases; }
    public static void recordCameraHistoryRebase() { cameraHistoryRebases++; }

    private static Method findActiveMethod() {
        try { return Class.forName("net.irisshaders.iris.Iris").getMethod("isPackInUseQuick"); }
        catch (ReflectiveOperationException | LinkageError absent) { return null; }
    }

    private static Method findPackNameMethod() {
        try { return Class.forName("net.irisshaders.iris.Iris").getMethod("getCurrentPackName"); }
        catch (ReflectiveOperationException | LinkageError absent) { return null; }
    }

    private static Object findOverworldPipeline() {
        try { return Class.forName("net.irisshaders.iris.shaderpack.DimensionId").getField("OVERWORLD").get(null); }
        catch (ReflectiveOperationException | LinkageError absent) { return null; }
    }

    /** This pack uses ROCKET uniforms for both physical dimensions and has one shader program set. */
    public static Object sharedPipelineDimension() {
        Minecraft client = Minecraft.getInstance();
        if (PACK_NAME == null || OVERWORLD_PIPELINE == null || client.level == null
                || !(client.level.dimension().equals(cn.minerealms.ImmersiveAstra.belt.vessel.Vessels.WORLD)
                || EarthOrbitVisuals.supported(client.level.dimension()) || managedGcyrSky(client.level.dimension())
                || PlanetVisuals.profile(client.level) != null)) return null;
        try {
            Object name = PACK_NAME.invoke(null);
            return "RocketFlow_ROCKET".equals(name) || "RocketFlow_ROCKET.zip".equals(name) ? OVERWORLD_PIPELINE : null;
        }
        catch (ReflectiveOperationException error) { return null; }
    }

    public static boolean isActive() {
        if (PACK_ACTIVE == null) return false;
        try { return (boolean) PACK_ACTIVE.invoke(null); }
        catch (ReflectiveOperationException error) { return false; }
    }

    public static boolean lunarSurface(ResourceKey<Level> dimension) {
        var binding=cn.minerealms.ImmersiveAstra.platform.neo.IntegrationService.clientCatalog().binding(dimension);
        return binding!=null&&binding.surface()&&binding.body().id().toString().equals("immersiveastra:moon");
    }

    public static boolean vacuum(ResourceKey<Level> dimension) {
        if (cn.minerealms.ImmersiveAstra.belt.vessel.Vessels.WORLD.equals(dimension)
                || cn.minerealms.ImmersiveAstra.expedition.Expeditions.BELT.equals(dimension)) return true;
        var environment = PlanetRegistry.clientEnvironment(dimension);
        return environment != null && !environment.atmosphere();
    }

    public static boolean managedGcyrSky(ResourceKey<Level> dimension) {
        var binding = cn.minerealms.ImmersiveAstra.platform.neo.IntegrationService.clientCatalog().binding(dimension);
        return binding != null && managedGcyrSky(binding);
    }

    public static boolean managedGcyrSky(cn.minerealms.ImmersiveAstra.core.body.DimensionBinding binding) {
        if (!binding.provider().equals("gcyr")) return false;
        return switch (binding.body().id().toString()) {
            case "immersiveastra:earth" -> !binding.surface();
            case "immersiveastra:moon", "immersiveastra:mars", "gcyr:mercury", "gcyr:venus", "gcyr:proxima_centauri_b" -> true;
            default -> false;
        };
    }

    public static int uniformRegistrations() { return uniformRegistrations; }
    public static int terrainPatchReuses() { return terrainPatchReuses; }
    public static void recordTerrainPatchReuse() { terrainPatchReuses++; }

    public static double altitude() {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) return 0;
        double pending = FlightSky.pendingHeight(client.level);
        if (Double.isFinite(pending)) return pending;
        if (EarthOrbitVisuals.ridingElevator()) return EarthOrbitVisuals.elevatorAscentCoordinate();
        if (CabinSky.inside() || ClientStationScene.active() || lunarSurface(client.level.dimension())) return ClientFlightState.transitionAltitude();
        return EarthOrbitVisuals.altitude(client.gameRenderer.getMainCamera().getPosition().y, client.level.dimension());
    }

    private static CabinSky cabinSky() {
        return CabinSky.shaders(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false));
    }

    public static void addUniforms(Object holder) {
        try {
            Class<?> type = Class.forName("net.irisshaders.iris.gl.uniform.UniformHolder");
            Class<?> frequency = Class.forName("net.irisshaders.iris.gl.uniform.UniformUpdateFrequency");
            Object perFrame = frequency.getField("PER_FRAME").get(null);
            Method scalar = type.getMethod("uniform1f", frequency, String.class, DoubleSupplier.class);
            Method integer = type.getMethod("uniform1i", frequency, String.class, IntSupplier.class);
            Method vector = type.getMethod("uniform3f", frequency, String.class, Supplier.class);
            scalar.invoke(holder, perFrame, "rocketAltitude", (DoubleSupplier) ShaderpackBridge::altitude);
            scalar.invoke(holder, perFrame, "rocketEarthAltitudeKm", (DoubleSupplier) () -> EarthOrbitVisuals.altitudeKm(altitude()));
            scalar.invoke(holder, perFrame, "rocketTransitionAltitude", (DoubleSupplier) ClientFlightState::transitionAltitude);
            scalar.invoke(holder, perFrame, "rocketReferenceAltitude", (DoubleSupplier) () ->
                    AscentProfile.referenceHeight(altitude(), ClientFlightState.transitionAltitude()));
            scalar.invoke(holder, perFrame, "rocketTerrainHeight", (DoubleSupplier) () ->
                    AscentProfile.terrainHeight(altitude(), ClientFlightState.transitionAltitude()));
            scalar.invoke(holder, perFrame, "rocketCloudWeight", (DoubleSupplier) () -> {
                var level = Minecraft.getInstance().level;
                return level != null && vacuum(level.dimension())
                        ? 0 : AscentProfile.clouds(altitude());
            });
            scalar.invoke(holder, perFrame, "rocketVacuumWeight", (DoubleSupplier) FlightLighting::vacuumWeight);
            integer.invoke(holder, perFrame, "rocketVacuum", (IntSupplier) () -> {
                var level = Minecraft.getInstance().level;
                return level != null && vacuum(level.dimension()) ? 1 : 0;
            });
            scalar.invoke(holder, perFrame, "AstraPlanetActive", (DoubleSupplier) () -> {
                var client = Minecraft.getInstance();
                if (PlanetVisuals.profile(client.level) == null) return 0;
                // A profile is present even when a status effect hides its sky.
                return PlanetVisuals.clearView(client.gameRenderer.getMainCamera()) ? 1 : -1;
            });
            vector.invoke(holder, perFrame, "AstraPlanetSky", (Supplier<Vector3f>) () -> {
                var profile = PlanetVisuals.profile(Minecraft.getInstance().level);
                return profile == null ? new Vector3f() : PlanetVisuals.rgb(profile.sky());
            });
            vector.invoke(holder, perFrame, "AstraPlanetFog", (Supplier<Vector3f>) () -> {
                var profile = PlanetVisuals.profile(Minecraft.getInstance().level);
                return profile == null ? new Vector3f() : PlanetVisuals.rgb(profile.fog());
            });
            vector.invoke(holder, perFrame, "AstraPlanetSun", (Supplier<Vector3f>) () -> {
                var profile = PlanetVisuals.profile(Minecraft.getInstance().level);
                return profile == null ? new Vector3f(1) : PlanetVisuals.rgb(profile.sun());
            });
            vector.invoke(holder, perFrame, "AstraPlanetSunDirection", (Supplier<Vector3f>) () ->
                    PlanetVisuals.sunDirection(Minecraft.getInstance().level));
            scalar.invoke(holder, perFrame, "AstraPlanetDaylight", (DoubleSupplier) () ->
                    PlanetVisuals.daylight(Minecraft.getInstance().level));
            vector.invoke(holder, perFrame, "AstraPlanetSunDisc", (Supplier<Vector3f>) () ->
                    PlanetVisuals.sunDisc(Minecraft.getInstance()));
            vector.invoke(holder, perFrame, "AstraPlanetParentDirection", (Supplier<Vector3f>) () ->
                    PlanetVisuals.parentDirection(Minecraft.getInstance().level));
            vector.invoke(holder, perFrame, "AstraPlanetSkyBody", (Supplier<Vector3f>) () ->
                    PlanetVisuals.skyBody(Minecraft.getInstance().level));
            scalar.invoke(holder, perFrame, "AstraPlanetHaze", (DoubleSupplier) () ->
                    PlanetVisuals.skyHaze(Minecraft.getInstance().level));
            scalar.invoke(holder, perFrame, "AstraPlanetAmbient", (DoubleSupplier) () -> {
                var profile = PlanetVisuals.profile(Minecraft.getInstance().level);
                return profile == null ? 0 : profile.ambient();
            });
            scalar.invoke(holder, perFrame, "AstraPlanetOrbitalExposure", (DoubleSupplier) () ->
                    PlanetVisuals.orbitalExposure(Minecraft.getInstance()));
            scalar.invoke(holder, perFrame, "AstraPlanetExposure", (DoubleSupplier) () -> {
                var profile = PlanetVisuals.profile(Minecraft.getInstance().level);
                return profile == null ? 1 : profile.exposure();
            });
            scalar.invoke(holder, perFrame, "AstraSceneActive", (DoubleSupplier) () -> (ClientStationScene.active() || cabinSky() != null) ? 1 : 0);
            scalar.invoke(holder, perFrame, "AstraSunRadius", (DoubleSupplier) () -> {
                var sky = cabinSky();
                return sky == null ? ClientStationScene.sunRadius() : sky.radius();
            });
            vector.invoke(holder, perFrame, "AstraSun", (Supplier<Vector3f>) () -> {
                var sky = cabinSky();
                return sky == null ? AtmosphereRenderer.sunDirection(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false), altitude()) : sky.sun();
            });
            // RocketFlow shades hardware in cabin coordinates. Recover the exterior
            // frame for the sky textures, including the glass and late sky passes.
            vector.invoke(holder, perFrame, "AstraCabinX", (Supplier<Vector3f>) () -> {
                var sky = cabinSky();
                return sky == null ? new Vector3f() : sky.axisX();
            });
            vector.invoke(holder, perFrame, "AstraCabinY", (Supplier<Vector3f>) () -> {
                var sky = cabinSky();
                return sky == null ? new Vector3f() : sky.axisY();
            });
            vector.invoke(holder, perFrame, "AstraEarth", (Supplier<Vector3f>) () -> {
                var sky = cabinSky();
                return sky == null ? EarthOrbitVisuals.earth(altitude()) : sky.earth();
            });
            vector.invoke(holder, perFrame, "AstraMoon", (Supplier<Vector3f>) () -> {
                var sky = cabinSky();
                return sky == null ? ClientStationScene.moon() : sky.moon();
            });
            vector.invoke(holder, perFrame, "AstraLocalBody", (Supplier<Vector3f>) ClientStationScene::localBody);
            scalar.invoke(holder, perFrame, "AstraLocalRadius", (DoubleSupplier) ClientStationScene::localRadius);
            vector.invoke(holder, perFrame, "AstraLocalColor", (Supplier<Vector3f>) ClientStationScene::localColor);
            vector.invoke(holder, perFrame, "AstraSurfaceAir", (Supplier<Vector3f>) ClientStationScene::surfaceAir);
            integer.invoke(holder, perFrame, "rocketWorldTime", (IntSupplier) () -> {
                int actual = (int) Math.floorMod(FlightSky.dayTime(), 24000L);
                int offset = Math.floorMod(6000 - actual + 12000, 24000) - 12000;
                float weight = AscentProfile.orbitalLight(altitude(), ClientFlightState.transitionAltitude());
                return Math.floorMod(actual + Math.round(offset * weight), 24000);
            });
            integer.invoke(holder, perFrame, "rocketMoonPhase", (IntSupplier) FlightSky::moonPhase);
            scalar.invoke(holder, perFrame, "rocketAnimationTime", (DoubleSupplier) () ->
                    (Math.floorMod(FlightSky.dayTime(), 2400000L) + 120000L) * 0.05);
            integer.invoke(holder, perFrame, "rocketSpacePass", (IntSupplier) () -> {
                Minecraft client = Minecraft.getInstance();
                return client.level != null && (CabinSky.inside() || EarthOrbitVisuals.supported(client.level.dimension())||lunarSurface(client.level.dimension())) ? 1 : 0;
            });
            integer.invoke(holder, perFrame, "rocketFixtureCount",
                    (IntSupplier) cn.minerealms.ImmersiveAstra.client.lighting.LampShaderLights::count);
            for (int slot = 0; slot < cn.minerealms.ImmersiveAstra.client.lighting.LampShaderLights.MAX_LIGHTS; slot++) {
                final int index = slot;
                vector.invoke(holder, perFrame, "rocketFixturePos" + slot, (Supplier<Vector3f>) () ->
                        cn.minerealms.ImmersiveAstra.client.lighting.LampShaderLights.position(index));
                vector.invoke(holder, perFrame, "rocketFixtureColor" + slot, (Supplier<Vector3f>) () ->
                        cn.minerealms.ImmersiveAstra.client.lighting.LampShaderLights.color(index));
            }
            vector.invoke(holder, perFrame, "rocketMapInfo", (Supplier<Vector3f>) OrbitalTerrainRenderer::mapInfo);
            vector.invoke(holder, perFrame, "rocketMapOrigin", (Supplier<Vector3f>) OrbitalTerrainRenderer::mapOrigin);
            vector.invoke(holder, perFrame, "rocketWorldMapInfo", (Supplier<Vector3f>) WorldTerrainAtlas::info);
            vector.invoke(holder, perFrame, "rocketWorldMapOrigin", (Supplier<Vector3f>) WorldTerrainAtlas::origin);
            vector.invoke(holder, perFrame, "rocketCameraForward", (Supplier<Vector3f>) () ->
                    new Vector3f(Minecraft.getInstance().gameRenderer.getMainCamera().getLookVector()));
            vector.invoke(holder, perFrame, "rocketCameraUp", (Supplier<Vector3f>) () ->
                    new Vector3f(Minecraft.getInstance().gameRenderer.getMainCamera().getUpVector()));
            vector.invoke(holder, perFrame, "rocketCameraRight", (Supplier<Vector3f>) () ->
                    new Vector3f(Minecraft.getInstance().gameRenderer.getMainCamera().getLeftVector()).negate());
            uniformRegistrations++;
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Oculus uniform API does not match the installed ROCKET profile", error);
        }
    }

    public static void addSamplers(Object holder) {
        try {
            Class<?> type = Class.forName("net.irisshaders.iris.gl.sampler.SamplerHolder");
            Method dynamic = type.getMethod("addDynamicSampler", IntSupplier.class, String[].class);
            dynamic.invoke(holder, (IntSupplier) OrbitalTerrainRenderer::terrainTexture, new String[]{"rocketTerrain"});
            dynamic.invoke(holder, (IntSupplier) WorldTerrainAtlas::textureId, new String[]{"rocketWorldTerrain"});
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Oculus sampler API does not match the installed ROCKET profile", error);
        }
    }
}
