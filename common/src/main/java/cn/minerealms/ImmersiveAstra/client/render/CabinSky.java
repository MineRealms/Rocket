package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.belt.vessel.VesselView;
import cn.minerealms.ImmersiveAstra.belt.vessel.Vessels;
import net.minecraft.client.Minecraft;
import org.joml.Vector3f;

/** The regular renderer rotates its pose. RocketFlow instead needs cabin-local directions. */
public record CabinSky(Vector3f earth, Vector3f moon, Vector3f sun, float radius, Vector3f axisX, Vector3f axisY) {
    public CabinSky(Vector3f earth, Vector3f moon, Vector3f sun, float radius) {
        this(earth, moon, sun, radius, new Vector3f(1,0,0), new Vector3f(0,1,0));
    }
    private static java.lang.ref.WeakReference<VesselView> cachedView = new java.lang.ref.WeakReference<>(null);
    private static int cameraId;
    private static long tick;
    private static float blend;
    private static CabinSky cached;

    static boolean inside() {
        var level = Minecraft.getInstance().level;
        return level != null && level.dimension().equals(Vessels.WORLD);
    }

    // Several independent uniforms request the same view each frame. Never retain a level or entity.
    static CabinSky shaders(float partial) {
        if (!inside()) return null;
        var client = Minecraft.getInstance();
        var camera = client.gameRenderer.getMainCamera();
        var entity = camera.getEntity();
        if (entity == null) return null;
        long now = client.level.getGameTime();
        var view = AtmosphereRenderer.cabin(camera.getPosition());
        if (view == null) return null;
        if (cached != null && cachedView.get() == view && cameraId == entity.getId() && tick == now && blend == partial) return cached;
        if (cachedView.get() != view) cachedView = new java.lang.ref.WeakReference<>(view);
        cameraId = entity.getId();
        tick = now;
        blend = partial;
        var sky = sample(view, partial);
        var rotation = view.sceneRotation(partial);
        rotation.transform(sky.axisX);
        rotation.transform(sky.axisY);
        rotation.transform(sky.earth);
        rotation.transform(sky.moon);
        rotation.transform(sky.sun);
        return cached = sky;
    }

    public static Vector3f exteriorSun(VesselView view, float partial) {
        var dock = new Vector3f(.53f, .46f, .71f).normalize();
        var belt = new Vector3f(view.vista("sunX", partial), view.vista("sunY", partial), view.vista("sunZ", partial));
        if (!belt.isFinite() || belt.lengthSquared() < 1e-6f) return dock;
        float t = Math.min(1, Math.max(0, view.vista("progress", partial) * 2));
        dock.lerp(belt.normalize(), t * t * (3 - 2 * t));
        return dock.lengthSquared() > 1e-6f ? dock.normalize() : belt;
    }

    static CabinSky sample(VesselView view, float partial) {
        float p = view.vista("progress", partial);
        float distance = 1.055f * (float) Math.exp(p * (2 + p * (4.1 + 2 * p)));
        double arc = Math.acos(1 / distance) - Math.acos(1 / 1.055f);
        float along = distance * (float) Math.sin(arc);
        float fx = view.vista("fx", partial), fz = view.vista("fz", partial);
        var earth = new Vector3f(along * (.94f * fx + .341174f * fz),
                -distance * (float) Math.cos(arc), along * (.94f * fz - .341174f * fx));
        var moon = new Vector3f(earth).mul(3.67f).add(-18f, -3f, 190f);
        return new CabinSky(earth, moon, exteriorSun(view, partial), .00465f / (1 + 1.6f * p));
    }
}
