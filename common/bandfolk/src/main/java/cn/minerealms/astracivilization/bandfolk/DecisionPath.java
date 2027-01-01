package cn.minerealms.astracivilization.bandfolk;

import com.mojang.math.Axis;
import java.util.Arrays;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import static cn.minerealms.astracivilization.bandfolk.DecisionScreen.text;

/** An orthographic view in the hand's local block coordinates. No terrain or client-world lookups. */
final class DecisionPath {
    private static final int MINT = 0xFF9AE3BC, GOLD = 0xFFF4C77B, INK = 0xFFE7E6D6;
    private static final int EDGE = 0xFF446259, TRACK = 0xFF8FDFF5;
    private static final int STRIP = 18;
    private record Point(double x, double y, double z) {}
    private final Point[] world = new Point[DecisionWatch.ROUTE_NODES + 1];
    private final Point[] projected = new Point[world.length], floor = new Point[world.length];

    private byte[] route;
    private boolean partial;
    private int count, length, x0, x1, y0, y1, z0, z1;
    private double yaw, pitch, zoom;
    private double ca, sa, cp, sp, scale, centerX, centerY, centerZ, screenX, screenY;

    DecisionPath() { reset(); }

    void reset() { yaw = -0.65; pitch = 0.61; zoom = 1; }
    void rotate(double dx, double dy) {
        yaw += dx * 0.015;
        pitch = Mth.clamp(pitch + dy * 0.012, 0.15, 1.48);
    }
    void zoom(double amount) { zoom = Mth.clamp(zoom * Math.pow(1.15, amount), 0.6, 3.0); }

    void update(CompoundTag data) {
        if (!data.contains("Route", Tag.TAG_BYTE_ARRAY)) return;
        var bytes = data.getByteArray("Route");
        if (bytes.length > DecisionWatch.ROUTE_NODES * 3 || bytes.length % 3 != 0) bytes = new byte[0];
        partial = data.getBoolean("Partial");
        if (Arrays.equals(route, bytes)) return;
        route = bytes;
        x0 = x1 = y0 = y1 = z0 = z1 = count = 0;
        world[0] = new Point(0, 0, 0);
        double distance = 0;
        for (int i = 0; i < bytes.length; i += 3) {
            int x = bytes[i], y = bytes[i + 1], z = bytes[i + 2];
            Point prev = world[count];
            if (x == prev.x && y == prev.y && z == prev.z) continue;
            distance += Math.hypot(Math.hypot(x - prev.x, z - prev.z), y - prev.y);
            world[++count] = new Point(x, y, z);
            x0 = Math.min(x0, x); x1 = Math.max(x1, x);
            y0 = Math.min(y0, y); y1 = Math.max(y1, y);
            z0 = Math.min(z0, z); z1 = Math.max(z1, z);
        }
        length = (int) Math.round(distance);
    }

    private void camera(int x, int y, int w, int h) {
        ca = Math.cos(yaw); sa = Math.sin(yaw);
        cp = Math.cos(pitch); sp = Math.sin(pitch);
        centerX = (x0 + x1) * 0.5;
        centerY = (y0 + y1 - 1) * 0.5;
        centerZ = (z0 + z1) * 0.5;
        screenX = x + w * 0.5;
        screenY = y + h * 0.5;
        double dx = x1 - x0 + 2, dz = z1 - z0 + 2;
        double width = Math.abs(ca) * dx + Math.abs(sa) * dz;
        double height = sp * (Math.abs(sa) * dx + Math.abs(ca) * dz) + cp * (y1 - y0 + 1);
        scale = zoom * Math.min((w - 44) / width, (h - 18) / height);
    }

    private Point project(double x, double y, double z) {
        x -= centerX; y -= centerY; z -= centerZ;
        double depth = sa * x + ca * z;
        return new Point(screenX + (ca * x - sa * z) * scale, screenY + (depth * sp - y * cp) * scale,
                64 + (depth * cp + y * sp) * 0.4);
    }

    // The third coordinate of each segment participates in the depth test at crossings.
    private static void segment(GuiGraphics g, Point a, Point b, double thickness, int color, boolean ground) {
        double dx = b.x - a.x, dy = b.y - a.y, dz = ground ? 0 : b.z - a.z;
        double span = Math.hypot(dx, dy);
        if (span < 0.1) return;
        var pose = g.pose();
        pose.pushPose();
        pose.translate(a.x, a.y, ground ? 1 : a.z);
        pose.mulPose(Axis.ZP.rotation((float) Math.atan2(dy, dx)));
        if (dz != 0) pose.mulPose(Axis.YP.rotation((float) -Math.atan2(dz, span)));
        pose.scale((float) Math.hypot(span, dz), (float) thickness / 2, 1);
        g.fill(0, -1, 1, 1, color);
        pose.popPose();
    }

