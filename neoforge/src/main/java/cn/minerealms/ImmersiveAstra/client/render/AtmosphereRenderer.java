package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.belt.vessel.VesselView;
import cn.minerealms.ImmersiveAstra.client.flight.ClientFlightState;
import cn.minerealms.ImmersiveAstra.flight.FlightMath;
import cn.minerealms.ImmersiveAstra.flight.AscentProfile;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class AtmosphereRenderer {
    private AtmosphereRenderer() {}

    public static long visualDayTime() { return FlightSky.dayTime(); }
    public static int visualMoonPhase() { return FlightSky.moonPhase(); }

    public static Vector3f sunDirection(float partialTick) {
        return sunDirection(partialTick, ClientFlightState.altitude(partialTick));
    }

    public static Vector3f sunDirection(float partialTick, double height) {
        Vector3f transitional = ClientStationScene.transitionalSun();
        if (transitional != null) return transitional;
        if (ClientStationScene.active()) return ClientStationScene.sun();
        return ascentSunDirection(partialTick, height);
    }

    static Vector3f ascentSunDirection(float partialTick, double height) {
        float angle = FlightSky.sunAngle(partialTick);
        Vector3f daylight = new Vector3f(-0.22f, 0.88f, 0.42f).normalize();
        return new Vector3f(-Mth.sin(angle), Mth.cos(angle), 0)
                .lerp(daylight, AscentProfile.orbitalLight(height, ClientFlightState.transitionAltitude())).normalize();
    }

    public static float airHeight(double height) {
        if (!Double.isFinite(height)) return 0.05f;
        double t = Mth.clamp((height - 64) / (ClientFlightState.transitionAltitude() - 64), 0, 1);
        return (float) (0.05 + 120 * Math.pow(t, 2.05));
    }

    public static float darkness(double height) {
        return FlightMath.smoothRange(airHeight(height), 8, 90);
    }

    static VesselView cabin(net.minecraft.world.phys.Vec3 camera){
        var level=Minecraft.getInstance().level;
        if(level==null||!level.dimension().equals(cn.minerealms.ImmersiveAstra.belt.vessel.Vessels.WORLD))return null;
        var views=level.getEntitiesOfClass(VesselView.class,
                new net.minecraft.world.phys.AABB(camera,camera).inflate(48),v->v.isVista()&&!v.isRemoved());
        return views.isEmpty()?null:views.get(0);
    }

    static void render(RenderLevelStageEvent event, double height, float opacity, VesselView cabin) {
        if (!Double.isFinite(height)) return;
        ShaderInstance shader = OrbitShaders.sky();
        Minecraft client = Minecraft.getInstance();
        if (shader == null || client.level == null) return;
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        // At AFTER_SKY the event pose is empty. The camera rotation is in the event model-view.
        Matrix4f view = new Matrix4f(event.getModelViewMatrix()).mul(event.getPoseStack().last().pose());
        if (cabin != null) view.rotate(cabin.sceneRotation(partialTick));
        var inverse = SkyProjection.inverse(event.getProjectionMatrix(), view);
        var skyMatrix = shader.getUniform("SkyViewProjectionInverse");
        if (skyMatrix == null || !inverse.isFinite()) return;
        skyMatrix.set(inverse);
        var profile = PlanetVisuals.profile(client.level);
        shader.getUniform("AstraPlanetActive").set(profile == null ? 0f : 1f);
        if (profile != null) {
            shader.getUniform("AstraPlanetSky").set(PlanetVisuals.rgb(profile.sky()));
            shader.getUniform("AstraPlanetFog").set(PlanetVisuals.rgb(profile.fog()));
            shader.getUniform("AstraPlanetSun").set(PlanetVisuals.rgb(profile.sun()));
            shader.getUniform("AstraPlanetSunDirection").set(PlanetVisuals.sunDirection(client.level));
            shader.getUniform("AstraPlanetDaylight").set(PlanetVisuals.daylight(client.level));
            shader.getUniform("AstraPlanetSunDisc").set(PlanetVisuals.sunDisc(client));
            shader.getUniform("AstraPlanetParentDirection").set(PlanetVisuals.parentDirection(client.level));
            shader.getUniform("AstraPlanetSkyBody").set(PlanetVisuals.skyBody(client.level));
            shader.getUniform("AstraPlanetHaze").set(PlanetVisuals.skyHaze(client.level));
        }
        Vector3f sun = sunDirection(partialTick, height);
        shader.getUniform("AirHeight").set(airHeight(height));
        shader.getUniform("EarthAltitudeKm").set(EarthOrbitVisuals.altitudeKm(height));
        shader.getUniform("SunDirection").set(sun.x, sun.y, sun.z);
        shader.getUniform("SkyOpacity").set(opacity);
        shader.getUniform("MoonPhase").set((float) FlightSky.moonPhase());
        shader.getUniform("OrbitFade").set(FlightMath.orbitBlend(height, ClientFlightState.transitionAltitude()));
        shader.getUniform("RainWeight").set(FlightSky.rain(partialTick));
        shader.getUniform("ReferenceAltitude").set((float) AscentProfile.referenceHeight(height, ClientFlightState.transitionAltitude()));
        OrbitalTerrainRenderer.prepareSky(shader, client.gameRenderer.getMainCamera().getPosition(), height);
        shader.getUniform("AstraSceneActive").set(ClientStationScene.active()?1f:0f);
        shader.getUniform("AstraSun").set(sun);
        shader.getUniform("AstraSunRadius").set((float)ClientStationScene.sunRadius());
        shader.getUniform("AstraEarth").set(EarthOrbitVisuals.earth(height));
        shader.getUniform("AstraMoon").set(ClientStationScene.moon());
        shader.getUniform("AstraLocalBody").set(ClientStationScene.localBody());
        shader.getUniform("AstraLocalRadius").set((float)ClientStationScene.localRadius());
        shader.getUniform("AstraLocalColor").set(ClientStationScene.localColor());
        shader.getUniform("AstraSurfaceAir").set(ClientStationScene.surfaceAir());
        if (cabin != null) {
            var sky = CabinSky.sample(cabin, partialTick);
            shader.getUniform("AstraPlanetActive").set(0f);
            shader.getUniform("AstraSceneActive").set(1f);
            shader.getUniform("AstraEarth").set(sky.earth());
            shader.getUniform("AstraSun").set(sky.sun());
            shader.getUniform("AstraSunRadius").set(sky.radius());
            shader.getUniform("AstraMoon").set(sky.moon());
            shader.getUniform("AstraSurfaceAir").set(0f,0f,0f);
            shader.getUniform("AstraLocalRadius").set(0f);
        }
        RenderSystem.setShader(OrbitShaders::sky);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION);
        buffer.addVertex(-1, -1, 0);
        buffer.addVertex(3, -1, 0);
        buffer.addVertex(-1, 3, 0);
        BufferUploader.drawWithShader(buffer.buildOrThrow());
    }
}
