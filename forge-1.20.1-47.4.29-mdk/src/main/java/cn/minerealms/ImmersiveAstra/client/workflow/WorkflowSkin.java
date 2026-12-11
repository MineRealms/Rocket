package cn.minerealms.ImmersiveAstra.client.workflow;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

final class WorkflowSkin {
    static final int BACKGROUND = 0xff0d1821;
    static final int TEXT = 0xffdcebef;

    private WorkflowSkin() {}

    static void panel(GuiGraphics g, Rect2i rect, int background) {
        int left = rect.getX(), top = rect.getY();
        int right = left + rect.getWidth(), bottom = top + rect.getHeight();
        g.fill(left + 2, top + 3, right + 3, bottom + 4, 0xb0050b12);
        g.fill(left, top, right, bottom, 0xff456573);
        g.fill(left + 1, top + 1, right - 1, bottom - 1, background);
        g.fill(left + 1, top + 1, right - 1, top + 2, 0xff6da5ad);
    }

    static void slot(GuiGraphics g, Rect2i rect, boolean hover) {
        int left = rect.getX(), top = rect.getY();
        int right = left + rect.getWidth(), bottom = top + rect.getHeight();
        g.fill(left, top, right, bottom, hover ? 0xff8ddcce : 0xff486775);
        g.fillGradient(left + 1, top + 1, right - 1, bottom - 1, hover ? 0xff305259 : 0xff142630, 0xff091821);
    }

    static void scrollbar(GuiGraphics g, int x, int y, int height, int first, int visible, int total) {
        if (visible <= 0 || visible >= total || height < 6) return;
        int thumb = Math.max(5, height * visible / total);
        int offset = (height - thumb) * Math.min(first, total - visible) / (total - visible);
        g.fill(x, y, x + 3, y + height, 0xff0c1b24);
        g.fill(x, y + offset, x + 3, y + offset + thumb, 0xff65959e);
    }

    static void dialog(GuiGraphics graphics, int width, int height, int cardWidth) {
        int left = (width - cardWidth) / 2 - 8;
        int right = left + cardWidth + 16;
        graphics.fillGradient(0, 0, width, height, 0xff122430, 0xff091219);
        graphics.fill(left - 1, 6, right + 1, height - 6, 0xff3b5560);
        graphics.fill(left, 7, right, height - 7, BACKGROUND);
        graphics.fill(left, 7, right, 9, 0xff4da19e);
    }

    static Builder button(Component text, java.util.function.Consumer<CommandButton> onPress) {
        return new Builder(text, onPress);
    }

    static final class Builder {
        private final Component text;
        private final java.util.function.Consumer<CommandButton> press;
        private int x, y, width, height;

        private Builder(Component text, java.util.function.Consumer<CommandButton> press) {
            this.text = text;
            this.press = press;
        }

        Builder bounds(int x, int y, int width, int height) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            return this;
        }

        CommandButton build() { return new CommandButton(x, y, width, height, text, press); }
    }

    static final class CommandButton extends AbstractButton {
        private final java.util.function.Consumer<CommandButton> press;

        private CommandButton(int x, int y, int width, int height, Component text,
                              java.util.function.Consumer<CommandButton> press) {
            super(x, y, width, height, text);
            this.press = press;
        }

        @Override public void onPress() { press.accept(this); }

        @Override protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }

        @Override public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
            int x = getX();
            int y = getY();
            int right = x + getWidth();
            int bottom = y + getHeight();
            boolean selected = active && isHoveredOrFocused();
            int rim = !active ? 0xff26333d : selected ? 0xff7ed9cc : 0xff45626c;
            int upper = !active ? 0xff1c2933 : selected ? 0xff376769 : 0xff294653;
            int lower = !active ? 0xff131e25 : selected ? 0xff183b43 : 0xff192e3b;
            graphics.fill(x, y, right, bottom, rim);
            graphics.fillGradient(x + 1, y + 1, right - 1, bottom - 1, upper, lower);
            graphics.fill(x + 2, y + 3, x + 3, bottom - 3, selected ? 0xffa1ead9 : 0xff548282);
            Font font = Minecraft.getInstance().font;
            String label = font.plainSubstrByWidth(getMessage().getString(), Math.max(0, getWidth() - 9));
            graphics.drawString(font, label, x + (getWidth() - font.width(label)) / 2,
                    y + (getHeight() - font.lineHeight + 1) / 2, active ? TEXT : 0xff74858e, false);
        }
    }

    static final class Field extends EditBox {
        Field(Font font, int x, int y, int width, int height, Component description) {
            super(font, x + 4, y + (height - font.lineHeight) / 2, width - 8, height, description);
            setBordered(false);
            setTextColor(TEXT);
            setTextColorUneditable(0xff758a94);
        }

        @Override public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
            int x = getX() - 4;
            int y = getY() - 3;
            int right = x + getWidth() + 8;
            int bottom = y + getHeight();
            graphics.fill(x, y, right, bottom, isFocused() ? 0xff6dc6b7 : 0xff3a5b65);
            graphics.fill(x + 1, y + 1, right - 1, bottom - 1, 0xff09161f);
            super.renderWidget(graphics, mouseX, mouseY, partial);
        }
    }
}
