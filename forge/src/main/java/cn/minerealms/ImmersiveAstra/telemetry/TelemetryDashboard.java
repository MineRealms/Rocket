package cn.minerealms.ImmersiveAstra.telemetry;

import cn.minerealms.ImmersiveAstra.ui.ControlPanel;
import cn.minerealms.ImmersiveAstra.ui.FlightProcedure;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.lowdragmc.lowdraglib.gui.modular.IUIHolder;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.widget.ButtonWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

final class TelemetryDashboard {
    record Access(TelemetryAssets storage, TelemetryAssets.Asset center, TelemetryCenterMachine machine) {}
    private static final int ROWS = 6, WIDTH = 374;
    private static final TicketType<UUID> PAD_VIEW =
            TicketType.create("astra_telemetry_pad_view", Comparator.<UUID>naturalOrder(), 60);
    private int page;
    private boolean signals;
    private FlightProcedure procedure = FlightProcedure.EMPTY;
    private long nextRefresh;
    private List<Component> last = List.of();

    private TelemetryDashboard() {}

    static Access access(ServerPlayer viewer, TelemetryAssets.Address address) {
        return access(viewer, address, false);
    }

    private static Access access(ServerPlayer viewer, TelemetryAssets.Address address, boolean pad) {
        if (address == null) return null;
        var storage = TelemetryAssets.get(viewer.server);
        var owner = storage.at(address);
        if (!TelemetryAssets.mayView(owner, viewer.getUUID())) return null;
        var level = viewer.server.getLevel(address.dimension());
        if (level != null && pad) {
            if (level.hasChunkAt(address.pos()) && !(MetaMachine.getMachine(level, address.pos()) instanceof TelemetryCenterMachine)) {
                return null;
            }
            level.getChunkSource().addRegionTicket(PAD_VIEW, new ChunkPos(address.pos()), 3, owner.id);
        }
        TelemetryCenterMachine machine = level != null && level.hasChunkAt(address.pos())
                && MetaMachine.getMachine(level, address.pos()) instanceof TelemetryCenterMachine found ? found : null;
        return new Access(storage, owner, machine);
    }

    static ModularUI open(Player player, IUIHolder holder, Supplier<TelemetryAssets.Address> address, boolean fixed) {
        var dashboard = new TelemetryDashboard();
        var panel = ControlPanel.details(7, 31, WIDTH - 14, 93, player instanceof ServerPlayer server
                ? lines -> lines.addAll(dashboard.read(server, address.get(), !fixed)) : null);
        var ui = ControlPanel.open(WIDTH, 237, holder, player, "immersiveastra.telemetry.title").widget(panel);
        ui.widget(ControlPanel.diagram(128, WIDTH, player instanceof ServerPlayer server ? () -> {
            dashboard.read(server, address.get(), !fixed);
            return dashboard.procedure;
        } : null));
        ui.widget(button(9, "previous_page", () -> { dashboard.page = Math.max(0, dashboard.page - 1); dashboard.nextRefresh = 0; }));
        ui.widget(button(81, "next_page", () -> { dashboard.page++; dashboard.nextRefresh = 0; }));
        ui.widget(button(153, "previous_task", () -> dashboard.select(player, address, -1)));
        ui.widget(button(225, "next_task", () -> dashboard.select(player, address, 1)));
        ui.widget(ControlPanel.button(211, 8, 74, 17, "immersiveastra.telemetry.signals_toggle", () -> {
            dashboard.signals = !dashboard.signals;
            dashboard.page = 0;
            dashboard.nextRefresh = 0;
        }));
        if (fixed) ui.widget(ControlPanel.button(293, 8, 72, 17, "immersiveastra.workflow.open", () -> {
            if (player instanceof ServerPlayer server) {
                var current = access(server, address.get());
                if (current != null && current.machine != null) {
                    cn.minerealms.ImmersiveAstra.workflow.WorkflowNetwork.open(server, current.machine);
                }
            }
        }));
        if (fixed) ui.widget(ControlPanel.button(145, 8, 62, 17, "immersiveastra.cabin.open", () -> {
            if (player instanceof ServerPlayer server) {
                var center = access(server,address.get());
                if (center != null && center.machine != null)
                    cn.minerealms.ImmersiveAstra.station.CabinYard.ground(server,center.machine);
            }
        }));
        if (fixed) ui.widget(button(297, "team_toggle", () -> {
            if (player instanceof ServerPlayer server) {
                var controller = address.get();
                if (access(server, controller) == null) {
                    if (controller.dimension().equals(server.level().dimension())
                            && controller.pos().closerToCenterThan(server.position(), 8)) {
                        var type = TelemetryAssets.trackable(MetaMachine.getMachine(server.level(), controller.pos()));
                        if (TelemetryAssets.centerType(type)) {
                            TelemetryAssets.get(server.server).claim(server, controller.pos(), type);
                        }
                    }
                    dashboard.nextRefresh = 0;
                    return;
                }
                var current = access(server, controller);
                if (current != null) current.storage.share(current.center, server.getUUID());
                dashboard.nextRefresh = 0;
            }
        }));
        return ui;
    }

