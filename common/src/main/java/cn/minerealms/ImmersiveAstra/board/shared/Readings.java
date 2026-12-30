package cn.minerealms.ImmersiveAstra.board.shared;

import cn.minerealms.ImmersiveAstra.telemetry.*;
import cn.minerealms.ImmersiveAstra.freight.FreightData;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerPlayer;
import java.util.*;

/** A snapshot contains only numeric samples and their display names. */
public final class Readings {
    private final CompoundTag values = new CompoundTag();
    private final Set<String> selected;

    private Readings(Set<String> selected) { this.selected = selected; }

    public boolean wants(String key) {
        return values.size() < 256 && (selected == null || selected.contains(key));
    }

    public boolean wantsSource(UUID id) {
        return values.size() < 256 && (selected == null || selected.stream().anyMatch(key -> key.endsWith(":" + id)));
    }

    public void add(String key, String name, double value) {
        if (!wants(key) || !Double.isFinite(value)) return;
        var entry = new CompoundTag();
        entry.putString("name",name.substring(0,Math.min(64,name.length())));
        entry.putLong("v",Math.round(value));
        values.put(key,entry);
    }

    static ListTag choices(ServerPlayer player) {
        var list = new ListTag();
        for (var ref : TelemetryAssets.get(player.server).boardCenters(player.getUUID())) {
            var t = new CompoundTag();
            t.putUUID("id",ref.id());
            t.putString("name",ref.dimension().location().getPath()+"  "+ref.pos().toShortString());
            list.add(t);
        }
        return list;
    }

    static CompoundTag sample(ServerPlayer player, UUID owner, CompoundTag doc, boolean catalog) {
        var selected = new HashSet<String>();
        if (!catalog) for (Tag item : Drawing.items(doc)) {
            var e = (CompoundTag)item;
            if (e.getString("type").matches("meter|chart")) selected.add(e.getString("value"));
        }
        var out = new Readings(catalog ? null : selected);
        if (!doc.hasUUID("center") || !catalog && selected.isEmpty()) return out.values;
        var id = doc.getUUID("center");
        var ledger = TelemetryAssets.get(player.server);
        var ref = ledger.registered(id);
        if (ref == null || !TelemetryAssets.centerType(ref.type()) || !ledger.canView(id,owner)
                || !ledger.canView(id,player.getUUID())) return out.values;
        var level = player.server.getLevel(ref.dimension());
        if (level == null || !level.hasChunkAt(ref.pos())
                || !(MetaMachine.getMachine(level,ref.pos()) instanceof TelemetryCenterMachine machine)
                || !machine.isFormed() || !machine.powered()) return out.values;
        var allowed = WhiteboardProbe.allowed(ledger,machine,owner,player.getUUID());
        if (allowed == null) return out.values;
        out.add("center:online","IA",1);
        WhiteboardProbe.collect(out,player,ledger,machine,allowed);
        EnvironmentTelemetry.collect(out,player.server,ledger,machine,id,player.getUUID());
        cn.minerealms.ImmersiveAstra.belt.salvage.Salvage.readings(out,player.server,allowed);
        for (var laser : cn.minerealms.ImmersiveAstra.belt.vessel.VesselLasers.readings(
                player.server,allowed,owner,player.getUUID())) {
            if (!out.wantsSource(laser.id())) continue;
            for (String key : cn.minerealms.ImmersiveAstra.workflow.WorkflowNodes.LASER_METRICS)
                out.add(key+":"+laser.id(),laser.label(),laser.metric(key));
        }
        for (var route : FreightData.get(player.server).displayViews(player.server,allowed,player.getUUID())) {
            out.add("pending:"+route.id(),route.name(),route.pending());
            out.add("delivered:"+route.id(),route.name(),route.delivered());
        }
        return out.values;
    }
}
