package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.nbt.CompoundTag;

/** One small, team-bound ledger per apprentice. No GT references on the vanilla path. */
final class TeachingEvidence {
    private static final String ROOT="BandfolkCoaches";
    static final String ROUTE="搬运", MACHINE="调机";
    enum Cause {
        PASS("验证成功"), METHOD("与示范矛盾"), EQUIPMENT("设备异常"), POWER("供电不足"),
        ACCESS("授权或箱锁"), STOCK("库存变化"), PATH("通路受阻"), CHANCE("概率未出"), UNKNOWN("未能核实");
        final String text;
        Cause(String text) { this.text=text; }
    }
    private TeachingEvidence() {}

    private static CompoundTag ledger(HandEntity h,BandData.Band band) {
        var data=h.getPersistentData().getCompound(ROOT);
        if (!data.hasUUID("Team") || !data.getUUID("Team").equals(band.commander)) {
            data=new CompoundTag();
            data.putUUID("Team",band.commander);
        }
        return data;
    }

    static void forget(HandEntity h,BandData.Band band,String domain) {
        var data=ledger(h,band);
        data.remove(domain);
        h.getPersistentData().put(ROOT,data);
    }

    // Lower is better. One success is insufficient to transfer confidence.
    static double cost(CrewOrder w,UUID teacher,String domain) {
        return cost(w.hand,w.band,teacher,domain);
    }

    static double cost(HandEntity hand,BandData.Band band,UUID teacher,String domain) {
        var row=ledger(hand,band).getCompound(domain).getCompound(teacher.toString());
        int good=row.getInt("Good"),bad=row.getInt("Wrong");
        return Math.min(3,bad)*1.5-(good<2?0:Math.min(6,good)*.25/(1+row.getDouble("Mean")/400));
    }

    static void note(CrewOrder w,UUID teacher,String domain,Cause cause,long duration,String topic) {
        if (!w.band.canManage(teacher) || !w.band.commander.equals(w.hand.commander())) return;
        var data=ledger(w.hand,w.band);
        var group=data.getCompound(domain);
        String key=teacher.toString();
        if (!group.contains(key) && group.size()>=16)
            group.getAllKeys().stream().min(Comparator.comparingLong(k->group.getCompound(k).getLong("Time"))).ifPresent(group::remove);
        var row=group.getCompound(key);
        row.putLong("Time",w.now);
        row.putString("Last",cause.text);
        row.putString("Topic",topic);
        long elapsed=Math.max(1,Math.min(1_000_000,duration));
        row.putLong("Duration",elapsed);
        if (cause==Cause.PASS) {
            row.putLong("Passes",row.getLong("Passes")+1);
            row.putInt("Good",Math.min(1000,row.getInt("Good")+1));
            row.putDouble("Mean",row.contains("Mean")?.75*row.getDouble("Mean")+.25*elapsed:elapsed);
            // Successful counterevidence gradually restores trust.
            if (row.getInt("Wrong")>0) row.putInt("Wrong",row.getInt("Wrong")-1);
        } else if (cause==Cause.METHOD) {
            row.putLong("Counterexamples",row.getLong("Counterexamples")+1);
            row.putInt("Wrong",Math.min(10,row.getInt("Wrong")+1));
            row.putInt("Good",Math.max(0,row.getInt("Good")-1));
        } else {
            row.putInt("Setbacks",Math.min(1000,row.getInt("Setbacks")+1));
            row.putString("LastSetback",cause.text);
        }
        group.put(key,row);
        data.put(domain,group);
        w.hand.getPersistentData().put(ROOT,data);
    }

    private static String progress(CompoundTag skills,CompoundTag row) {
        if (row.hasUUID("Ticket")) return "，实收 "+row.getInt("Received")+"，用时 "+row.getLong("Elapsed")+" 刻";
        String id=row.getString("Example");
        var result=skills.getCompound("Practice").getCompound(row.getUUID("Teacher")+"/"+id);
        if (id.equals(result.getString("Example")) && result.getLong("Updated")>=row.getLong("Taught")
                && row.getString("Setup").equals(result.getString("Setup"))
                && java.util.Objects.equals(row.getCompound("Workflow").get("Course"),result.get("Course"))) {
            if (result.getInt("Clean")>0) return "，已亲手验证，连续成功 "+result.getInt("Clean")+" 次";
            if (result.getInt("Faults")>0) return "，试做未通过，待复核";
        }
        return "，示范待验证";
    }

