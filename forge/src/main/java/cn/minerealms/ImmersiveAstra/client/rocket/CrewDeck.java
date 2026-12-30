package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.hv.HvMeshData;
import cn.minerealms.ImmersiveAstra.hv.HvRocketEntity;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.launch.LaunchMeshes;
import cn.minerealms.ImmersiveAstra.rocket.RocketEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/** Close-up trim and depth-tested displays in the capsule's own coordinate frame.
 * The deck follows the capsule, while the release hardware follows the physical door. */
final class CrewDeck {
    private static final int ICE = 0xffd8fbff, GOLD = 0xffffc25c, GREEN = 0xff82ffca;
    private static final int BLUE = 0xff87d9fc, DIM = 0xff436477, WARN = 0xffff755b;

    private CrewDeck() {}

    private static final RenderType LAMPS = RenderType.eyes(ResourceLocation.fromNamespaceAndPath(
            "immersiveastra", "spacecraft/cockpit/instruments.png"));

    // Sample once at the rendered pivot, before the local mesh transforms. A fast
    // craft's latest packet can be far away from the pose submitted for this frame.
    static double distanceSquared(PoseStack pose) {
        var view = pose.last().pose();
        double x = view.m30(), y = view.m31(), z = view.m32();
        return x * x + y * y + z * z;
    }

    private static boolean trim(String type, Vec3 slide, boolean lights, PoseStack pose,
                                MultiBufferSource out, int light, float partial) {
        if (!LaunchMeshes.available()) return false;
        int interior = lights ? LightTexture.FULL_BRIGHT : light;
        String base = "cockpit/" + type;
        boolean deck = NativeLaunchRenderer.drawResource(base + "_deck", pose, out, interior, partial);
        NativeLaunchRenderer.drawResource(base + "_frame", pose, out, interior, partial);
        pose.pushPose();
        pose.translate(slide.x, slide.y, slide.z);
        NativeLaunchRenderer.drawResource(base + "_door", pose, out, interior, partial);
        pose.popPose();
        return deck;
    }

    static boolean flightSkin(HvRocketEntity ship, double distanceSquared) {
        if (distanceSquared > 160 * 160 || !LaunchMeshes.available()) return false;
        String phase = ship.state().getString("Phase");
        return !phase.equals("PAD") && !phase.equals("LANDED") && !phase.equals("FAILED")
                && !(ship.state().getInt("Docking")==3 && !ship.axialBerth());
    }

