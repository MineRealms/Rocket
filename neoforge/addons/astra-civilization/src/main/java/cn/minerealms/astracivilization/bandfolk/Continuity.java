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
                    pause.putUUID("Issuer",job.getUUID("Issuer"));
                    pause.putString("World",h.level().dimension().location().toString());
                    pause.putInt("Need",job.getInt("Need"));
                    pause.putInt("Pending",job.getInt("Pending"));
                    pause.putInt("Cargo",cargo(h));
                    pause.putInt("CargoMark",manifest(h));
                    h.getPersistentData().put(KEY,pause);
                    d=pause;
                }
                var chain=d.getList("Interrupts",10);
                String reason=why.isEmpty()?"参加互助":why;
                if (chain.isEmpty() || !reason.equals(chain.getCompound(chain.size()-1).getString("Why"))) {
                    var row=new CompoundTag();
                    row.putString("Why",reason);
                    row.putLong("At",h.level().getGameTime());
                    while (chain.size()>=5) chain.remove(0);
                    chain.add(row);
                    d.put("Interrupts",chain);
                }
            }
        }
        if (!why.isEmpty()) NpcDeliberation.consider(h,why,assigned?"先处理眼前的危险，之后核对原单和随身物资。":"安全优先。",false);
    }

    private static int cargo(HandEntity h) {
        var bag=h.jobs.freight;
        int count=0;
        for (int i=0;i<bag.getContainerSize();i++) count+=bag.getItem(i).getCount();
        return count;
    }

    // Diagnostic only. A match never authorises a withdrawal or skips a live count.
    private static int manifest(HandEntity h) {
        var bag=h.jobs.freight;
        int hash=1;
        for (int i=0;i<bag.getContainerSize();i++) {
            var stack=bag.getItem(i);
            hash=31*hash+(stack.isEmpty()?0:stack.save(NeoCivilCompat.REGISTRIES).hashCode());
        }
        return hash;
    }

    static void review(CrewOrder w) {
        var root=w.hand.getPersistentData();
        String stage=w.stage();
        if (root.contains(KEY)) {
            var d=root.getCompound(KEY);
            root.remove(KEY);
            if (d.hasUUID("Id") && d.hasUUID("Team") && w.job.hasUUID("Id") && w.job.getUUID("Id").equals(d.getUUID("Id"))
                    && w.band.commander.equals(d.getUUID("Team")) && d.getLong("At")<=w.now
                    && (!d.hasUUID("Issuer") || w.job.hasUUID("Issuer") && d.getUUID("Issuer").equals(w.job.getUUID("Issuer"))
                        && w.band.canManage(d.getUUID("Issuer")))) {
                w.actor.putInt("Resumes",w.actor.getInt("Resumes")+1);
                w.actor.putLong("Resumed",w.now);
                var chain=d.getList("Interrupts",10);
                var causes=new java.util.StringJoiner("、");
                for (var tag:chain) causes.add(((CompoundTag)tag).getString("Why"));
                boolean changed=!stage.equals(d.getString("Stage")) || d.getInt("Need")!=w.job.getInt("Need")
                        || d.getInt("Pending")!=w.job.getInt("Pending") || cargo(w.hand)!=d.getInt("Cargo")
                        || d.contains("CargoMark") && d.getInt("CargoMark")!=manifest(w.hand)
                        || !w.level.dimension().location().toString().equals(d.getString("World"));
                String summary=(chain.isEmpty()?"":causes+"后，")+(changed?"进度已变，按实物复核"+stage:"从"+stage+"继续")
                        +"，随身货物 "+cargo(w.hand)+"，待收 "+w.job.getInt("Pending")+"。";
                w.actor.putString("LastResume",summary);
                w.actor.putLong("AwayTicks",w.now-d.getLong("At"));
                NpcDeliberation.consider(w.hand,"接回原单",summary,true);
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
