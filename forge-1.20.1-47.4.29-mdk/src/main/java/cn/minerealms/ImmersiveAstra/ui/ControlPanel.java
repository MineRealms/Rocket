package cn.minerealms.ImmersiveAstra.ui;

import com.lowdragmc.lowdraglib.gui.modular.IUIHolder;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib.gui.texture.TextTexture;
import com.lowdragmc.lowdraglib.gui.widget.ButtonWidget;
import com.lowdragmc.lowdraglib.gui.widget.ComponentPanelWidget;
import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Shared terminal styling and the server-synchronized flight diagram. */
public final class ControlPanel {
    public static final int WIDTH = 374;
    public static final int CYAN = 0xff88e0f0;
    private static final int TEXT = 0xffedf4f7;
    private static final int SURFACE = 0xff192a36;
    public static final int DIAGRAM_HEIGHT = 85;
    public static final int READOUT_HEIGHT = 51;
    private static final float LARGE_TEXT = 1.18f;

    private ControlPanel() {}

    public static ModularUI open(int width, int height, IUIHolder holder, Player player, String title) {
        var header = new WidgetGroup(5, 5, width - 10, 22);
        header.setBackground(new ColorRectTexture(0xff203847));
        header.addWidget(new Widget(7, 5, width - 24, 14) {
            @Override public void drawInBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
                drawText(graphics, Component.translatable(title), getPosition().x, getPosition().y,
                        getSize().width, CYAN, 1.22f, false);
            }
        });
        return new ModularUI(width, height, holder, player)
                .background(new ColorRectTexture(0xff101b24)).widget(header);
    }

    public static WidgetGroup details(int x, int y, int width, int height, Consumer<List<Component>> source) {
        var group = new com.lowdragmc.lowdraglib.gui.widget.DraggableScrollableWidgetGroup(x, y, width, height);
        group.setBackground(new ColorRectTexture(SURFACE)).setYScrollBarWidth(3).setUseScissor(true);
        var text = new ComponentPanelWidget(7, 7, List.<Component>of()).setMaxWidthLimit(width - 17);
        if (source != null) text.textSupplier(source);
        group.addWidget(text);
        return group;
    }

    public static Widget recipeDashboard(
            com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine machine) {
        var group = new WidgetGroup(0, 0, 190, 125);
        group.setBackground(new ColorRectTexture(0xff101b24));
        group.addWidget(new LabelWidget(7, 7, machine.getDefinition().getBlock().getDescriptionId()).setTextColor(CYAN));
        var body = new com.lowdragmc.lowdraglib.gui.widget.DraggableScrollableWidgetGroup(4, 23, 182, 98);
        body.setBackground(new ColorRectTexture(SURFACE)).setYScrollBarWidth(3).setUseScissor(true);
        var text = new ComponentPanelWidget(6, 6, List.<Component>of()).setMaxWidthLimit(166)
                .clickHandler(machine::handleDisplayClick);
        if (!machine.getLevel().isClientSide) text.textSupplier(machine::addDisplayText);
        body.addWidget(text);
        group.addWidget(body);
        return group;
    }

    public static ButtonWidget button(int x, int y, int width, int height, String text, Runnable action) {
        return new ButtonWidget(x, y, width, height, click -> {
            if (!click.isRemote) action.run();
        }).setButtonTexture(new ColorRectTexture(0xff244357), new TextTexture(text).setWidth((int) ((width - 6) / LARGE_TEXT)).setColor(TEXT).scale(LARGE_TEXT))
                .setHoverTexture(new ColorRectTexture(0x5588e0f0));
    }

    public static Widget diagram(int y, int width, Supplier<FlightProcedure> source) {
        return new Diagram(7, y, width - 14, source);
    }

    public record Meter(Component title, int percent, int color) {}

    public static Widget meters(int y, int width, int rows, Supplier<List<Meter>> source) {
        return new Meters(7, y, width - 14, rows, source);
    }

    private static final class Meters extends Widget {
        private final Supplier<List<Meter>> source;
        private List<Meter> values = List.of();

        Meters(int x, int y, int width, int rows, Supplier<List<Meter>> source) {
            super(x, y, width, rows * 25 + 6);
            this.source = source;
        }

        @Override public void detectAndSendChanges() {
            super.detectAndSendChanges();
            if (source == null) return;
            var next = source.get();
            if (!next.equals(values)) {
                values = List.copyOf(next);
                writeUpdateInfo(1, buffer -> {
                    buffer.writeVarInt(values.size());
                    for (var meter : values) {
                        buffer.writeComponent(meter.title());
                        buffer.writeVarInt(meter.percent());
                        buffer.writeInt(meter.color());
                    }
                });
            }
        }

        @Override public void readUpdateInfo(int id, FriendlyByteBuf buffer) {
            if (id != 1) {
                super.readUpdateInfo(id, buffer);
                return;
            }
            int size = Math.min(8, buffer.readVarInt());
            var next = new java.util.ArrayList<Meter>();
            for (int i = 0; i < size; i++) next.add(new Meter(buffer.readComponent(), buffer.readVarInt(), buffer.readInt()));
            values = List.copyOf(next);
        }

        @Override public void drawInBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            int x = getPosition().x, y = getPosition().y, width = getSize().width;
            int spacing = (width - 8) / 4;
            var font = Minecraft.getInstance().font;
            graphics.fill(x, y, x + width, y + getSize().height, SURFACE);
            for (int index = 0; index < values.size(); index++) {
                var meter = values.get(index);
                int left = x + 6 + index % 4 * spacing, top = y + 4 + index / 4 * 25;
                int span = spacing - 5;
                graphics.drawString(font, font.plainSubstrByWidth(meter.title().getString(), span),
                        left, top + 3, meter.color(), false);
                graphics.fill(left, top + 16, left + span, top + 19, 0xff324d5e);
                if (meter.percent() > 0) graphics.fill(left, top + 16,
                        left + span * Math.min(100, meter.percent()) / 100, top + 19, meter.color());
            }
        }
    }

    /** Four fixed cells. Mission-critical readouts never share the scrolling diagnostic panel. */
    public record LaunchReadout(Component status, Component structure, Component supplies, Component motion,
                                Component destination, boolean formed) {}

    public static Widget launchReadout(int y, int width, Supplier<LaunchReadout> source) {
        return new LaunchReadoutWidget(7, y, width - 14, source);
    }

    private static void drawText(GuiGraphics graphics, Component component, int x, int y, int width, int color,
                                 float scale, boolean rightAligned) {
        var font = Minecraft.getInstance().font;
        String text = component.getString();
        int limit = (int) (width / scale);
        if (font.width(text) > limit) {
            scale = Math.max(1.0f, Math.min(scale, width / (float) font.width(text)));
            limit = (int) (width / scale);
            if (font.width(text) > limit) text = font.plainSubstrByWidth(text, limit - font.width("…")) + "…";
        }
        float start = rightAligned ? x + width - font.width(text) * scale : x;
        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(start, y, 0);
        pose.scale(scale, scale, 1);
        graphics.drawString(font, text, 0, 0, color, false);
        pose.popPose();
    }

    private static final class LaunchReadoutWidget extends Widget {
        private final Supplier<LaunchReadout> source;
        private LaunchReadout value;

        LaunchReadoutWidget(int x, int y, int width, Supplier<LaunchReadout> source) {
            super(x, y, width, READOUT_HEIGHT);
            this.source = source;
        }

        @Override public void writeInitialData(FriendlyByteBuf buffer) {
            super.writeInitialData(buffer);
            value = source == null ? null : source.get();
            buffer.writeBoolean(value != null);
            if (value != null) write(buffer, value);
        }

        @Override public void readInitialData(FriendlyByteBuf buffer) {
            super.readInitialData(buffer);
            value = buffer.readBoolean() ? read(buffer) : null;
        }

        @Override public void detectAndSendChanges() {
            super.detectAndSendChanges();
            if (source == null) return;
            var next = source.get();
            if (!next.equals(value)) {
                value = next;
                writeUpdateInfo(1, buffer -> write(buffer, next));
            }
        }

        @Override public void readUpdateInfo(int id, FriendlyByteBuf buffer) {
            if (id == 1) value = read(buffer);
            else super.readUpdateInfo(id, buffer);
        }

        private static void write(FriendlyByteBuf buffer, LaunchReadout value) {
            buffer.writeComponent(value.status());
            buffer.writeComponent(value.structure());
            buffer.writeComponent(value.supplies());
            buffer.writeComponent(value.motion());
            buffer.writeComponent(value.destination());
            buffer.writeBoolean(value.formed());
        }

        private static LaunchReadout read(FriendlyByteBuf buffer) {
            return new LaunchReadout(buffer.readComponent(), buffer.readComponent(), buffer.readComponent(),
                    buffer.readComponent(), buffer.readComponent(), buffer.readBoolean());
        }

        @Override public void drawInBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            int x = getPosition().x, y = getPosition().y, width = getSize().width;
            graphics.fill(x, y, x + width, y + READOUT_HEIGHT, SURFACE);
            if (value == null) return;
            int remaining = width - 14;
            int statusWidth = remaining * 7 / 10;
            drawText(graphics, value.status(), x + 7, y + 5, statusWidth - 6, CYAN, 1.24f, false);
            drawText(graphics, value.structure(), x + 7 + statusWidth, y + 6, remaining - statusWidth,
                    value.formed() ? 0xff8ce1aa : 0xffff9d87, 1.08f, true);
            graphics.fill(x + 7, y + 20, x + width - 7, y + 21, 0xff35505e);
            drawText(graphics, value.supplies(), x + 7, y + 24, remaining, TEXT, LARGE_TEXT, false);
            int motionWidth = remaining / 2;
            drawText(graphics, value.motion(), x + 7, y + 38, motionWidth - 6, TEXT, 1.12f, false);
            drawText(graphics, value.destination(), x + 7 + motionWidth, y + 38, remaining - motionWidth,
                    TEXT, 1.12f, true);
        }
    }

    private static final class Diagram extends Widget {
        private final Supplier<FlightProcedure> source;
        private FlightProcedure value = FlightProcedure.EMPTY;

        Diagram(int x, int y, int width, Supplier<FlightProcedure> source) {
            super(x, y, width, DIAGRAM_HEIGHT);
            this.source = source;
        }

        @Override public void detectAndSendChanges() {
            super.detectAndSendChanges();
            if (source == null) return;
            var next = source.get();
            if (!next.equals(value)) {
                value = next;
                writeUpdateInfo(1, buffer -> buffer.writeNbt(next.save()));
            }
        }

        @Override public void readUpdateInfo(int id, FriendlyByteBuf buffer) {
            if (id == 1) value = FlightProcedure.read(buffer.readNbt());
            else super.readUpdateInfo(id, buffer);
        }

        @Override public void drawInBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            int x = getPosition().x, y = getPosition().y;
            int width = getSize().width;
            graphics.fill(x, y, x + width, y + DIAGRAM_HEIGHT, SURFACE);
            drawText(graphics, value.label(), x + 6, y + 5, width * 2 / 3 - 9, CYAN, LARGE_TEXT, false);
            if (value.steps().isEmpty()) return;
            int count = value.steps().size();
            var progress = Component.translatable("immersiveastra.procedure.progress", value.completed(), count);
            drawText(graphics, progress, x + width * 2 / 3, y + 5, width - width * 2 / 3 - 6, TEXT, LARGE_TEXT, true);
            int columns = (count + 1) / 2;
            int spacing = (width - 10) / columns;
            for (int index = 0; index < count; index++) {
                int row = index / columns, column = index % columns;
                if (row == 1) column = columns - 1 - column;
                int left = x + 5 + column * spacing, top = y + 20 + row * 30;
                int cardWidth = spacing - 7;
                var state = value.at(index);
                if (index + 1 < count) {
                    if (index == columns - 1) graphics.fill(left + cardWidth / 2, top + 25,
                            left + cardWidth / 2 + 1, top + 30, state.color);
                    else if (row == 0) graphics.fill(left + cardWidth, top + 11, left + spacing, top + 12, state.color);
                    else graphics.fill(left - 7, top + 11, left, top + 12, state.color);
                }
                graphics.fill(left, top, left + cardWidth, top + 26, 0xff223847);
                graphics.fill(left, top, left + 2, top + 26, state.color);
                var name = value.steps().get(index).label();
                drawText(graphics, name, left + 5, top + 2, cardWidth - 8, TEXT, LARGE_TEXT, false);
                drawText(graphics, state.label(), left + 5, top + 14, cardWidth - 8, state.color, 1.12f, false);
            }
        }
    }
}