    private void drawGrid(GuiGraphics g) {
        int step = 1;
        while (Math.max(x1 - x0, z1 - z0) > 11 * step) step *= 2;
        int base = y0 - 1;
        for (int x = -Math.floorDiv(-x0, step) * step; x <= x1; x += step)
            segment(g, project(x, base, z0 - 1), project(x, base, z1 + 1), 1, x == 0 ? EDGE : 0xFF2D423F, true);
        for (int z = -Math.floorDiv(-z0, step) * step; z <= z1; z += step)
            segment(g, project(x0 - 1, base, z), project(x1 + 1, base, z), 1, z == 0 ? EDGE : 0xFF2D423F, true);
        var a = project(x0 - 1, base, z0 - 1);
        var b = project(x1 + 1, base, z0 - 1);
        var c = project(x1 + 1, base, z1 + 1);
        var d = project(x0 - 1, base, z1 + 1);
        segment(g, a, b, 1, EDGE, true);
        segment(g, b, c, 1, EDGE, true);
        segment(g, c, d, 1, EDGE, true);
        segment(g, d, a, 1, EDGE, true);
    }

    private void drawPath(GuiGraphics g, int hover) {
        drawGrid(g);
        for (int i = 0; i <= count; i++) {
            if (i > 0) segment(g, floor[i - 1], floor[i], 2, 0xFF416761, true);
            if (i == 0 || i == count || world[i].y != world[i - 1].y)
                segment(g, floor[i], projected[i], 1, 0xFF6C8E83, true);
        }
        for (int i = 1; i <= count; i++)
            segment(g, projected[i - 1], projected[i], 2.25, i == 1 ? MINT : TRACK, false);
        for (int i = 0; i <= count; i++) {
            var point = projected[i];
            int radius = hover == i ? 5 : i == count || i == 0 ? 4 : 2;
            int color = i == 0 ? MINT : i == count ? GOLD : TRACK;
            var pose = g.pose();
            pose.pushPose();
            pose.translate(point.x, point.y, point.z + 1);
            if (i == count) pose.mulPose(Axis.ZP.rotationDegrees(45));
            g.fill(-radius - 1, -radius - 1, radius + 1, radius + 1, hover == i ? INK : 0xFF102322);
            g.fill(-radius, -radius, radius, radius, color);
            if (i == 0) g.fill(-2, -2, 2, 2, 0xFF173D30);
            pose.popPose();
        }
    }

    // North is the projection of world -Z. Keep the compass outside the zoomed map transform.
    private void compass(GuiGraphics g, Font font, int x, int y) {
        double north = Math.atan2(-ca * sp, sa);
        double dx = Math.cos(north), dy = Math.sin(north);
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x, y, 140);
        pose.mulPose(Axis.ZP.rotation((float) north));
        g.fill(-8, -1, 0, 1, EDGE);
        g.fill(0, -2, 5, 2, GOLD);
        g.fill(5, -1, 8, 1, GOLD);
        pose.popPose();
        g.drawCenteredString(font, text("north"), x + (int) (dx * 14), y - 4 + (int) (dy * 14), INK);
    }

    Component draw(GuiGraphics g, Font font, int x, int y, int w, int h, int mx, int my) {
        g.fill(x, y, x + w, y + h, EDGE);
        g.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF132525, 0xFF1D302E);
        if (route == null || count == 0) {
            String message = route == null ? "waiting" : partial ? "far" : "idle";
            g.drawCenteredString(font, text(message), x + w / 2, y + h / 2 - 4, INK);
            return null;
        }
        int inner = h - 2 * STRIP;
        camera(x, y + STRIP, w, inner);
        int hover = -1;
        double nearest = 9;
        for (int i = 0; i <= count; i++) {
            var p = world[i];
            var pt = projected[i] = project(p.x, p.y, p.z);
            floor[i] = project(p.x, y0 - 1, p.z);
            double dist = Math.hypot(mx - pt.x, my - pt.y);
            if (dist < nearest && mx > x && mx < x + w && my > y + STRIP && my < y + h - STRIP) {
                hover = i;
                nearest = dist;
            }
        }
        int selected = hover;
        g.enableScissor(x + 1, y + STRIP, x + w - 1, y + h - STRIP);
        try {
            g.drawManaged(() -> drawPath(g, selected));
        } finally {
            g.disableScissor();
        }
        compass(g, font, x + 23, y + STRIP + 23);
        g.fill(x + 1, y + 1, x + w - 1, y + STRIP, 0xFF30433C);
        g.drawString(font, text(partial ? "partial" : "path"), x + 8, y + 5, partial ? GOLD : MINT, false);
        var caption = text("nodes", count, length);
        g.drawString(font, caption, x + w - 8 - font.width(caption), y + 5, INK, false);
        int bottom = y + h - STRIP;
        g.fill(x + 1, bottom, x + w - 1, y + h - 1, 0xFF273934);
        int last = x + 24 + font.width(text("origin"));
        g.fill(x + 7, bottom + 6, x + 13, bottom + 12, MINT);
        g.fill(x + 9, bottom + 8, x + 11, bottom + 10, 0xFF173D30);
        g.drawString(font, text("origin"), x + 17, bottom + 5, MINT, false);
        g.fill(last, bottom + 8, last + 6, bottom + 10, GOLD);
        g.fill(last + 2, bottom + 6, last + 4, bottom + 12, GOLD);
        g.drawString(font, text("end"), last + 10, bottom + 5, GOLD, false);
        var hint = text("rotate");
        if (last + 16 + font.width(text("end")) > x + w - 8 - font.width(hint)) hint = text("compact");
        g.drawString(font, hint, x + w - 8 - font.width(hint), bottom + 5, INK, false);
        if (hover < 0) return null;
        var p = world[hover];
        return text("point", hover, (int) p.x, (int) p.y, (int) p.z);
    }
}
