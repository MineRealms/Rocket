package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

import net.minecraft.world.Container;

/** Direct testimony is never a reservation. Only a live container transaction can move stock. */
final class WorkEvidence {
    static void see(CrewOrder w,String site,BlockPos pos,Container contents) {
        if (w.product.isEmpty() || !w.job.getBoolean("Active") || site.equals("工具箱") || site.equals("备件箱")) return;
        var observations=w.job.getCompound("Evidence");
        var before=observations.getCompound(site);
        if (w.now==before.getLong("Seen") && before.hasUUID("Who")
                && w.hand.getUUID().equals(before.getUUID("Who"))) return;
        int stock=CrewOrder.count(contents,w.product);
        StockInquiry.observe(w,site,stock);
        int keep=w.reserve(site,w.product);
        String world=w.level.dimension().location().toString();
        remember(observations,site,world,pos,w.hand.getUUID(),w.hand.getName().getString(),w.now,stock,keep);
        w.job.put("Evidence",observations);
    }

    static void remember(CompoundTag all,String site,String world,BlockPos pos,UUID who,String name,long now,int count,int keep) {
        var prior=all.getCompound(site);
        if (prior.contains("Seen") && prior.getLong("Seen")>now) return;
        var next=new CompoundTag();
        if (prior.getLong("At")==pos.asLong() && world.equals(prior.getString("World"))) {
            if (prior.getInt("Stock")!=count) {
                prior.remove("Last");
                next.put("Last",prior);
            } else if (prior.contains("Last")) next.put("Last",prior.getCompound("Last"));
        }
        next.putUUID("Who",who);
        next.putString("Witness",name.substring(0,Math.min(48,name.length())));
        next.putString("World",world);
        next.putLong("At",pos.asLong());
        next.putLong("Seen",now);
        next.putInt("Stock",count);
        next.putInt("Keep",keep);
        if (!all.contains(site) && all.size()>=12)
            all.getAllKeys().stream().min(Comparator.comparingLong(k->all.getCompound(k).getLong("Seen"))).ifPresent(all::remove);
        all.put(site,next);
    }

    private static String observation(CompoundTag e,long now) {
        long age=Math.max(0,now-e.getLong("Seen"));
        return e.getString("Witness")+" "+age/20+" 秒前亲见 "+e.getInt("Stock")+" 件"
                +(age>1200?"（已过期）":"");
    }
    static String explain(BandData.Band band,long now) {
        var book=band.workOrder;
        var out=new StringJoiner("\n");
        if (book.contains("StockInquiry")) out.add(StockInquiry.summary(band,now));
        for (var job:FactoryFleet.jobs(book.getCompound("Job"))) {
            if (!job.contains("Stage")) continue;
            if (job.hasUUID("Issuer") && !band.canManage(job.getUUID("Issuer"))) {
                out.add("派工授权已撤回，等待队长复核"); continue;
            }
            out.add((job.getBoolean("Active")?"正在":"上次")+job.getString("Stage")+" · "+CrewOrders.describe(job));
            var trail=job.getList("Trail",10);
            if (!trail.isEmpty()) out.add(TaskTrace.summary(job));
            if (job.contains("Reason")) out.add((job.getBoolean("Active")?"判断依据 ":"历史调查 ")+job.getString("Reason"));
            if (job.contains("Alternatives")) out.add(job.getString("Alternatives"));
            var evidence=job.getCompound("Evidence");
            var local=PlanetSupply.view(book,job);
            var keys=new ArrayList<>(evidence.getAllKeys());
            keys.sort(Comparator.comparingLong((String k)->evidence.getCompound(k).getLong("Seen")).reversed());
            for (var key:keys) {
                var e=evidence.getCompound(key);
                var mark=local.getCompound(key);
                if (!e.getString("World").equals(mark.getString("World")) || e.getLong("At")!=mark.getLong("At")
                        || mark.hasUUID("Issuer") && !band.canManage(mark.getUUID("Issuer"))) continue;
                out.add(key+" "+BlockPos.of(e.getLong("At")).toShortString()+" · "
                        +(e.contains("Last")?observation(e.getCompound("Last"),now)+" → ":"")
                        +observation(e,now)+"，保留 "+e.getInt("Keep")+"，取用前复查");
            }
            if (job.getBoolean("Active")) {
                var lot=job.getCompound("Industrial").getCompound("Lot");
                out.add(lot.hasUUID("Ticket")?"已投料，核对机台回执后收货，不重复投料"
                        :job.contains("Plan")?"下一步按计划复核 "+job.getString("Plan"):"下一次到场核对授权、通路和实物，再继续原单");
            }
            if (out.length()>1800) break;
        }
        if (book.contains("ResponseLog")) out.add(Response.report(book));
        for (var raw:book.getCompound("Office").getList("Rules",10)) {
            var r=(CompoundTag)raw;
            if (!FreightTerms.allowed(band,r) || !FreightTerms.allowed(band,r.getCompound("Depot"))) continue;
            if (r.contains("Terms")) out.add(FreightTerms.describe(r.getCompound("Terms"),now)+" "+r.getString("Note"));
            if (r.contains("Pact") && FreightTerms.allowed(band,r.getCompound("Pact"))) {
                var info=r.getCompound("DispatchEstimate");
                long age=now-info.getLong("Seen");
                out.add(r.getCompound("Depot").getString("World")+" 目标 "+r.getInt("Target")+" · "
                        +(info.contains("Seen") && age>=0 && age<1200?info.getString("Reason"):"等待下一次实物复核")
                        +"，"+r.getString("Note"));
            }
            if (r.contains("DispatchPlan")) out.add("上次方案 "+r.getString("DispatchPlan"));
        }
        return out.length()==0?"未记录现场观察，先派单再查看":out.toString();
    }
}
