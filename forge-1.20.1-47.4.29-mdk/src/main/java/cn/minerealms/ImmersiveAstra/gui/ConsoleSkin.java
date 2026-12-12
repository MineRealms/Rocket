package cn.minerealms.ImmersiveAstra.gui;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import com.lowdragmc.lowdraglib.gui.texture.ResourceBorderTexture;
import net.minecraft.resources.ResourceLocation;

/** Pixel art and colors shared by the GT terminal and the native cockpit screens. */
public final class ConsoleSkin {
    public static final int TEXT = 0xFFE5EFF5;
    public static final int MUTED = 0xFFA1BACB;
    public static final int TEAL = 0xFF83DCD5;
    public static final int AMBER = 0xFFFFC990;
    public static final int FAULT = 0xFFFFAA9B;

    private ConsoleSkin() {}

    public static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "textures/gui/console/" + name + ".png");
    }

    public static ResourceBorderTexture shell() {
        return border("shell", 48, 48, 7, 7);
    }

    public static ResourceBorderTexture header() {
        return border("header", 32, 24, 8, 10);
    }

    public static ResourceBorderTexture inset() {
        return border("inset", 24, 24, 4, 4);
    }

    public static ResourceBorderTexture button(String name) {
        return border(name, 32, 20, 6, 9);
    }

    private static ResourceBorderTexture border(String name, int width, int height, int x, int y) {
        return new ResourceBorderTexture(texture(name).toString(), width, height, x, y);
    }
}