    private void select(Player player, Supplier<TelemetryAssets.Address> address, int step) {
        if (!(player instanceof ServerPlayer server)) return;
        var allowed = access(server, address.get());
        if (allowed != null && allowed.machine != null && allowed.machine.powered()) {
            allowed.storage.select(server.server, allowed.center, server.getUUID(), step);
        }
        nextRefresh = 0;
    }

    private List<Component> read(ServerPlayer player, TelemetryAssets.Address address, boolean pad) {
        long now = player.server.getTickCount();
        if (now < nextRefresh) return last;
        nextRefresh = now + 20;
        var text = new ArrayList<Component>();
        procedure = FlightProcedure.EMPTY;
        var access = access(player, address, pad);
        if (access == null) text.add(TelemetryAssets.status("denied"));
        else if (access.machine == null) text.add(TelemetryAssets.status("offline"));
        else if (!access.machine.powered()) text.add(TelemetryAssets.status(access.machine.serviceStatus()));
        else if (signals) {
            var endpoints = cn.minerealms.ImmersiveAstra.workflow.SignalNetworkInspector.dashboard(
                    player, access.storage.registered(access.center.id));
            int pages = Math.max(1, (endpoints.size() + ROWS - 1) / ROWS);
            page = Math.min(page, pages - 1);
            text.add(Component.translatable("immersiveastra.telemetry.signals_title"));
            text.add(Component.translatable("immersiveastra.telemetry.page", page + 1, pages, endpoints.size()));
            text.addAll(endpoints.subList(page * ROWS, Math.min(endpoints.size(), (page + 1) * ROWS)));
        } else {
            var center = access.center;
            text.add(TelemetryAssets.status(center.team && TelemetryTeams.available() ? "team" : "personal"));
            var task = TelemetryAssets.focused(center, access.storage.tasks(player.server, center, player.getUUID()));
            if (task == null) text.add(TelemetryAssets.status("no_task"));
            else {
                procedure = task.procedure();
                text.add(Component.translatable("immersiveastra.telemetry.focus", task.name(), task.phase(),
                        task.id().toString().substring(0, 8)));
                text.add(Component.translatable("immersiveastra.telemetry.metrics", (long) task.elapsed(),
                        task.height(), task.dimension().toString()));
                if (task.propellant() >= 0) text.add(Component.translatable("immersiveastra.telemetry.propellant", (long)task.propellant()));
                if (!task.failure().isBlank()) text.add(Component.literal(task.failure()).withStyle(net.minecraft.ChatFormatting.RED));
            }
            var rows = new ArrayList<>(access.storage.rows(player.server, center, player.getUUID()));
            for (var laser : cn.minerealms.ImmersiveAstra.belt.vessel.VesselLasers.dashboard(
                    player.server, center.id, player.getUUID()))
                rows.add(new TelemetryAssets.Row("laser", Component.literal(laser.label()), laser.summary()));
            int pages = Math.max(1, (rows.size() + ROWS - 1) / ROWS);
            page = Math.min(page, pages - 1);
            text.add(Component.translatable("immersiveastra.telemetry.page", page + 1, pages, rows.size()));
            for (int i = page * ROWS; i < Math.min(rows.size(), (page + 1) * ROWS); i++) {
                var row = rows.get(i);
                text.add(Component.translatable("immersiveastra.telemetry.asset", TelemetryAssets.status(row.category()),
                        row.label(), row.status()));
            }
        }
        last = List.copyOf(text);
        return last;
    }

    private static ButtonWidget button(int x, String name, Runnable action) {
        return ControlPanel.button(x, 215, 68, 18, "immersiveastra.telemetry." + name, action);
    }
}
