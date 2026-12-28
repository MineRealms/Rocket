package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.client.flight.ClientFlightState;
import cn.minerealms.ImmersiveAstra.flight.AscentProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.entity.Entity;
import org.joml.Vector3f;

/** Shared exposure and fog transition for the Earth ascent and the return leg. */
public final class FlightLighting {
    private FlightLighting() {}

    static float vacuumWeight() {
        var level = Minecraft.getInstance().level;
        if (level == null || !EarthOrbitVisuals.supported(level.dimension())) return 0;
        return AscentProfile.orbitalLight(ShaderpackBridge.altitude(), ClientFlightState.transitionAltitude());
    }

    /** Above build height the packed sky sample can wrap. In orbit there is no skylight layer at all. */
    public static int vehicleLight(Entity craft, int packed) {
        var level = craft.level();
        if (EarthOrbitVisuals.orbit(level.dimension()) ||
                (level.dimensionType().hasSkyLight() && craft.getY() > level.getMaxBuildHeight() + 64))
            return LightTexture.pack(LightTexture.block(packed), 15);
        return packed;
    }

    /** Vanilla iterates the 16x16 lightmap starting at (0,0). Sample the sky only once per update. */
    static final class Lightmap {
        private float weight;
        private float daylight;

        void adjust(ClientLevel level, float partialTick, float blockFlicker, int block, int sky, Vector3f colors) {
            if (block == 0 && sky == 0) {
                weight = ClientStationScene.active() ? 1 : vacuumWeight();
                daylight = weight > 0 ? ClientStationScene.groundLight() : 0;
            }
            if (weight <= 0) return;
            float direct = LightTexture.getBrightness(level.dimensionType(), sky) * daylight;
            float lamp = LightTexture.getBrightness(level.dimensionType(), block) * blockFlicker;
            float darkness = Minecraft.getInstance().gameRenderer.getDarkenWorldAmount(partialTick);
            var orbital = new Vector3f(lamp + direct, lamp * ((lamp * .6f + .4f) * .6f + .4f) + direct,
                    lamp * (lamp * lamp * .6f + .4f) + direct);
            orbital.mul(.96f).add(.03f, .03f, .03f);
            orbital.mul(1 - .3f * darkness, 1 - .4f * darkness, 1 - .4f * darkness);
            colors.lerp(orbital, weight);
        }
    }
}