    static String report(HandEntity hand,BandData.Band band) {
        var result=new StringJoiner("\n");
        var ledger=ledger(hand,band);
        for (var domain:List.of(ROUTE,MACHINE)) {
            var group=ledger.getCompound(domain);
            for (String key:group.getAllKeys().stream().sorted(Comparator.comparingLong((String k)->group.getCompound(k).getLong("Time")).reversed())
                    .limit(6).toList()) {
                UUID id;
                try { id=UUID.fromString(key); } catch (IllegalArgumentException invalid) { continue; }
                if (!band.canManage(id)) continue;
                var player=hand.level().getPlayerByUUID(id);
                var row=group.getCompound(key);
                result.add(domain+" · "+(player==null?key.substring(0,8):player.getName().getString())+" 验证 "+row.getLong("Passes")
                        +"，反例 "+row.getLong("Counterexamples")+"，外因 "+row.getInt("Setbacks")+"。最近 "+row.getString("Topic")
                        +" "+row.getString("Last")+" "+row.getLong("Duration")+" 刻"
                        +(row.contains("LastSetback")?"，上次受阻 "+row.getString("LastSetback"):""));
            }
        }
        var skills=hand.getPersistentData().getCompound(FieldTeaching.SKILLS);
        if (skills.hasUUID("Team") && skills.getUUID("Team").equals(band.commander)) {
            var profiles=skills.getCompound("Instructors");
            profiles.getAllKeys().stream().map(profiles::getCompound)
                    .filter(r->r.hasUUID("Teacher") && band.canManage(r.getUUID("Teacher")))
                    .sorted(Comparator.comparingLong((CompoundTag r)->r.getLong("Taught")).reversed()).limit(3).forEach(row->
                            result.add(row.getString("Example")+" → "+row.getString("Expected")+"，"+row.getString("Setup")
                                    +progress(skills,row)));
        }
        return result.length()==0?"暂无可用的师承复盘":result.toString();
    }

    static void haulPause(CrewOrder w) {
        var job=w.job;
        if (!job.hasUUID("HaulTeacher") || job.getBoolean("HaulWaiting")
                || !w.band.canManage(job.getUUID("HaulTeacher")) || !job.hasUUID("Issuer")
                || !w.band.canManage(job.getUUID("Issuer")) || !w.band.commander.equals(w.hand.commander())) return;
        Cause cause=w.blockedRoute?Cause.PATH:Cause.UNKNOWN;
        for (String key:List.of("仓库","交付箱")) {
            var pos=w.site(key);
            if (pos!=null && w.level.hasChunkAt(pos) && CrewSpace.mayUse(w.level,pos,w.band.commander)
                    && HandStorage.inReach(w.level,w.hand,pos) && !HandStorage.unlocks(w.level,pos,w.hand)) cause=Cause.ACCESS;
        }
        job.putBoolean("HaulWaiting",true);
        note(w,job.getUUID("HaulTeacher"),ROUTE,cause,w.now-job.getLong("LessonStart"),"取送");
    }

    static void haulReceipt(CrewOrder w,int accepted) {
        var job=w.job;
        if (!job.hasUUID("HaulTeacher") || accepted<=0) return;
        job.putInt("TaughtStored",job.getInt("TaughtStored")+accepted);
        job.remove("HaulWaiting");
    }

    static void haulComplete(CrewOrder w) {
        var job=w.job;
        if (!job.hasUUID("HaulTeacher") || job.getBoolean("HaulRated") || job.getInt("TaughtStored")<=0) return;
        job.putBoolean("HaulRated",true);
        note(w,job.getUUID("HaulTeacher"),ROUTE,Cause.PASS,w.now-job.getLong("LessonStart"),"实交 "+job.getInt("TaughtStored"));
    }
}
