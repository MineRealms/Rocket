package cn.minerealms.ImmersiveAstra.client.lighting;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** Nine-slice drawing with the native GUI API so lighting works with FE alone. */
record DimmerSkin(ResourceLocation texture, int textureWidth, int textureHeight, int borderX, int borderY) {
    static DimmerSkin of(String name, int width, int height, int borderX, int borderY) {
        return new DimmerSkin(ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID,
                "textures/gui/console/" + name + ".png"), width, height, borderX, borderY);
    }

    void draw(GuiGraphics graphics, int x, int y, int width, int height) {
        int bx = Math.min(borderX, width / 2);
        int by = Math.min(borderY, height / 2);
        int[] xs = {0, bx, width - bx, width};
        int[] ys = {0, by, height - by, height};
        int[] us = {0, borderX, textureWidth - borderX, textureWidth};
        int[] vs = {0, borderY, textureHeight - borderY, textureHeight};
        for (int row = 0; row < 3; row++) for (int column = 0; column < 3; column++) {
            int w = xs[column + 1] - xs[column];
            int h = ys[row + 1] - ys[row];
            if (w == 0 || h == 0) continue;
            graphics.blit(texture, x + xs[column], y + ys[row], w, h, (float) us[column], (float) vs[row],
                    us[column + 1] - us[column], vs[row + 1] - vs[row], textureWidth, textureHeight);
        }
    }
}
