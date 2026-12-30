package cn.minerealms.ImmersiveAstra.telemetry;

import com.gregtechceu.gtceu.api.GTValues;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import java.util.List;

import static cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenterMachine.message;

public final class TelemetryMenu extends AbstractContainerMenu {
    private final TelemetryCenterMachine machine;
    private final ServerPlayer viewer;
    private final ItemStack pad;
    private int nextRefresh, page, nextClick;
    private boolean signals;
    public CompoundTag display = new CompoundTag();

    static void open(ServerPlayer player, TelemetryCenterMachine center, ItemStack pad) {
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new TelemetryMenu(id, player, center, pad),
                message("title")));
    }

    public TelemetryMenu(int id, Inventory inventory) {
        this(id, null, null, ItemStack.EMPTY);
    }

    private TelemetryMenu(int id, ServerPlayer player, TelemetryCenterMachine center, ItemStack pad) {
        super(TelemetryNetwork.MENU.get(), id);
        this.viewer = player;
        this.machine = center;
        this.pad = pad;
    }

    @Override public boolean stillValid(Player player) {
        if (viewer == null) return player.level().isClientSide;
        return player == viewer && !player.isSpectator() && machine.powered() && machine.isFormed() && machine.allows(viewer.getUUID())
                && TelemetryAssets.mayView(TelemetryAssets.get(viewer.server).at(machine.address()), viewer.getUUID())
                && (pad.isEmpty() ? player.level() == machine.getLevel()
                        && player.blockPosition().distSqr(machine.getPos()) < 45 * 45
                        : player.getMainHandItem() == pad || player.getOffhandItem() == pad);
    }

    @Override public void clicked(int index, int button, net.minecraft.world.inventory.ClickType type, Player player) {}
    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }

    @Override public boolean clickMenuButton(Player player, int button) {
        if (viewer == null || !stillValid(player) || player.tickCount < nextClick) return false;
        nextClick = player.tickCount + 3;
        var ledger = TelemetryAssets.get(viewer.server);
        var access = ledger.at(machine.address());
        if(button==7){
            cn.minerealms.ImmersiveAstra.station.CabinYard.ground(viewer,machine);
            return true;
        }
        switch (button) {
            case 0, 1 -> page = Math.max(0,page + (button == 0 ? -1 : 1));
            case 2, 3 -> {
                var tasks = TelemetryReport.collect(machine,access).group("flight");
                if (tasks.isEmpty()) return false;
                int selected = 0;
                for (int i=0; i<tasks.size(); i++) if (tasks.get(i).id().equals(access.focus)) selected=i;
                access.focus = tasks.get(Math.floorMod(selected + (button == 2 ? -1 : 1), tasks.size())).id();
                ledger.setDirty();
            }
            case 4 -> {
                if (TelemetrySystems.signals == null) return false;
                signals = !signals;
                page = 0;
            }
            case 5 -> {
                if (!pad.isEmpty() || TelemetrySystems.openWorkflow == null) return false;
                TelemetrySystems.openWorkflow.accept(viewer,machine);
            }
            case 6 -> {
                if (!pad.isEmpty() || !access.owner.equals(viewer.getUUID())) return false;
                if (!access.team && !TelemetryTeams.available()) {
                    viewer.displayClientMessage(message("no_team"),true);
                    return false;
                }
                machine.shared = access.team = !access.team;
                ledger.setDirty();
                machine.markDirty();
            }
            default -> { return false; }
        }
        nextRefresh = 0;
        return true;
    }

    @Override public void broadcastChanges() {
        super.broadcastChanges();
        if (viewer == null || viewer.tickCount < nextRefresh || !stillValid(viewer)) return;
        nextRefresh = viewer.tickCount + 20;
        var ledger = TelemetryAssets.get(viewer.server);
        var access = ledger.at(machine.address());
        if (!pad.isEmpty()) TelemetryPad.retain((net.minecraft.server.level.ServerLevel)machine.getLevel(),machine.address(),access.id);
        var report = TelemetryReport.collect(machine,access);
        var data = new CompoundTag();
        data.putInt("menu",containerId);
        data.putString("tier",GTValues.VN[machine.workflowTier()]);
        data.putBoolean("shared",access.team);
        data.putBoolean("workflow",pad.isEmpty() && TelemetrySystems.openWorkflow != null);
        data.putBoolean("owner",pad.isEmpty() && access.owner.equals(viewer.getUUID()));
        data.putBoolean("signals",signals);
        data.putBoolean("inspect",TelemetrySystems.signals != null);
        var tasks = report.group("flight");
        if (!tasks.isEmpty()) {
            var task = tasks.stream().filter(t -> t.id().equals(access.focus)).findFirst().orElse(tasks.getFirst());
            var details = new ListTag();
            TelemetryNetwork.line(details,task.label(),viewer.serverLevel());
            for (var value : task.values()) TelemetryNetwork.line(details,value,viewer.serverLevel());
            data.put("flight", details);
            data.put("procedure",task.procedure().save());
        }
        List<TelemetryReport.Row> rows = signals && TelemetrySystems.signals != null
                ? TelemetrySystems.signals.apply(viewer, ledger.registered(access.id)).stream()
                .map(line -> new TelemetryReport.Row("signal",null,line,List.<Component>of())).toList()
                : report.rows();
        if (!signals) {
            rows = new java.util.ArrayList<>(rows);
            for (var laser : cn.minerealms.ImmersiveAstra.belt.vessel.VesselLasers.dashboard(
                    viewer.server, access.id, viewer.getUUID()))
                rows.add(new TelemetryReport.Row("laser", laser.id(),
                        Component.translatable("immersiveastra.telemetry.laser").append(" "+laser.label()), laser.summary()));
        }
        int pages = Math.max(1,(rows.size()+5)/6);
        page = Math.min(page,pages-1);
        data.putInt("page",page+1);
        data.putInt("pages",pages);
        data.putInt("total",rows.size());
        var summaries = new ListTag();
        for (var row : rows.subList(page*6,Math.min(rows.size(),page*6+6))) {
            var line = Component.empty().append(row.label());
            for (var value : row.values()) line.append("  ·  ").append(value);
            TelemetryNetwork.line(summaries,line,viewer.serverLevel());
        }
        data.put("rows",summaries);
        TelemetryNetwork.send(viewer,data);
    }
}
