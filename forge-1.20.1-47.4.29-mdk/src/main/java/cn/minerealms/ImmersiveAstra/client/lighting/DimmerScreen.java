package cn.minerealms.ImmersiveAstra.client.lighting;

import cn.minerealms.ImmersiveAstra.station.lighting.DimmerMenu;
import cn.minerealms.ImmersiveAstra.station.lighting.DimmerNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import java.util.Locale;
import java.util.function.IntConsumer;

final class DimmerScreen extends AbstractContainerScreen<DimmerMenu> {
    private static final int TEXT = 0xFFE5EFF5, MUTED = 0xFFA1BACB, TEAL = 0xFF83DCD5, AMBER = 0xFFFFC990;
    private static final DimmerSkin SHELL = DimmerSkin.of("shell", 48, 48, 7, 7);
    private static final DimmerSkin HEADER = DimmerSkin.of("header", 32, 24, 8, 10);
    private static final DimmerSkin INSET = DimmerSkin.of("inset", 24, 24, 4, 4);
    private static final DimmerSkin PRIMARY = DimmerSkin.of("button_primary", 32, 20, 6, 9);
    private static final DimmerSkin HOVER = DimmerSkin.of("button_primary_hover", 32, 20, 6, 9);
    private static final DimmerSkin DISABLED = DimmerSkin.of("button_disabled", 32, 20, 6, 9);
    private static final int[] PALETTE = {0xFFF4DC, 0xF8FFFF, 0x91DFFF, 0x69E8D4, 0xFFAD61, 0xFF6689};
    private static final int[] CHANNELS = {0xFFFF8491, 0xFF7EDBA7, 0xFF9BB9FF};

    private int rgb;
    private int brightness;
    private Channel[] channels;
    private EditBox hex;
    private Button apply;

    DimmerScreen(DimmerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 290;
        imageHeight = 198;
        rgb = menu.initial().color();
        brightness = menu.initial().brightness();
    }

    @Override
    protected void init() {
        super.init();
        channels = new Channel[3];
        for (int i = 0; i < channels.length; i++) {
            int index = i;
            int shift = (2 - index) * 8;
            channels[index] = addRenderableWidget(new Channel(leftPos + 78, topPos + 35 + index * 19, 200,
                    Component.literal("RGB".substring(index, index + 1)), 255, rgb >> shift & 255, CHANNELS[index], level -> {
                        rgb = rgb & ~(255 << shift) | level << shift;
                        hex.setValue(hex(rgb));
                    }));
        }
        hex = addRenderableWidget(new EditBox(font, leftPos + 15, topPos + 99, 64, 18,
                Component.translatable("immersiveastra.lighting.color")));
        hex.setBordered(false);
        hex.setMaxLength(7);
        hex.setValue(hex(rgb));
        hex.setResponder(this::setHex);
        addRenderableWidget(new Channel(leftPos + 90, topPos + 96, 188,
                Component.translatable("immersiveastra.lighting.brightness"), 4, brightness, AMBER,
                level -> brightness = level));
        for (int i = 0; i < PALETTE.length; i++) {
            int color = PALETTE[i];
            var swatch = addRenderableWidget(new Swatch(leftPos + 12 + i * 45, topPos + 123, color));
            swatch.setTooltip(Tooltip.create(Component.literal(hex(color))));
        }
        apply = addRenderableWidget(new ApplyButton(leftPos + 12, topPos + 166));
        apply.active = menu.initial().fixtures() > 0;
    }

    private void setHex(String value) {
        String stripped = value.startsWith("#") ? value.substring(1) : value;
        boolean valid = stripped.matches("[0-9a-fA-F]{6}");
        if (apply != null) apply.active = valid && menu.initial().fixtures() > 0;
        if (!valid) return;
        rgb = Integer.parseInt(stripped, 16);
        for (int i = 0; i < channels.length; i++) channels[i].setLevel(rgb >> ((2 - i) * 8) & 255);
    }

    private static String hex(int rgb) {
        return String.format(Locale.ROOT, "#%06X", rgb);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        SHELL.draw(g, leftPos, topPos, imageWidth, imageHeight);
        HEADER.draw(g, leftPos + 6, topPos + 6, imageWidth - 12, 24);
        INSET.draw(g, leftPos + 12, topPos + 35, 58, 54);
        g.fill(leftPos + 18, topPos + 42, leftPos + 64, topPos + 81, 0xFF000000 | rgb);
        INSET.draw(g, leftPos + 12, topPos + 95, 68, 20);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, 16, 14, TEXT, false);
        g.drawString(font, Component.translatable("immersiveastra.lighting.selection.count", menu.initial().fixtures()),
                13, 151, MUTED, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partial);
        renderTooltip(g, mouseX, mouseY);
    }

    private final class ApplyButton extends Button {
        ApplyButton(int x, int y) {
            super(x, y, 266, 21, Component.translatable("immersiveastra.lighting.apply"),
                    b -> DimmerNetwork.send(menu.containerId, rgb, brightness), DEFAULT_NARRATION);
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            var skin = !active ? DISABLED : isHoveredOrFocused() ? HOVER : PRIMARY;
            skin.draw(g, getX(), getY(), width, height);
            g.drawCenteredString(font, getMessage(), getX() + width / 2, getY() + 7,
                    active ? TEXT : MUTED);
        }
    }

    private final class Swatch extends Button {
        private final int color;

        Swatch(int x, int y, int color) {
            super(x, y, 41, 20, Component.literal(hex(color)), b -> hex.setValue(hex(color)), DEFAULT_NARRATION);
            this.color = color;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            int x = getX();
            int y = getY();
            g.fill(x, y, x + width, y + height, isHoveredOrFocused() || color == rgb ? TEAL : 0xFF475C70);
            g.fill(x + 2, y + 2, x + width - 2, y + height - 2, 0xFF000000 | color);
        }
    }

    private final class Channel extends AbstractSliderButton {
        private final Component label;
        private final int maximum;
        private final int accent;
        private final IntConsumer listener;

        Channel(int x, int y, int width, Component label, int maximum, int level, int accent, IntConsumer listener) {
            super(x, y, width, 17, label, level / (double) maximum);
            this.label = label;
            this.maximum = maximum;
            this.accent = accent;
            this.listener = listener;
            updateMessage();
        }

        void setLevel(int level) {
            value = level / (double) maximum;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            int level = (int) Math.round(value * maximum);
            setMessage(label.copy().append(" ").append(Integer.toString(maximum == 4 ? level * 25 : level))
                    .append(maximum == 4 ? "%" : ""));
        }

        @Override
        public void onClick(double x, double y) {
            seek(x);
        }

        @Override
        protected void onDrag(double x, double y, double dx, double dy) {
            seek(x);
        }

        private void seek(double x) {
            double fraction = net.minecraft.util.Mth.clamp((x - getX() - width / 2.0) / (width / 2.0 - 12), 0, 1);
            setLevel((int) Math.round(fraction * maximum));
            applyValue();
        }

        @Override
        protected void applyValue() {
            listener.accept((int) Math.round(value * maximum));
        }

        @Override
        public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            int x = getX();
            int y = getY();
            INSET.draw(g, x, y, width, height);
            g.drawString(font, getMessage(), x + 6, y + 4, TEXT, false);
            int split = x + width / 2;
            int tip = split + (int) Math.round(value * (width / 2 - 12));
            g.fill(split, y + 7, x + width - 7, y + 10, 0xFF294055);
            g.fill(split, y + 7, tip, y + 10, accent);
            g.fill(tip, y + 4, tip + 4, y + 13, isHoveredOrFocused() ? TEXT : accent);
        }
    }
}
