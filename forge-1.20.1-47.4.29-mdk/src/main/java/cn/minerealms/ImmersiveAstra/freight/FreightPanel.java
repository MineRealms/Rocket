package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.client.workflow.FreightMaterialWidget;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib.gui.texture.TextTexture;
import com.lowdragmc.lowdraglib.gui.widget.ButtonWidget;
import com.lowdragmc.lowdraglib.gui.widget.ComponentPanelWidget;
import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import com.lowdragmc.lowdraglib.gui.widget.SlotWidget;
import com.lowdragmc.lowdraglib.gui.widget.TextFieldWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

final class FreightPanel {
    private final FreightPortBlockEntity block;
    private final Player player;
    private UUID selected;

    private FreightPanel(FreightPortBlockEntity block, Player player) {
        this.block = block;
        this.player = player;
    }

    static ModularUI open(FreightPortBlockEntity block, Player player) {
        var panel = new FreightPanel(block, player);
        boolean console = block.role() == FreightBlocks.Role.CONSOLE;
        boolean send = block.role() == FreightBlocks.Role.SEND;
        var ui = new ModularUI(308, console ? 198 : 342, block, player).background(new ColorRectTexture(0xff17232d));
        String role = console ? "console" : send ? "dispatch_bus" : "receiving_bus";
        label(ui, 10, 7, role);
        var status = new ComponentPanelWidget(10, 22, List.<Component>of()).setMaxWidthLimit(285);
        status.textSupplier(lines -> lines.addAll(panel.lines()));
        ui.widget(status);
        if (send) {
            field(ui, 10, 113, 120, "keep", () -> panel.port() == null ? "0" : Integer.toString(panel.port().keep),
                    value -> {
                        var port = panel.port();
                        int parsed = number(value, 0, 1728);
                        if (port != null && parsed >= 0) {
                            port.keep = parsed;
                            panel.ledger().setDirty();
                        }
                    });
            button(ui, 152, 126, 115, "share_supply", panel::shareSupply);
        } else {
            field(ui, 10, 80, 133, "route_name", () -> panel.route() == null ? "" : panel.route().name,
                    v -> panel.change(route -> route.name = v.length() > 32 ? v.substring(0, 32) : v));
            field(ui, 10, 118, 52, "low", () -> panel.value("low"),
                    value -> panel.numeric(value, "low", 1, 1000000));
            field(ui, 70, 118, 52, "target", () -> panel.value("target"),
                    value -> panel.numeric(value, "target", 1, 1000000));
            field(ui, 130, 118, 52, "minimum", () -> panel.value("minimum"),
                    value -> panel.numeric(value, "minimum", 1, FreightPort.TANK));
            field(ui, 190, 118, 52, "batch", () -> panel.value("batch"),
                    value -> panel.numeric(value, "batch", 1, FreightPort.TANK));
            field(ui, 250, 118, 50, "priority", () -> panel.value("priority"),
                    value -> panel.numeric(value, "priority", 0, 99));
            if (console) {
                button(ui, 10, 151, 71, "previous", () -> panel.step(-1));
                button(ui, 88, 151, 71, "next", () -> panel.step(1));
            } else {
                field(ui, 10, 153, 58, "wait", () -> panel.value("wait"),
                        value -> panel.numeric(value, "wait", 0, 3600));
                button(ui, 81, 165, 75, "signal", panel::toggleSignal);
            }
            button(ui, 173, console ? 151 : 165, 124, "toggle", panel::toggle);
        }
        if (!console) {
            var port = panel.port();
            var stock = port == null ? new ItemStackHandler(FreightPort.SLOTS) : port.menuInventory();
            var transfer = com.lowdragmc.lowdraglib.side.item.forge.ItemTransferHelperImpl.toItemTransfer(stock);
            for (int i = 0; i < stock.getSlots(); i++) {
                ui.widget(new SlotWidget(transfer, i, 73 + (i % 9) * 18, 196 + (i / 9) * 18, true, send));
            }
            for (int i = 0; i < 36; i++) {
                var slot = new SlotWidget(player.getInventory(), i, 73 + (i % 9) * 18,
                        i < 9 ? 315 : 255 + (i / 9 - 1) * 18);
                slot.isPlayerContainer = true;
                slot.isPlayerHotBar = i < 9;
                ui.widget(slot);
            }
        }
        int filterX = send ? 10 : 152;
        int filterY = send ? 75 : 80;
        label(ui, filterX, filterY, "filter");
        ui.widget(new FreightMaterialWidget(filterX, filterY + 12, send ? 258 : 147, send,
                panel::selectedMaterial, panel::selectMaterial).setId("freight_material_filter"));
        return ui;
    }

    private FreightMaterialWidget.Selection selectedMaterial() {
        if (block.role() == FreightBlocks.Role.SEND) {
            var supply = port();
            return supply == null ? null : new FreightMaterialWidget.Selection(supply.id,
                    supply.filter == null ? "" : supply.filter.toString());
        }
        var route = route();
        return route == null ? null : new FreightMaterialWidget.Selection(route.destination,
                route.filter == null ? "" : route.filter.toString());
    }

    private void selectMaterial(FreightFilter filter) {
        if (block.role() == FreightBlocks.Role.SEND) {
            var supply = port();
            if (supply != null) {
                supply.filter = filter;
                ledger().setDirty();
            }
        } else if (filter != null) {
            change(route -> route.filter = filter);
        }
    }

    private FreightData ledger() {
        return player instanceof ServerPlayer operator && block.canOpen(operator)
                ? FreightData.get(operator.server) : null;
    }

