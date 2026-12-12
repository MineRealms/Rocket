package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.gui.ConsoleSkin;
import com.lowdragmc.lowdraglib.gui.texture.ResourceBorderTexture;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.Locale;

abstract class FlightConsole extends Screen {
    private static final ResourceBorderTexture SHELL = ConsoleSkin.shell();
    private static final ResourceBorderTexture HEADER = ConsoleSkin.header();
    private static final ResourceBorderTexture INSET = ConsoleSkin.inset();

    protected int left;
    protected int top;
    protected int panelWidth;
    private final int panelHeight;

    protected FlightConsole(Component title, int panelHeight) {
        super(title);
        this.panelHeight = panelHeight;
    }

    @Override
    protected void init() {
        panelWidth = Math.min(406, width - 12);
        left = (width - panelWidth) / 2;
        top = Math.max(0, (height - panelHeight) / 2);
        var close = control(panelWidth - 31, 8, 22, "gui.done", CockpitButton.Symbol.CLOSE, false, b -> onClose());
        close.setTooltip(Tooltip.create(close.getMessage()));
    }

    @Override
    public final boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (RocketClient.PANEL.matches(key, scan)) {
            onClose();
            return true;
        }
        if (RocketClient.EXIT.matches(key, scan)) {
            onClose();
            RocketClient.EXIT.setDown(true);
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    protected final CockpitButton control(int x, int y, int w, String key, CockpitButton.Symbol symbol,
                                          boolean primary, Button.OnPress press) {
        return addRenderableWidget(new CockpitButton(left + x, top + y, w, 20,
                Component.translatable(key), symbol, primary, press));
    }

    protected final void frame(GuiGraphics graphics, Component phase, boolean fault) {
        graphics.fill(0, 0, width, height, 0x74101720);
        SHELL.draw(graphics, 0, 0, left, top, panelWidth, panelHeight);
        HEADER.draw(graphics, 0, 0, left + 6, top + 6, panelWidth - 12, 24);
        CockpitButton.drawSymbol(graphics, CockpitButton.Symbol.COCKPIT, left + 13, top + 10, ConsoleSkin.TEAL);

        String status = font.plainSubstrByWidth(phase.getString(), panelWidth / 3);
        int right = panelWidth - 37;
        int chipX = right - font.width(status) - 20;
        int accent = fault ? ConsoleSkin.FAULT : ConsoleSkin.TEAL;
        graphics.fill(left + chipX, top + 11, left + right, top + 25, 0xFF122437);
        graphics.fill(left + chipX + 4, top + 16, left + chipX + 7, top + 19, accent);
        graphics.drawString(font, status, left + chipX + 12, top + 14, accent, false);
        text(graphics, title, 33, 14, chipX - 39, ConsoleSkin.TEXT);
    }

    protected final void inset(GuiGraphics g, int x, int y, int w, int h) {
        INSET.draw(g, 0, 0, left + x, top + y, w, h);
    }

    protected final void text(GuiGraphics g, Component value, int x, int y, int w, int color) {
        if (font.width(value) <= w) {
            g.drawString(font, value, left + x, top + y, color, false);
        } else {
            String ellipsis = "…";
            g.drawString(font, font.plainSubstrByWidth(value.getString(), Math.max(0, w - font.width(ellipsis)))
                    + ellipsis, left + x, top + y, color, false);
        }
    }

    protected final void metric(GuiGraphics g, int column, int y, Component label, String value, double fill, int accent) {
        int gap = 4;
        int slot = (panelWidth - 20 - gap * 2) / 3;
        int x = 10 + column * (slot + gap);
        int w = column == 2 ? panelWidth - 10 - x : slot;
        inset(g, x, y, w, 35);
        text(g, label, x + 7, y + 5, w - 14, ConsoleSkin.MUTED);
        text(g, Component.literal(value), x + 7, y + 16, w - 14, accent);
        if (Double.isFinite(fill)) {
            int rail = w - 14;
            int level = (int) Math.round(Mth.clamp(fill, 0, 1) * rail);
            int at = left + x + 7;
            int baseline = top + y + 28;
            g.fill(at, baseline, at + rail, baseline + 2, 0xFF23394A);
            if (level > 0) {
                g.fill(at, baseline, at + level, baseline + 2, accent);
            }
        }
    }

    protected static String fixed(double value, int precision) {
        return Double.isFinite(value) ? String.format(Locale.ROOT, "%." + precision + "f", value) : "--";
    }
}
