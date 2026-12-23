package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcDeliberation;
import net.minecraft.nbt.CompoundTag;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/** A pointer to a deferred obligation. No inventory or mutable order is copied. */
final class Continuity {
    private static final String KEY="BandfolkInterrupted";
    private Continuity() {}

    static void suspend(HandEntity h,Band team,boolean assigned,String why) {
        if (assigned) {
            var job=FactoryFleet.forHand(team.workOrder.getCompound("Job"),h.getUUID());
            if (job.getBoolean("Active") && job.hasUUID("Id") && job.hasUUID("Issuer")
                    && team.canManage(job.getUUID("Issuer"))) {
                var d=h.getPersistentData().getCompound(KEY);
                if (!d.hasUUID("Id") || !d.getUUID("Id").equals(job.getUUID("Id"))) {
                    var pause=new CompoundTag();
                    pause.putUUID("Id",job.getUUID("Id"));
                    pause.putUUID("Team",team.commander);
                    pause.putString("Stage",job.getString("Stage"));
                    pause.putLong("At",h.level().getGameTime());
                    h.getPersistentData().put(KEY,pause);
                }
            }
        }
        if (!why.isEmpty()) NpcDeliberation.consider(h,why,assigned?"先处理眼前的危险，之后核对原单和随身物资。":"安全优先。",false);
    }

    static void review(CrewOrder w) {
        var root=w.hand.getPersistentData();
        String stage=w.stage();
        if (root.contains(KEY)) {
            var d=root.getCompound(KEY);
            root.remove(KEY);
            if (d.hasUUID("Id") && d.hasUUID("Team") && w.job.hasUUID("Id") && w.job.getUUID("Id").equals(d.getUUID("Id"))
                    && w.band.commander.equals(d.getUUID("Team"))) {
                w.actor.putInt("Resumes",w.actor.getInt("Resumes")+1);
                w.actor.putLong("Resumed",w.now);
                NpcDeliberation.consider(w.hand,"接回原单",
                        stage.equals(d.getString("Stage"))?"接着做"+stage+"，按现有货物补缺。":"同伴已推进任务，改从"+stage+"继续。",true);
                return;
            }
        }
        if (w.actor.contains("Resumed") && w.now-w.actor.getLong("Resumed")<60) return;
        if (w.actor.getLong("AlertAt")+40>w.now && w.actor.contains("LastAlert")) return;
        NpcDeliberation.consider(w.hand,stage,w.job.getBoolean("Blackout")
                ?"储能不足，保留已投批次，检查上游供电。":"按订单核对进度，已完成的工序不用重做。",false);
    }

    static void clear(HandEntity h) { h.getPersistentData().remove(KEY); }
}