    private FreightPort port() { return ledger() == null ? null : block.port(); }

    private List<FreightData.View> ownRoutes(FreightData ledger) {
        return ledger.views(player.getUUID()::equals);
    }

    private FreightData.Route route() {
        var data = ledger();
        if (data == null) return null;
        if (block.role() != FreightBlocks.Role.CONSOLE) {
            var port = block.port();
            return port == null ? null : data.route(port.id);
        }
        var routes = ownRoutes(data);
        if (routes.isEmpty()) return null;
        if (selected == null || routes.stream().noneMatch(view -> view.id().equals(selected))) selected = routes.get(0).id();
        return data.route(selected);
    }

    private void step(int direction) {
        var ledger = ledger();
        if (ledger == null) return;
        var owned = ownRoutes(ledger);
        for (int i = 0; i < owned.size(); i++) {
            if (owned.get(i).id().equals(selected)) {
                selected = owned.get(Math.floorMod(i + direction, owned.size())).id();
                return;
            }
        }
    }

    private void toggle() {
        var route = route();
        if (route != null) ledger().toggle(route.destination, player.getUUID());
    }

    private void toggleSignal() { change(route -> route.requireSignal = !route.requireSignal); }

    private void shareSupply() {
        var port = port();
        if (port != null && (port.team || cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets.freightTeamsAvailable())) {
            port.team = !port.team;
            ledger().setDirty();
        }
    }

    private void change(Consumer<FreightData.Route> change) {
        var target = route();
        if (target != null && target.owner.equals(player.getUUID())) {
            change.accept(target);
            ledger().setDirty();
        }
    }

    private List<Component> lines() {
        var ledger = ledger();
        if (ledger == null) return List.of();
        if (block.role() == FreightBlocks.Role.SEND) {
            var supply = port();
            return List.of(t("hint_send"), t(custodyLabel(supply)),
                    Component.translatable(key("tank"), supply == null ? 0 : supply.tank.getFluidAmount(), FreightPort.TANK));
        }
        var route = route();
        var result = new ArrayList<Component>();
        var receivingPort = port();
        if (receivingPort != null && receivingPort.center != null) result.add(t(custodyLabel(receivingPort)));
        if (route == null) {
            result.add(t("hint_link"));
            if (receivingPort != null && receivingPort.tank.getFluidAmount() > 0)
                result.add(Component.translatable(key("tank"), receivingPort.tank.getFluidAmount(), FreightPort.TANK));
            return result;
        }
        for (var view : ownRoutes(ledger)) {
            if (!view.id().equals(route.destination)) continue;
            result.add(Component.translatable(key("summary"), view.name(),
                    Component.translatable(key("state." + view.status())), view.pending(), view.delivered(), view.trips()));
            result.add(Component.translatable(key("detail"), route.transport.name(), route.sources.size(),
                    t(route.requireSignal ? "signal_required" : "signal_ignored")));
            if (route.filter != null && route.filter.fluid()) {
                var receiving = ledger.port(route.destination);
                result.add(Component.translatable(key("tank"), receiving == null ? 0 : receiving.tank.getFluidAmount(), FreightPort.TANK));
            }
            break;
        }
        return result;
    }

    private static String custodyLabel(FreightPort port) {
        if (port != null && port.sealed) return "sealed";
        if (port != null && port.center != null) return "handoff";
        return port != null && port.team ? "team_supply" : "private_supply";
    }

    private String value(String field) {
        var route = route();
        if (route == null) return "";
        return Integer.toString(switch (field) {
            case "low" -> route.low;
            case "target" -> route.target;
            case "minimum" -> route.minimum;
            case "batch" -> route.maxBatch;
            case "wait" -> route.waitSeconds;
            default -> route.priority;
        });
    }

    private void numeric(String value, String field, int min, int max) {
        int parsed = number(value, min, max);
        if (parsed < 0) return;
        change(route -> {
            switch (field) {
                case "low" -> { route.low = parsed; route.target = Math.max(route.target, parsed); }
                case "target" -> { route.target = parsed; route.low = Math.min(route.low, parsed); }
                case "minimum" -> { route.minimum = parsed; route.maxBatch = Math.max(route.maxBatch, parsed); }
                case "batch" -> { route.maxBatch = parsed; route.minimum = Math.min(route.minimum, parsed); }
                case "wait" -> route.waitSeconds = parsed;
                default -> route.priority = parsed;
            }
        });
    }

    private static int number(String value, int min, int max) {
        try { int parsed = Integer.parseInt(value); return parsed >= min && parsed <= max ? parsed : -1; }
        catch (NumberFormatException invalid) { return -1; }
    }

    private static void field(ModularUI ui, int x, int y, int width, String key,
                              Supplier<String> read, Consumer<String> write) {
        label(ui, x, y, key);
        int length = key.equals("route_name") ? 32 : 7;
        ui.widget(new TextFieldWidget(x, y + 13, width, 15, read, write).setMaxStringLength(length));
    }

    private static void label(ModularUI ui, int x, int y, String key) {
        ui.widget(new LabelWidget(x, y, key(key)).setTextColor(0xffe9f1f7));
    }

    private static void button(ModularUI ui, int x, int y, int width, String key, Runnable action) {
        var button = new ButtonWidget(x, y, width, 19, click -> { if (!click.isRemote) action.run(); });
        button.setButtonTexture(new ColorRectTexture(0xff2d5263), new TextTexture(key(key)));
        ui.widget(button);
    }

    private static Component t(String name) { return Component.translatable(key(name)); }
    private static String key(String name) { return "immersiveastra.freight." + name; }
}
