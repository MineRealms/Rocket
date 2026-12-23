package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import java.util.StringJoiner;

/** Durable bounded observations. Only successful inventory operations or receipts count as progress. */
final class TaskTrace {
    private TaskTrace() {}

    static void record(CrewOrder w,String kind,String reason) {
        var job=w.job;
        var rows=job.getList("Trail",10);
        String phase=w.stage();
        String detail=reason.substring(0,Math.min(240,reason.length()));
        if (!rows.isEmpty()) {
            var last=rows.getCompound(rows.size()-1);
            if (last.getString("Cause").equals(detail) && kind.equals(last.getString("Type"))
                    && last.getString("Stage").equals(phase) && last.getString("Role").equals(w.role)) {
                last.putInt("Attempts",Math.min(9999,last.getInt("Attempts")+1));
                last.putLong("Last",w.now);
                return;
            }
        }
        var row=new CompoundTag();
        row.putLong("Time",w.now);
        row.putString("Type",kind);
        row.putString("Stage",phase);
        row.putString("Role",w.role);
        row.putString("At",w.level.dimension().location()+" "+w.hand.blockPosition().toShortString());
        row.putString("Cause",detail);
        while (rows.size()>=16) rows.remove(0);
        rows.add(row);
        job.put("Trail",rows);
    }

    static String summary(CompoundTag job) {
        var rows=job.getList("Trail",10);
        var out=new StringJoiner("\n");
        for (int i=Math.max(0,rows.size()-5);i<rows.size();i++) {
            var r=rows.getCompound(i);
            out.add(r.getLong("Time")+"刻 "+r.getString("Role")+" "+r.getString("At")+" · "+r.getString("Stage")
                    +" → "+r.getString("Type")+" "+r.getString("Cause")
                    +(r.getInt("Attempts")>0?"（重复 "+r.getInt("Attempts")+" 次）":""));
        }
        return out.toString();
    }

    static void waitFor(CrewOrder w,String why) {
        record(w,"受阻",why);
        var actor=w.actor;
        if (!why.equals(actor.getString("Fault")) || w.now-actor.getLong("LastFault")>600) {
            actor.putString("Fault",why);
            actor.putInt("Backoff",0);
        } else actor.putInt("Backoff",Math.min(4,actor.getInt("Backoff")+1));
        actor.putLong("LastFault",w.now);
        // Never postpone handling a live machine cycle, a patient or a crew member in orbit.
        if (w.job.getBoolean("Adaptive") && w.bag.isEmpty() && !w.job.contains("Workshop")
                && !w.job.getCompound("Industrial").contains("Lot") && !w.job.contains("Inspecting"))
            w.hand.jobs.dispatchAfter=w.now+Math.min(200,30L<<actor.getInt("Backoff"));
    }

    static void progress(CrewOrder w) {
        w.actor.remove("Fault");
        w.actor.remove("Backoff");
        w.actor.remove("LastFault");
    }
}
