package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/** Screen-relative hull bearings. The turret and the third-person camera are free to look away. */
final class TankDashboard {
    private static final int FRONT = 0xff7dcfff, REAR = 0xffffb461, WHITE = 0xffedf6ff;
    private static final int DIM = 0xff99b4cb, DANGER = 0xffff736b;

    private TankDashboard() {}

    static void draw(GuiGraphics g, Player driver, ArmoredVehicle tank, float partial) {
        var mc = Minecraft.getInstance();
        var font = mc.font;
        var travel = tank.clientTravel();
        boolean reverse = travel < -.007f;
        var gear = text(reverse ? "reverse" : travel > .007f ? "forward" : "stopped");
        var mode = text(tank.climbing() ? "climb" : "normal");
        var hull = text("hull", Mth.ceil(tank.integrity()), (int) ArmoredVehicle.MAX_INTEGRITY);
        boolean creative = driver.getAbilities().instabuild;
        int count = creative ? -1 : driver.getInventory().countItem(ArmoredVehicles.FIELD_ROUND.get());
        var ammo = text("rounds", creative ? "\u221e" : Integer.toString(count));

        int cx = 32, cy = Math.max(32, g.guiHeight() - 85);
        int x = cx + 27;
        int width = Math.max(font.width(gear) + 14 + font.width(mode), Math.max(font.width(hull), font.width(ammo)));
        g.fill(6, cy - 25, x + width + 7, cy + 25, 0xce091624);
        g.fill(6, cy - 25, 8, cy + 25, reverse ? REAR : FRONT);
        g.fill(x - 4, cy - 18, x - 3, cy + 18, 0x664788b4);
        g.drawString(font, gear, x, cy - 17, reverse ? REAR : FRONT, false);
        g.drawString(font, mode, x + width - font.width(mode), cy - 17, DIM, false);
        g.drawString(font, hull, x, cy - 4, tank.integrity() <= ArmoredVehicle.MAX_INTEGRITY * .25f ? DANGER : WHITE, false);
        g.drawString(font, ammo, x, cy + 9, count == 0 ? DANGER : WHITE, false);

        float hullYaw = Mth.rotLerp(partial, tank.yRotO, tank.getYRot());
        float angle = Mth.wrapDegrees(hullYaw - mc.gameRenderer.getMainCamera().getYRot()) * Mth.DEG_TO_RAD;
        float dx = Mth.sin(angle), dy = -Mth.cos(angle);
        for (int i = -9; i <= 9; i++) {
            int px = cx + Math.round(i * dx), py = cy + Math.round(i * dy);
            g.fill(px - 1, py - 1, px + 2, py + 2, i > 0 ? FRONT : REAR);
        }
        g.fill(cx - 2, cy - 2, cx + 3, cy + 3, WHITE);
        int ox = Math.round(dx * 16), oy = Math.round(dy * 16);
        g.drawCenteredString(font, text("front"), cx + ox, cy + oy - 4, FRONT);
        g.drawCenteredString(font, text("rear"), cx - ox, cy - oy - 4, REAR);
    }

    private static Component text(String name, Object... args) {
        return Component.translatable("sight.immersiveastra." + name, args);
    }
}
