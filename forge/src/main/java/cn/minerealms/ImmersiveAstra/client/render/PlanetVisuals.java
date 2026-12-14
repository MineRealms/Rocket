package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.core.celestial.PlanetEnvironment;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FogType;
import org.joml.Vector3f;

/** Shared inputs for the vanilla lightmap and both sky renderers. */
public final class PlanetVisuals {
    private PlanetVisuals() {}

    public static PlanetEnvironment.Profile profile(ResourceKey<Level> dimension) {
        return Level.OVERWORLD.equals(dimension) ? null : PlanetEnvironment.profile(dimension.location().toString());
    }

    public static PlanetEnvironment.Profile profile(ClientLevel level) {
        return level == null ? null : profile(level.dimension());
    }

    public static boolean obscured(Camera camera) {
        return camera.getEntity() instanceof LivingEntity viewer
                && (viewer.hasEffect(MobEffects.BLINDNESS) || viewer.hasEffect(MobEffects.DARKNESS));
    }

    public static boolean clearView(Camera camera) {
        return camera.getFluidInCamera() == FogType.NONE && !obscured(camera);
    }

    public static Vector3f rgb(int color) {
        return new Vector3f((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f);
    }

    public static float daylight(ClientLevel level) {
        return level == null ? 0 : Mth.clamp((float) PlanetEnvironment.daylight(
                level.dimension().location().toString(), level.getGameTime()), 0, 1);
    }

    public static float orbitalExposure(Minecraft client) {
        var level = client.level;
        var style = profile(level);
        if (style == null || !style.orbital() || level.dimensionType().hasSkyLight()) return 0;
        var pos = client.gameRenderer.getMainCamera().getBlockPosition();
        if (!level.hasChunkAt(pos)) return 0;
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) <= pos.getY() ? 0.8f : 0;
    }

    public static Vector3f sunDirection(ClientLevel level) {
        if (level != null) {
            var direction = PlanetEnvironment.clientSun(level.dimension().location().toString());
            if (direction != null && !direction.isNaN() && !direction.isInfinite() && direction.getNormSq() > 1e-6) {
                return new Vector3f((float) direction.getX(), (float) direction.getY(), (float) direction.getZ()).normalize();
            }
        }
        if (ClientStationScene.active()) return ClientStationScene.sun();
        float angle = level == null ? 0 : level.getSunAngle(0);
        return new Vector3f(-Mth.sin(angle), Mth.cos(angle), 0);
    }

    public static Vector3f sunDisc(Minecraft client) {
        var level = client.level;
        var disc = level == null ? null : PlanetEnvironment.clientDisc(level.dimension().location().toString());
        // Match roughly a 1.4-pixel radius at the center of the current viewport.
        double pixelAngle = 2.0 * Math.tan(Math.toRadians(client.options.fov().get()) * 0.5)
                / Math.max(1, client.getWindow().getHeight());
        if (disc != null) return new Vector3f((float) disc.sunRadius(), (float) disc.visibility(), (float) (pixelAngle * 1.4));
        float radius = ClientStationScene.active() ? (float) ClientStationScene.sunRadius() : 0.00465f;
        return new Vector3f(radius, 1, (float) (pixelAngle * 1.4));
    }

    public static Vector3f parentDirection(ClientLevel level) {
        var disc = level == null ? null : PlanetEnvironment.clientDisc(level.dimension().location().toString());
        if (disc == null) return new Vector3f();
        var direction = disc.parentDirection();
        return new Vector3f((float) direction.getX(), (float) direction.getY(), (float) direction.getZ());
    }

    public static Vector3f skyBody(ClientLevel level) {
        var style = profile(level);
        if (style == null) return new Vector3f();
        var disc = PlanetEnvironment.clientDisc(level.dimension().location().toString());
        float radius = disc == null ? 0 : (float) disc.parentRadius();
        float kind = level.dimension().equals(cn.minerealms.ImmersiveAstra.expedition.Expeditions.BELT) ? 4 : "Jupiter".equals(style.anchor()) ? 1 : "Saturn".equals(style.anchor()) ? 2 : "moon".equals(style.body()) ? 3 : 0;
        return new Vector3f(radius, kind, style.orbital() ? 1 : 0);
    }

    public static float skyHaze(ClientLevel level) {
        var style = profile(level);
        if (style == null) return 0;
        return Mth.clamp((float) (Math.log1p(Math.max(0, style.pressurePa()) / 1000.0) / Math.log1p(9200)), 0, 1);
    }

    public static Lightmap lightmap(Minecraft client) {
        var profile = profile(client.level);
        var viewer = client.player;
        if (profile == null || viewer == null || ShaderpackBridge.isActive()
                || viewer.hasEffect(MobEffects.DARKNESS) || viewer.hasEffect(MobEffects.BLINDNESS)
                || viewer.hasEffect(MobEffects.NIGHT_VISION)) return null;
        float day = daylight(client.level);
        float exposure = 0.7f + 0.3f * Mth.sqrt(Mth.clamp(profile.exposure(), 0.1f, 4f));
        float floor = Mth.clamp(profile.ambient(), 0.08f, 0.35f);
        return new Lightmap(floor, exposure, day, profile.sun(),orbitalExposure(client));
    }

    public record Lightmap(float floor, float exposure, float daylight, int sun, float orbit) {
        public int pixel(int color, int block, int sky) {
            if (orbit>0 && sky==0) sky=Math.round(orbit*15);
            if (sky <= block) return color;
            float weight = (sky - block) / 15f;
            float minimum = 255 * floor * weight;
            float gain = Mth.lerp(weight, 1f, exposure * Mth.lerp(daylight, 0.72f, 1f));
            float tint = weight * daylight * 0.13f;
            int red = channel(color, minimum, gain, tint, sun >> 16);
            int green = channel(color >> 8, minimum, gain, tint, sun >> 8);
            int blue = channel(color >> 16, minimum, gain, tint, sun);
            return (color & 0xff000000) | blue << 16 | green << 8 | red;
        }

        private static int channel(int color, float minimum, float gain, float tint, int sun) {
            float spectralGain = Mth.lerp(tint, 1f, (sun & 255) / 255f);
            float adjusted = Math.max(minimum, (color & 255) * gain * spectralGain);
            return Mth.clamp(Math.round(adjusted), 0, 255);
        }
    }
}