    static void medium(HvRocketEntity ship, String part, PoseStack pose, MultiBufferSource out, int light, float partial,
                       double distance, boolean flightSkin) {
        if (!LaunchMeshes.available() || distance > 160 * 160) return;
        if (!part.equals("c20_capsule")) {
            if (part.equals("c20_stage1") || part.equals("c20_stage2") || part.equals("c20_service"))
                NativeLaunchRenderer.drawResource("cockpit/" + part + "_trim", pose, out, light, partial);
            return;
        }
        NativeLaunchRenderer.drawResource("cockpit/c20_shell", pose, out, light, partial);
        if (flightSkin) NativeLaunchRenderer.drawResource("cockpit/c20_flight_skin", pose, out, light, partial);
        if (distance > 112 * 112) return;
        var t = ship.state();
        var motion = HvMeshData.partOrigin(ship, "c20_hatch", Vec3.ZERO);
        boolean powered = t.getDouble("Energy") > 0;
        if (flightSkin) {
            if (!NativeLaunchRenderer.drawResource("cockpit/c20_deck", pose, out, powered ? LightTexture.FULL_BRIGHT : light, partial)
                    || !powered) return;
        } else {
        if (!trim("c20", motion, powered, pose, out, light, partial) || !powered) return;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(90));
        int indicator = t.getBoolean("PressureHatch") ? GOLD : t.getInt("Docking") == 3 ? GREEN : BLUE;
        for (float side : new float[]{-1,1}) {
            lightQuad(pose, out, side * 1.344f - .044f, 2.75f, 2.435f, .088f, -1.96f, 0, indicator);
        }
        pose.popPose();
        }
        if (distance > 28 * 28) return;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180));
        for (float side : new float[]{-1,1}) {
            lightQuad(pose, out, side * 1.53f - .28f, 1.58f, -1.99f, .56f, -.035f, 0, BLUE);
            lightQuad(pose, out, side * .94f - .017f, 2.96f, -1.972f, .034f, -.79f, 0, ICE);
        }
        for (int i=-1; i<=1; i++)
            lightQuad(pose, out, i*.703f-.07f, 1.881f, -1.226f, .14f, -.026f, 0, GREEN);
        var panel = new Panel(pose, out, true);
        double throttle = t.getDouble("Throttle");
        panel.begin(-1, I18n.get("ia.ui.deck.propulsion"));
        panel.text(I18n.get("ia.ui.deck.throttle"), 5, 19, BLUE);
        panel.right(format("%.0f%%", throttle * 100), 16, 1.6f, ICE);
        panel.meter(31, throttle);
        panel.row(42, I18n.get("ia.ui.deck.mass"), format("%.1f t", t.getDouble("Propellant") / 1000), ICE);
        panel.row(57, I18n.get("ia.ui.deck.power"), percent(t.getDouble("Energy") / HvVehicle.C20.batteryEu), GREEN);
        panel.end();

        panel.begin(0, I18n.get("ia.ui.deck.c20"));
        panel.center(net.minecraft.network.chat.Component.translatableWithFallback(
                "ia.ui.deck.phase." + t.getString("Phase"), t.getString("Phase")).getString(), 16, 1.25f, t.getString("Failure").isEmpty() ? GOLD : WARN);
        double alt = t.getDouble("Altitude");
        panel.center(Math.abs(alt) < 1000 ? format("%.0f m", alt) : format("%.1f km", alt / 1000), 32, 1.65f, ICE);
        panel.row(57, I18n.get("ia.ui.deck.pitch"), format("%+.1f", t.getFloat("Pitch")), BLUE);
        panel.end();

        panel.begin(1, I18n.get("ia.ui.deck.crew"));
        int docking = t.getInt("Docking");
        String status = switch (docking) {
            case 1 -> I18n.get("ia.ui.deck.approach");
            case 2 -> I18n.get("ia.ui.deck.capture");
            case 3 -> I18n.get("ia.ui.deck.docked");
            default -> t.getBoolean("Free") ? I18n.get("ia.ui.deck.free") : I18n.get("ia.ui.deck.seated");
        };
        panel.center(status, 16, 1.24f, docking == 3 ? GREEN : GOLD);
        panel.row(31, "O2", percent(t.getDouble("CabinOxygen") / 3600), ICE);
        panel.meter(43, t.getDouble("CabinOxygen") / 3600);
        boolean open = t.getBoolean("PressureHatch");
        panel.row(57, I18n.get("ia.ui.deck.hatch"), open ? I18n.get("ia.ui.deck.open") : I18n.get("ia.ui.deck.closed"), open ? GOLD : GREEN);
        panel.end();
        pose.popPose();
    }

    static void large(RocketEntity ship, PoseStack pose, MultiBufferSource out, int light, float partial,
                      double distanceSquared) {
        if (distanceSquared > 112 * 112) return;
        var t = ship.telemetry();
        trim("s50", new Vec3(0, 0, ship.pressureHatchRetraction()), t.getBoolean("Lights"), pose, out, light, partial);
        var panel = new Panel(pose, out, false);
        boolean nav = t.getBoolean("NavigationValid");
        boolean orbit = t.getBoolean("OrbitAvailable");
        panel.begin(-1, I18n.get("immersiveastra.phase." + ship.phase().name().toLowerCase(Locale.ROOT)));
        panel.row(15, nav ? I18n.get("ia.ui.deck.altitude") : I18n.get("ia.ui.deck.radar"), nav ? format("%.1f km", t.getDouble("Altitude") / 1000)
                : t.getBoolean("RadarValid") ? format("%.1f m", t.getDouble("RadarAltitude")) : "--", ICE);
        panel.row(27, nav ? I18n.get("ia.ui.deck.speed") : I18n.get("ia.ui.deck.body"), format("%.1f m/s", t.getDouble(nav ? "Speed" : "WorldSpeed")), ICE);
        panel.row(39, I18n.get("ia.ui.deck.vertical"), format("%.1f m/s", t.getDouble(nav ? "VerticalSpeed" : "WorldVerticalSpeed")), ICE);
        panel.row(56, I18n.get("ia.ui.deck.met"), t.getInt("MissionTicks") / 20 + " s", GOLD);
        panel.end();

        panel.begin(0, I18n.get("ia.ui.deck.navigation"));
        panel.row(15, I18n.get("ia.ui.deck.pe"), orbit ? format("%.1f km", t.getDouble("Periapsis") / 1000) : "--", ICE);
        panel.row(27, I18n.get("ia.ui.deck.ap"), orbit ? format("%.1f km", t.getDouble("Apoapsis") / 1000) : "--", ICE);
        panel.row(39, I18n.get("ia.ui.deck.sps"), format("%.1f m/s", t.getDouble("DeltaV")), ICE);
        panel.center(switch (t.getString("TelemetryMode")) {
            case "RETURN" -> I18n.get("ia.ui.deck.return");
            case "SURFACE" -> I18n.get("ia.ui.deck.surface");
            default -> t.getBoolean("SafeOrbit") ? I18n.get("ia.ui.deck.safe") : nav ? I18n.get("ia.ui.deck.pending") : I18n.get("ia.ui.deck.unavailable");
        }, 56, 1.08f, t.getBoolean("SafeOrbit") ? GREEN : GOLD);
        panel.end();

        panel.begin(1, I18n.get("ia.ui.deck.systems"));
        panel.row(15, I18n.get("ia.ui.deck.fuel") + " " + percent(t.getDouble("Fuel")), "RCS " + percent(t.getDouble("Rcs")), GREEN);
        panel.row(27, I18n.get("ia.ui.deck.power") + " " + percent(t.getDouble("Power")), "O2 " + percent(t.getDouble("Oxygen")), ICE);
        panel.row(39, I18n.get("ia.ui.deck.cabin"), format("%.1f kPa", t.getDouble("Pressure")), ICE);
        panel.center(ship.isCabinFree() ? I18n.get("ia.ui.deck.free") : I18n.get("ia.ui.deck.secured"), 56, 1, GOLD);
        panel.end();
    }

    private static String format(String pattern, Object... values) {
        return String.format(Locale.ROOT, pattern, values);
    }

    private static String percent(double n) {
        return Math.round(n * 100) + "%";
    }

    // The additive eyes pass keeps the LCD legible in orbital shadow. It retains
    // the depth test so the opaque hull and the instrument bezels still occlude it.
    private static void lightQuad(PoseStack pose, MultiBufferSource out, float x, float y, float z,
                                  float width, float height, int code, int rgb) {
        VertexConsumer v = out.getBuffer(LAMPS);
        float u = (code % 16 * 32 + 1) / 512f, t = (code / 16 * 32 + 1) / 256f;
        for (int i = 0; i < 4; i++) {
            boolean right = i >= 2, lower = i == 1 || i == 2;
            v.vertex(pose.last().pose(), x + (right ? width : 0), y + (lower ? height : 0), z)
                    .color((rgb >> 16 & 255) / 390f, (rgb >> 8 & 255) / 390f, (rgb & 255) / 390f, 1f)
                    .uv(u + (right ? 30/512f : 0), t + (lower ? 30/256f : 0))
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                    .normal(pose.last().normal(), 0, 0, 1).endVertex();
        }
    }

    private record Panel(PoseStack pose, MultiBufferSource out, boolean medium) {
        private static final int HEIGHT = 70;
        private int width() { return medium ? 100 : 128; }
        private Font font() { return Minecraft.getInstance().font; }

        void begin(int index, String title) {
            pose.pushPose();
            float scale = medium ? .00558f : .00902f;
            pose.translate(index * (medium ? .703 : 1.55) - width() * scale / 2,
                    (medium ? 1.623 : -.30) + HEIGHT * scale / 2, medium ? -1.293 : -1.051);
            pose.scale(scale, -scale, scale);
            center(title, 2, 1, BLUE);
        }

        void end() { pose.popPose(); }

        private static boolean atlasText(String text) {
            for (int i = 0; i < text.length(); i++) {
                if (text.charAt(i) > 127) return false;
            }
            return true;
        }

        void text(String value, float x, float y, int color) {
            // The emissive instrument atlas only covers ASCII. Use the game font for CJK.
            if (medium && atlasText(value)) {
                for (int i = 0; i < value.length(); i++) {
                    char glyph = value.charAt(i);
                    float advance = font().width(String.valueOf(glyph));
                    if (glyph != ' ') lightQuad(pose, out, x + advance/2 - 4.5f, y - 1, 0, 9, 11, glyph, color);
                    x += advance;
                }
                return;
            }
            font().drawInBatch(value, x, y, color, false, pose.last().pose(), out, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        }

        void center(String value, int y, float scale, int color) {
            scale = Math.min(scale, (width() - 8f) / Math.max(1, font().width(value)));
            scaled(value, (width() - font().width(value) * scale) / 2, y, scale, color);
        }

        void right(String value, int y, float scale, int color) {
            scaled(value, width() - 5 - font().width(value) * scale, y, scale, color);
        }

        void scaled(String value, float x, int y, float scale, int color) {
            pose.pushPose();
            pose.translate(x, y, 0);
            pose.scale(scale, scale, scale);
            text(value, 0, 0, color);
            pose.popPose();
        }

        void row(int y, String name, String value, int color) {
            text(name, 5, y, BLUE);
            right(value, y, Math.min(1, (width() - 13f - font().width(name)) / Math.max(1, font().width(value))), color);
        }

        void meter(int y, double fraction) {
            int fill = (int) Math.round(Mth.clamp(fraction, 0, 1) * 18);
            for (int i = 0; i < 18; i++) text("|", 6 + i * 5, y, i < fill ? GREEN : DIM);
        }
    }
}
