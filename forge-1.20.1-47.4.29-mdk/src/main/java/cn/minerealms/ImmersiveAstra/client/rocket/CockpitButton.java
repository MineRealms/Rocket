package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.gui.ConsoleSkin;
import com.lowdragmc.lowdraglib.gui.texture.ResourceBorderTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

final class CockpitButton extends Button {
    private static final ResourceLocation SYMBOLS = ConsoleSkin.texture("symbols");
    private static final ResourceBorderTexture NORMAL = ConsoleSkin.button("button");
    private static final ResourceBorderTexture HOVERED = ConsoleSkin.button("button_hover");
    private static final ResourceBorderTexture PRIMARY = ConsoleSkin.button("button_primary");
    private static final ResourceBorderTexture PRIMARY_HOVERED = ConsoleSkin.button("button_primary_hover");
    private static final ResourceBorderTexture DISABLED = ConsoleSkin.button("button_disabled");

    enum Symbol { LAUNCH, HOLD, HARNESS, ATTITUDE, RETURN, LIGHTS, CLOSE, COCKPIT }

    private final boolean primary;
    private Symbol symbol;

    CockpitButton(int x, int y, int width, int height, Component text, Symbol symbol, boolean primary, OnPress press) {
        super(x, y, width, height, text, press, DEFAULT_NARRATION);
        this.symbol = symbol;
        this.primary = primary;
    }

    void setSymbol(Symbol symbol) {
        this.symbol = symbol;
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        boolean selected = isHoveredOrFocused();
        ResourceBorderTexture skin = !active ? DISABLED
                : primary ? selected ? PRIMARY_HOVERED : PRIMARY : selected ? HOVERED : NORMAL;
        int x = getX();
        int y = getY();
        skin.draw(graphics, mouseX, mouseY, x, y, width, height);

        var font = Minecraft.getInstance().font;
        boolean iconOnly = symbol == Symbol.CLOSE;
        String label = iconOnly ? "" : font.plainSubstrByWidth(getMessage().getString(), width - 28);
        int textWidth = font.width(label);
        int contentLeft = x + (width - 16 - (iconOnly ? 0 : textWidth + 4)) / 2;
        int color = !active ? 0xFF778E9F : primary ? ConsoleSkin.AMBER : ConsoleSkin.TEXT;
        drawSymbol(graphics, symbol, contentLeft, y + (height - 16) / 2, color);
        if (!iconOnly) {
            graphics.drawString(font, label, contentLeft + 20, y + (height - font.lineHeight) / 2,
                    !active ? 0xFF778E9F : ConsoleSkin.TEXT, false);
        }
    }

    static void drawSymbol(GuiGraphics graphics, Symbol symbol, int x, int y, int color) {
        graphics.setColor((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, 1f);
        graphics.blit(SYMBOLS, x, y, symbol.ordinal() * 16, 0, 16, 16, 128, 16);
        graphics.setColor(1f, 1f, 1f, 1f);
    }
}
