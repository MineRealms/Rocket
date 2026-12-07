package com.example.examplemod.client.render;

import com.example.examplemod.client.flight.ClientFlightState;
import com.example.examplemod.dimension.SpaceDimension;
import com.example.examplemod.flight.FlightMath;
import com.example.examplemod.flight.AscentProfile;
import net.minecraft.client.Minecraft;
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

    private ShaderpackBridge() {}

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
                || !(client.level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)
                    || client.level.dimension().equals(SpaceDimension.SPACE_DIMENSION))) return null;
        try { return "RocketFlow_ROCKET".equals(PACK_NAME.invoke(null)) ? OVERWORLD_PIPELINE : null; }
        catch (ReflectiveOperationException error) { return null; }
    }

    public static boolean isActive() {
        if (PACK_ACTIVE == null) return false;
        try { return (boolean) PACK_ACTIVE.invoke(null); }
        catch (ReflectiveOperationException error) { return false; }
    }

    public static int uniformRegistrations() { return uniformRegistrations; }
    public static int terrainPatchReuses() { return terrainPatchReuses; }
    public static void recordTerrainPatchReuse() { terrainPatchReuses++; }

    public static double altitude() {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) return 0;
        return FlightMath.altitude(client.gameRenderer.getMainCamera().getPosition().y,
                client.level.dimension().equals(SpaceDimension.SPACE_DIMENSION),
                ClientFlightState.transitionAltitude());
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
            scalar.invoke(holder, perFrame, "rocketTransitionAltitude", (DoubleSupplier) ClientFlightState::transitionAltitude);
            scalar.invoke(holder, perFrame, "rocketReferenceAltitude", (DoubleSupplier) () ->
                    AscentProfile.referenceHeight(altitude(), ClientFlightState.transitionAltitude()));
            scalar.invoke(holder, perFrame, "rocketTerrainHeight", (DoubleSupplier) () ->
                    AscentProfile.terrainHeight(altitude(), ClientFlightState.transitionAltitude()));
            scalar.invoke(holder, perFrame, "rocketCloudWeight", (DoubleSupplier) () -> AscentProfile.clouds(altitude()));
            integer.invoke(holder, perFrame, "rocketWorldTime", (IntSupplier) () -> {
                var clock = AtmosphereRenderer.visualLevel();
                int actual = clock == null ? 6000 : (int) Math.floorMod(clock.getDayTime(), 24000L);
                int offset = Math.floorMod(6000 - actual + 12000, 24000) - 12000;
                float weight = AscentProfile.orbitalLight(altitude(), ClientFlightState.transitionAltitude());
                return Math.floorMod(actual + Math.round(offset * weight), 24000);
            });
            integer.invoke(holder, perFrame, "rocketMoonPhase", (IntSupplier) () -> {
                var clock = AtmosphereRenderer.visualLevel();
                return clock == null ? 0 : clock.getMoonPhase();
            });
            integer.invoke(holder, perFrame, "rocketSpacePass", (IntSupplier) () -> {
                Minecraft client = Minecraft.getInstance();
                return client.level != null && (client.level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)
                        || client.level.dimension().equals(SpaceDimension.SPACE_DIMENSION)) ? 1 : 0;
            });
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
