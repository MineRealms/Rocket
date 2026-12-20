package cn.minerealms.ImmersiveAstra.client.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** Native nine-slice rendering for the shared terminal assets. */
public final class TerminalSkin {
    public static final int TEXT = 0xFFE5EFF5, MUTED = 0xFFA1BACB;
    public static final int GREEN = 0xFF91D5B0, AMBER = 0xFFFFC990, RED = 0xFFFFAA9B;
    private static final Slice SHELL = slice("shell", 48, 48, 7, 7);
    private static final Slice HEADER = slice("header", 32, 24, 8, 10);
    private static final Slice INSET = slice("inset", 24, 24, 4, 4);
    private static final Slice BUTTON = slice("button", 32, 20, 6, 9);
    private static final Slice HOVER = slice("button_hover", 32, 20, 6, 9);
    private static final Slice PRIMARY = slice("button_primary", 32, 20, 6, 9);
    private static final Slice PRIMARY_HOVER = slice("button_primary_hover", 32, 20, 6, 9);
    private static final Slice DISABLED = slice("button_disabled", 32, 20, 6, 9);

    private TerminalSkin() {}

    public static void shell(GuiGraphics g, int x, int y, int w, int h) { SHELL.draw(g, x, y, w, h); }
    public static void header(GuiGraphics g, int x, int y, int w, int h) { HEADER.draw(g, x, y, w, h); }
    public static void inset(GuiGraphics g, int x, int y, int w, int h) { INSET.draw(g, x, y, w, h); }
    public static void button(GuiGraphics g, int x, int y, int w, int h, boolean active, boolean hover, boolean primary) {
        (active ? primary ? hover ? PRIMARY_HOVER : PRIMARY : hover ? HOVER : BUTTON : DISABLED).draw(g, x, y, w, h);
    }

    public static void slot(GuiGraphics g, int x, int y) {
        g.fill(x - 1, y - 1, x + 17, y + 17, 0xFF071318);
        g.fill(x, y, x + 17, y + 17, 0xFF536871);
        g.fill(x, y, x + 16, y + 16, 0xFF172A30);
    }

    private static Slice slice(String name, int w, int h, int bx, int by) {
        return new Slice(ResourceLocation.fromNamespaceAndPath("immersiveastra", "textures/gui/console/" + name + ".png"), w, h, bx, by);
    }

    private record Slice(ResourceLocation texture, int tw, int th, int bx, int by) {
        void draw(GuiGraphics g, int x, int y, int width, int height) {
            int[] xs = {0, Math.min(bx, width / 2), width - Math.min(bx, width / 2), width};
            int[] ys = {0, Math.min(by, height / 2), height - Math.min(by, height / 2), height};
            int[] us = {0, bx, tw - bx, tw}, vs = {0, by, th - by, th};
            for (int row = 0; row < 3; row++) for (int col = 0; col < 3; col++) {
                int w = xs[col + 1] - xs[col], h = ys[row + 1] - ys[row];
                if (w > 0 && h > 0) g.blit(texture, x + xs[col], y + ys[row], w, h,
                        (float) us[col], (float) vs[row], us[col + 1] - us[col], vs[row + 1] - vs[row], tw, th);
            }
        }
    }
}
