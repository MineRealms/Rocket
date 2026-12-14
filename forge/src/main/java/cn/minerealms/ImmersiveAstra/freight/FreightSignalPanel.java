package cn.minerealms.ImmersiveAstra.freight;

import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib.gui.texture.TextTexture;
import com.lowdragmc.lowdraglib.gui.widget.ButtonWidget;
import com.lowdragmc.lowdraglib.gui.widget.ComponentPanelWidget;
import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import com.lowdragmc.lowdraglib.gui.widget.TextFieldWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.List;
import java.util.function.IntConsumer;

final class FreightSignalPanel {
    private FreightSignalPanel() {}

    static ModularUI open(FreightPortBlockEntity tile, Player player) {
        boolean relay = tile.role() == FreightBlocks.Role.RELAY;
        var ui = new ModularUI(300, relay ? 143 : 109, tile, player).background(new ColorRectTexture(0xff17232d));
        ui.widget(new LabelWidget(10, 8, key(relay ? "relay" : "processor")).setTextColor(0xffe9f1f7));
        ui.widget(new ComponentPanelWidget(10, 23, List.<Component>of()).setMaxWidthLimit(279).textSupplier(lines -> {
            if (player instanceof ServerPlayer operator && tile.canOpen(operator)) {
                lines.add(Component.translatable(key("live"), t(tile.metric.name()), t(tile.operation.name()),
                        FreightSignal.input(tile), FreightSignal.output(tile)));
                if (relay) lines.add(Component.translatable(key("relay_mode"), t(tile.relayReceiver ? "receive" : "send")));
                if (!FreightSignal.connected(tile)) lines.add(t("disconnected"));
            }
        }));
        button(ui, 10, 71, 65, "metric", () -> edit(tile, player,
                () -> tile.metric = FreightSignal.Metric.values()[(tile.metric.ordinal() + 1) % FreightSignal.Metric.values().length]));
        button(ui, 80, 71, 65, "operation", () -> edit(tile, player,
                () -> tile.operation = FreightSignal.Operation.values()[(tile.operation.ordinal() + 1) % FreightSignal.Operation.values().length]));
        value(ui, 155, "operand", () -> tile.operand, v -> edit(tile, player, () -> tile.operand = v));
        value(ui, 225, "threshold", () -> tile.threshold, v -> edit(tile, player, () -> tile.threshold = v));
        if (relay) {
            ui.widget(new LabelWidget(10, 105, key("channel")).setTextColor(0xffe9f1f7));
            ui.widget(new TextFieldWidget(75, 101, 120, 17, () -> tile.isRemote() ? "" : tile.channel,
                    value -> edit(tile, player, () -> {
                        if (value.length() <= 32 && value.matches("[a-z0-9_/-]*")) tile.channel = value;
                    })));
            button(ui, 205, 101, 84, "relay_toggle", () -> edit(tile, player, () -> tile.relayReceiver = !tile.relayReceiver));
        }
        return ui;
    }

    private static void edit(FreightPortBlockEntity tile, Player player, Runnable edit) {
        if (player instanceof ServerPlayer operator && tile.canOpen(operator)) {
            edit.run();
            tile.setChanged();
        }
    }

    private static void value(ModularUI ui, int x, String field, java.util.function.IntSupplier read, IntConsumer write) {
        ui.widget(new LabelWidget(x, 60, key(field)).setTextColor(0xffe9f1f7));
        ui.widget(new TextFieldWidget(x, 73, 61, 16, () -> Integer.toString(read.getAsInt()), text -> {
            if (text.length() > 10) return;
            try { write.accept(Integer.parseInt(text)); }
            catch (NumberFormatException invalid) { }
        }));
    }

    private static void button(ModularUI ui, int x, int y, int width, String id, Runnable action) {
        var button = new ButtonWidget(x, y, width, 19, click -> { if (!click.isRemote) action.run(); });
        button.setButtonTexture(new ColorRectTexture(0xff2d5263), new TextTexture(key(id)));
        ui.widget(button);
    }

    private static String key(String id) { return "immersiveastra.freight.signal." + id; }
    private static Component t(String id) { return Component.translatable(key(id)); }
}
