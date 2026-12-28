package cn.minerealms.ImmersiveAstra.rocket.client;

import cn.minerealms.ImmersiveAstra.client.render.FlightLighting;
import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.rocket.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.util.*;

@EventBusSubscriber(modid = Astra.MOD_ID, value = Dist.CLIENT)
public final class RocketRenderer extends EntityRenderer<RocketEntity> {
    private static ResourceLocation asset(String path) {
        return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "spacecraft/native/" + path);
    }
    private static final ResourceLocation ATLAS = asset("square_atlas.png");
    private record Corner(Vector3f point, float u, float v, Vector3f normal) {}
    private record Surface(String part, RenderType layer, boolean glass, boolean lit, List<Corner> corners) {}
    private final List<Surface> surfaces = new ArrayList<>();

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(HeavySystems.ROCKET.get(), RocketRenderer::new);
    }

    private RocketRenderer(EntityRendererProvider.Context context) {
        super(context);
        for (String part : RocketParts.NAMES) {
            try { read(context.getResourceManager(), part); }
            catch (IOException | RuntimeException exception) {
                LogUtils.getLogger().error("Cannot load command vehicle part {}", part, exception);
            }
        }
        surfaces.sort(Comparator.comparing(Surface::glass));
    }

    /** The bundled Saturn model uses quads and triangles with position/UV pairs but no normals. */
    private void read(ResourceManager manager, String part) throws IOException {
        List<Vector3f> points = new ArrayList<>(), uv = new ArrayList<>();
        var batches = new LinkedHashMap<String, List<Corner>>();
        List<Corner> batch = null;
        try (var in = manager.openAsReader(asset("rocket_" + part + ".obj"))) {
            for (String line; (line = in.readLine()) != null; ) {
                String[] args = line.trim().split(" +");
                switch (args[0]) {
                    case "v" -> points.add(new Vector3f(Float.parseFloat(args[1]), Float.parseFloat(args[2]), -Float.parseFloat(args[3])));
                    case "vt" -> uv.add(new Vector3f(Float.parseFloat(args[1]), 1 - Float.parseFloat(args[2]), 0));
                    case "usemtl" -> batch = batches.computeIfAbsent(args[1], key -> new ArrayList<>());
                    case "f" -> {
                        if (batch == null || args.length < 4 || args.length > 5) throw new IOException("Invalid hull face");
                        Vector3f[] v = new Vector3f[4], t = new Vector3f[4];
                        for (int i = 0; i < 4; i++) {
                            String[] pair = args[Math.max(1, args.length - 1 - i)].split("/");
                            v[i] = points.get(Integer.parseInt(pair[0]) - 1);
                            t[i] = uv.get(Integer.parseInt(pair[1]) - 1);
                        }
                        var n = new Vector3f(v[1]).sub(v[0]).cross(new Vector3f(v[2]).sub(v[0]));
                        if (n.lengthSquared() < 1e-12f) continue;
                        n.normalize();
                        for (int i = 0; i < 4; i++) batch.add(new Corner(v[i], t[i].x, t[i].y, n));
                    }
                }
            }
        }
        batches.forEach((material, vertices) -> {
            boolean glass = material.equals("rocket_glass"), screen = material.equals("rocket_screen");
            var layer = glass ? RenderType.entityTranslucent(ATLAS)
                    : RenderType.entityCutoutNoCull(screen ? asset("square_panels.png") : ATLAS);
            surfaces.add(new Surface(part, layer, glass, screen || part.equals("cabin"), vertices));
        });
    }

    @Override public ResourceLocation getTextureLocation(RocketEntity entity) { return ATLAS; }

    @Override public boolean shouldRender(RocketEntity ship, Frustum camera, double x, double y, double z) {
        return ship.shouldRender(x, y, z) && camera.isVisible(new AABB(ship.getX()-24, ship.getY()-120,
                ship.getZ()-24, ship.getX()+24, ship.getY()+42, ship.getZ()+24));
    }

    @Override public void render(RocketEntity ship, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        light = FlightLighting.vehicleLight(ship, light);
        pose.pushPose();
        pose.mulPose(ship.attitude());
        for (var surface : surfaces) {
            if ((ship.parts() & RocketParts.bit(surface.part)) == 0) continue;
            pose.pushPose();
            animate(ship, surface.part, pose);
            var out = buffers.getBuffer(surface.layer);
            int brightness = surface.lit && ship.state().getBoolean("Lights") ? LightTexture.FULL_BRIGHT : light;
            var transform = pose.last();
            for (var v : surface.corners) {
                out.addVertex(transform, v.point.x, v.point.y, v.point.z)
                        .setColor(surface.glass ? 0x38ffffff : 0xffffffff).setUv(v.u, v.v)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(brightness)
                        .setNormal(transform, v.normal.x, v.normal.y, v.normal.z);
            }
            pose.popPose();
        }
        if (ship.isVehicle() && ship.state().getBoolean("Lights")) instruments(ship, pose, buffers);
        pose.popPose();
        super.render(ship, yaw, partial, pose, buffers, light);
    }

    private static void animate(RocketEntity ship, String part, PoseStack pose) {
        if (part.equals("hatch") && ship.state().getBoolean("Hatch")) {
            pose.translate(4, -.35, 1.65);
            pose.mulPose(new Quaternionf().rotationY((float)Math.toRadians(-105)));
            pose.translate(-4, .35, -1.65);
        } else if (part.startsWith("adapter") && part.length() == 8 && ship.stage() == MissionPhase.SLA_DEPLOY) {
            int i = part.charAt(7) - '1';
            float x = i == 1 ? 1 : i == 3 ? -1 : 0, z = i == 0 ? 1 : i == 2 ? -1 : 0;
            pose.translate(5*x, -17.8, 5*z);
            float angle = (float)Math.toRadians(65 * Math.min(1, ship.state().getInt("Clock") / 80f));
            pose.mulPose(new Quaternionf().rotationAxis(angle, z, 0, -x));
            pose.translate(-5*x, 17.8, -5*z);
        }
    }

    private void instruments(RocketEntity ship, PoseStack pose, MultiBufferSource buffers) {
        var tag = ship.state();
        String[][] lines = {
                {"ASC / " + ship.stage(), "ALT " + Math.round(ship.flightAltitude()) + " m",
                        "VEL " + Math.round(tag.getDouble("Speed")) + " m/s"},
                {"GUIDANCE", tag.getBoolean("Hold") ? "ATT HOLD" : "MANUAL", tag.getBoolean("Free") ? "CABIN" : "SEATED"},
                {"SYSTEMS", "PWR " + Math.round(100 * tag.getDouble("Power")) + "%",
                        "RCS " + Math.round(100 * tag.getDouble("RCS")) + "%"}};
        for (int p = 0; p < lines.length; p++) {
            pose.pushPose();
            pose.translate((p - 1) * 1.55 - .56, -.07, -1.07);
            pose.scale(.006f, -.006f, .006f);
            for (int i = 0; i < lines[p].length; i++) getFont().drawInBatch(lines[p][i], 0, i * 14,
                    i == 0 ? 0xffe1b76e : 0xff92e7c0, false, pose.last().pose(), buffers,
                    Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
    }
}
