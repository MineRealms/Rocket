package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcDecision;
import cn.minerealms.astracivilization.storage.NpcLifeMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import static cn.minerealms.astracivilization.storage.NpcDecision.add;

/** Called on the server thread for one selected hand. All order information is management-only. */
final class HandDecision {
    private HandDecision() {}

    static CompoundTag snapshot(ServerPlayer player,HandEntity hand) {
        if (hand.level()!=player.serverLevel() || !hand.isAlive() || !player.isAlive()
                || player.distanceToSqr(hand)>1024) return null;
        var id=hand.getUUID();
        var band=BandData.get(player.serverLevel()).forHand(id);
        if (band==null) return hand.commander()==null ? NpcLifeMap.snapshot(player,hand):null;
        if (!band.commander.equals(hand.commander()) || !band.canManage(player.getUUID())) return null;
        var out=NpcDecision.publicView(hand);
        var order=band.effectiveOrder(id);
        String duty=switch(order) {
            case WORK -> "派工";
            case FOLLOW -> "跟随";
            case PATROL -> "巡逻";
            case STAY -> "待命";
        };
        boolean busy=hand.isOnFire() || hand.isSleeping() || hand.getTarget()!=null;
        add(out,"Observations","当前指令 "+duty+" · 饥饿 "+hand.hunger());
        if (!busy) out.putString("Task",duty+" · "+out.getString("Task"));
        var cargo=hand.jobs.shipment();
        if (!cargo.isEmpty()) add(out,"Observations","随身货物 "+cargo.getHoverName().getString()+" ×"+cargo.getCount());
        add(out,"Reasons",hand.jobs.gatherWarning);
        var d=hand.getPersistentData().getCompound("AstraDeliberation");
        long age=hand.level().getGameTime()-d.getLong("Since");
        if (age>=0 && age<450 && d.contains("Choice")) {
            add(out,"Plans","近期选择 "+d.getString("Choice"));
            add(out,"Reasons",d.getString("Why"));
        }
        var proposal=d.getCompound("Proposal");
        long ago=hand.level().getGameTime()-proposal.getLong("Time");
        if (ago>=0 && ago<160 && hand.level().dimension().location().toString().equals(proposal.getString("World"))) {
            add(out,"Plans",proposal.getString("Steps"));
        }
        if (d.contains("ReflectionAt") && hand.level().getGameTime()>=d.getLong("ReflectionAt")
                && hand.level().getGameTime()-d.getLong("ReflectionAt")<600)
            add(out,"Results",d.getString("Reflection"));
        if (!busy && order==BandData.Order.WORK && (hand.jobs.pursuingWork() || hand.jobs.storingSupplies()))
            out.putString("Next",hand.jobs.liveStep());
        long now=hand.level().getGameTime();
        var notes=hand.getPersistentData().getList("BandfolkRecordedLines",10);
        for (int i=notes.size()-1;i>=Math.max(0,notes.size()-4);i--) {
            var note=notes.getCompound(i);
            if (!note.hasUUID("Teacher") || !band.canManage(note.getUUID("Teacher"))
                    || !note.hasUUID("Worker") || !id.equals(note.getUUID("Worker"))
                    || !note.hasUUID("Team") || !band.commander.equals(note.getUUID("Team"))) continue;
            add(out,"Teaching",note.getString("Target")+" ×"+note.getInt("Count")+" · "
                    +note.getList("Operations",10).size()+" 道工序 · 取料 "+note.getInt("Trips")+" 次"
                    +"，补投 "+note.getInt("FeedCorrections")+" 次"+(note.contains("Origin")?"，已迁移":"")
                    +(note.contains("LastUseAt")?(note.getBoolean("LastUseOk")?"，复验通过":"，复验受阻"):""));
        }
        var board=band.workOrder.getCompound("Job");
        if (board.isEmpty()) return out;
        var job=FactoryFleet.forHand(board,id);
        var role=Workshop.role(job,id);
        if (role==null) return out;
        var current=job.getCompound(role);
        if (!busy && order==BandData.Order.WORK) {
            out.putString("Task","工单 "+role+" · "+job.getString("Stage"));
            if (!current.getString("Message").isBlank()) out.putString("Next",current.getString("Message"));
        } else add(out,"Plans","保留工单 "+role+" · "+job.getString("Stage"));
        add(out,"Reasons",current.getString("Fault"));
        int goal=job.getInt("Count"),have=job.getInt("Counted");
        long since=now-job.getLong("CountedAt");
        if (job.contains("CountedAt") && goal>0 && have>=0 && have<=goal && since>=0) {
            add(out,"Results",since/20+" 秒前清点交付箱 "+have+" / "+goal);
            if (order==BandData.Order.WORK && !busy && !out.contains("Elapsed")) {
                out.putString("Scope","上次清点");
                out.putInt("Progress",(int)(100L*have/goal));
            }
        }
        var trace=job.getCompound("FactoryTrace");
        if (job.hasUUID("Id") && trace.hasUUID("Order") && job.getUUID("Id").equals(trace.getUUID("Order"))) {
            add(out,"Observations",trace.getString("Checks"));
            add(out,"Reasons",FactoryExperiment.nextProbe(trace,now));
            add(out,"Reasons",FactoryExperiment.describe(trace));
            add(out,"Reasons",trace.getString("Investigation"));
            add(out,"Plans",trace.getString("Route"));
            add(out,"Plans",trace.getString("PowerPlan"));
            add(out,"Plans",trace.getString("Fallback"));
            add(out,"Results",trace.getCompound("Response").getString("Summary"));
        }
        var log=job.getList("Trail",10);
        for (int i=log.size()-1;i>=Math.max(0,log.size()-16);i--) {
            var event=log.getCompound(i);
            if (role.equals(event.getString("Role"))) add(out,"Results",event.getString("Stage")+" · "
                    +event.getString("Type")+" "+event.getString("Cause"));
        }
        return out;
    }
}
