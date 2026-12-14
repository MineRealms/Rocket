package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.client.flight.ClientFlightState;
import cn.minerealms.ImmersiveAstra.dimension.SpaceDimension;
import cn.minerealms.ImmersiveAstra.flight.FlightMath;
import cn.minerealms.ImmersiveAstra.flight.AscentProfile;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

public final class AtmosphereRenderer {
    private static float lastSunAngle;
    private record FlightClock(long dayTime, long gameTime, long tick, boolean daylight,
                               DimensionType type, float rain) {}
    private static FlightClock pendingClock;
    private static FlightClock orbitalClock;
    private static long visualTicks;
    private AtmosphereRenderer() {}

    public static void resetClock() {
        lastSunAngle = 0;
        pendingClock = orbitalClock = null;
        visualTicks = 0;
    }

    public static void tickClock() {
        Minecraft client = Minecraft.getInstance();
        if (client.level != null && !client.isPaused()) visualTicks++;
    }

    public static void beginFlightHandoff() {
        ClientLevel level = visualLevel();
        pendingClock = level == null ? orbitalClock
                : new FlightClock(level.getDayTime(), level.getGameTime(), visualTicks,
                    level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT), level.dimensionType(), level.getRainLevel(1));
        if (level != null) lastSunAngle = level.getSunAngle(1);
    }

    public static void finishFlightHandoff() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null && EarthOrbitVisuals.orbit(level.dimension()) && pendingClock != null) {
            orbitalClock = pendingClock;
        } else orbitalClock = null;
        pendingClock = null;
    }

    public static void abortFlightHandoff() { pendingClock = null; }

    /** Space's fixed midnight is physical dimension metadata, not the flight's sky clock. */
    public static long visualDayTime() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return 6000;
        if (EarthOrbitVisuals.orbit(level.dimension()) && orbitalClock != null)
            return orbitalClock.dayTime + (orbitalClock.daylight ? Math.max(0, visualTicks - orbitalClock.tick) : 0);
        return level.getDayTime();
    }

    private static long visualGameTime() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return 0;
        if (EarthOrbitVisuals.orbit(level.dimension()) && orbitalClock != null)
            return orbitalClock.gameTime + Math.max(0, visualTicks - orbitalClock.tick);
        return level.getGameTime();
    }

    public static int visualMoonPhase() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null && EarthOrbitVisuals.orbit(level.dimension()) && orbitalClock != null)
            return orbitalClock.type.moonPhase(visualDayTime());
        return level == null ? 0 : level.getMoonPhase();
    }

    public static ClientLevel visualLevel() {
        ClientLevel level = Minecraft.getInstance().level;
        return level != null && level.dimension().equals(Level.OVERWORLD) ? level : null;
    }

    public static Vector3f sunDirection(float partialTick) {
        return sunDirection(partialTick, ClientFlightState.altitude(partialTick));
    }

    public static Vector3f sunDirection(float partialTick, double height) {
        if (ClientStationScene.active()) return ClientStationScene.sun();
        ClientLevel level = visualLevel();
        if (level != null) lastSunAngle = level.getSunAngle(partialTick);
        else if (Minecraft.getInstance().level != null
                && EarthOrbitVisuals.orbit(Minecraft.getInstance().level.dimension()) && orbitalClock != null)
            lastSunAngle = orbitalClock.type.timeOfDay(visualDayTime()) * Mth.TWO_PI;
        Vector3f daylight = new Vector3f(-0.22f, 0.88f, 0.42f).normalize();
        return new Vector3f(-Mth.sin(lastSunAngle), Mth.cos(lastSunAngle), 0)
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

    static cn.minerealms.ImmersiveAstra.belt.vessel.VesselView cabin(net.minecraft.world.phys.Vec3 camera){
        var level=Minecraft.getInstance().level;
        if(level==null||!level.dimension().equals(cn.minerealms.ImmersiveAstra.belt.vessel.Vessels.WORLD))return null;
        var views=level.getEntitiesOfClass(cn.minerealms.ImmersiveAstra.belt.vessel.VesselView.class,
                new net.minecraft.world.phys.AABB(camera,camera).inflate(48),v->v.isVista()&&!v.isRemoved());
        return views.isEmpty()?null:views.get(0);
    }

    public static void render(PoseStack pose, double height, float partialTick, float opacity) {
        if (!Double.isFinite(height)) return;
        ShaderInstance shader = OrbitShaders.sky();
        Minecraft client = Minecraft.getInstance();
        if (shader == null || client.level == null) return;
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
        ClientLevel clock = visualLevel();
        shader.getUniform("SkyViewMat").set(pose.last().pose());
        shader.getUniform("AirHeight").set(airHeight(height));
        shader.getUniform("SunDirection").set(sun.x, sun.y, sun.z);
        shader.getUniform("SkyOpacity").set(opacity);
        shader.getUniform("MoonPhase").set((float) visualMoonPhase());
        shader.getUniform("OrbitFade").set(FlightMath.orbitBlend(height, ClientFlightState.transitionAltitude()));
        shader.getUniform("RainWeight").set(clock != null ? clock.getRainLevel(partialTick)
                : orbitalClock != null ? orbitalClock.rain : 0);
        shader.getUniform("ReferenceAltitude").set((float) AscentProfile.referenceHeight(height, ClientFlightState.transitionAltitude()));
        OrbitalTerrainRenderer.prepareSky(shader, client.gameRenderer.getMainCamera().getPosition(), height);
        shader.getUniform("AstraSceneActive").set(ClientStationScene.active()?1f:0f);
        shader.getUniform("AstraSun").set(ClientStationScene.sun());
        shader.getUniform("AstraSunRadius").set((float)ClientStationScene.sunRadius());
        shader.getUniform("AstraEarth").set(ClientStationScene.earth());
        shader.getUniform("AstraMoon").set(ClientStationScene.moon());
        shader.getUniform("AstraLocalBody").set(ClientStationScene.localBody());
        shader.getUniform("AstraLocalRadius").set((float)ClientStationScene.localRadius());
        shader.getUniform("AstraLocalColor").set(ClientStationScene.localColor());
        shader.getUniform("AstraSurfaceAir").set(ClientStationScene.surfaceAir());
        var cabin=cabin(client.gameRenderer.getMainCamera().getPosition());
        if(cabin!=null){
            float p=cabin.vista("progress",partialTick);
            // Compressed orbital arc. Keep the receding limb in view without following the camera.
            float distance=1.055f*(float)Math.exp(p*(2+p*(4.1+2*p)));
            double arc=Math.acos(1/distance)-Math.acos(1/1.055f);
            float along=distance*(float)Math.sin(arc);
            float fx=cabin.vista("fx",partialTick),fz=cabin.vista("fz",partialTick);
            float ex=along*(.94f*fx+.341174f*fz),ez=along*(.94f*fz-.341174f*fx);
            float ey=-distance*(float)Math.cos(arc);
            shader.getUniform("AstraPlanetActive").set(0f);
            shader.getUniform("AstraSceneActive").set(1f);
            shader.getUniform("AstraEarth").set(ex,ey,ez);
            shader.getUniform("AstraSun").set(.53f,.46f,.71f);
            shader.getUniform("AstraSunRadius").set(.00465f/(1+1.6f*p));
            shader.getUniform("AstraMoon").set(3.67f*ex-18f,3.67f*ey-3f,3.67f*ez+190f);
            shader.getUniform("AstraSurfaceAir").set(0f,0f,0f);
            shader.getUniform("AstraLocalRadius").set(0f);
        }
        RenderSystem.setShader(OrbitShaders::sky);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        float w = 64;
        float[][][] faces = {
                {{-w,w,-w},{-w,w,w},{w,w,w},{w,w,-w}},
                {{-w,-w,w},{-w,-w,-w},{w,-w,-w},{w,-w,w}},
                {{-w,w,-w},{w,w,-w},{w,-w,-w},{-w,-w,-w}},
                {{w,w,w},{-w,w,w},{-w,-w,w},{w,-w,w}},
                {{w,w,-w},{w,w,w},{w,-w,w},{w,-w,-w}},
                {{-w,w,w},{-w,w,-w},{-w,-w,-w},{-w,-w,w}}};
        for (float[][] face : faces) for (float[] vertex : face)
            buffer.vertex(vertex[0], vertex[1], vertex[2]).endVertex();
        BufferUploader.drawWithShader(buffer.end());
    }
}
