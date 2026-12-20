package cn.minerealms.astracivilization.bandfolk;

import java.util.Comparator;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;

/**
 * Evidence from completed work, separate from the short-lived inventory and reservation data.
 * These scores are estimates, never permission to claim an item, enter a site or change an order.
 */
final class WorkLessons {
    enum Job {
        HAUL("搬运"), MAKE("制作"), SMELT("熔炼");
        final String label;
        Job(String label) { this.label=label; }
    }

    private static final String KEY="WorkLessons";
    private static final int HORIZON=48000;
    private final HandEntity self;

    WorkLessons(HandEntity self) { this.self=self; }

    private long now() { return self.level().getGameTime(); }
    private String world() { return self.level().dimension().location().toString(); }

    private CompoundTag journal(boolean write) {
        var team=self.commander();
        if (team==null) return null;
        var root=self.getPersistentData();
        if (!write && !root.contains(KEY)) return null;
        var book=root.getCompound(KEY);
        if (book.hasUUID("Team") && team.equals(book.getUUID("Team"))) return book;
        if (!write) return null;
        book=new CompoundTag();
        book.putUUID("Team",team);
        root.put(KEY,book);
        return book;
    }

    private CompoundTag read(String group,String key) {
        var book=journal(false);
        if (book==null || !book.contains(group)) return null;
        var rows=book.getCompound(group);
        return rows.contains(key) ? rows.getCompound(key) : null;
    }

    private double freshness(CompoundTag row) {
        return row==null ? 0 : Mth.clamp(1-(now()-row.getLong("When"))/(double)HORIZON,0,1);
    }

    // A recent result can reverse an old trend. Retain totals for inspection, but don't let a
    // veteran with thousands of old successes drown out a change in the world.
    private void record(String group,int limit,String key,String label,boolean ok,int ticks,double delta) {
        var book=journal(true);
        if (book==null) return;
        var rows=book.getCompound(group);
        if (!book.contains(group)) book.put(group,rows);
        if (!rows.contains(key) && rows.size()>=limit)
            rows.getAllKeys().stream().min(Comparator.comparingLong(k -> rows.getCompound(k).getLong("When")))
                    .ifPresent(rows::remove);
        var row=rows.getCompound(key);
        double old=freshness(row);
        if (old==0) row=new CompoundTag();
        int n=row.getInt("Count");
        double inertia=n==0 ? 0 : .52*old;
        row.putDouble("Cost",inertia*row.getDouble("Cost")+(1-inertia)*delta);
        row.putInt("Count",Math.min(1000000,n+1));
        if (ok) row.putInt("Success",Math.min(1000000,row.getInt("Success")+1));
        row.putInt("Ticks",(int)Math.round((row.getInt("Ticks")*(double)n+ticks)/(n+1)));
        row.putLong("When",now());
        rows.put(key,row);
        book.putString(group+"Last",label+"  成功 "+row.getInt("Success")+"/"+row.getInt("Count")
                +"  平均 "+row.getInt("Ticks")+" 刻"+(ok ? "" : "  上次受阻"));
        book.putLong(group+"At",now());
    }

    private double estimate(String group,String key) {
        return estimate(read(group,key));
    }

    private double estimate(CompoundTag row) {
        if (row==null) return 0;
        double confidence=1-1.0/(1+row.getInt("Count"));
        return row.getDouble("Cost")*confidence*freshness(row);
    }

    private String path(BlockPos from,BlockPos to) {
        return world()+"/"+(from.getX()>>3)+"/"+(from.getY()>>3)+"/"+(from.getZ()>>3)+"/"+to.asLong();
    }

    boolean sameLeg(BlockPos a,BlockPos b,BlockPos to) {
        return path(a,to).equals(path(b,to));
    }

    // A receipt proves the store is reachable from somewhere. If the worker started
    // elsewhere, retire the veto without inventing an outbound travel time.
    void reconsider(BlockPos bench,BlockPos store) {
        var old=read("Road",path(bench,store));
        if (old!=null && !old.getBoolean("Open")) old.putDouble("Cost",0);
    }

    double routeCost(BlockPos from,BlockPos to) {
        var key=path(from,to);
        var row=read("Road",key);
        if (row==null) return 0;
        return estimate(row)*Mth.clamp(1-(now()-row.getLong("When"))/6000.0,0,1);
    }

    void route(BlockPos from,BlockPos to,boolean reached,int ticks) {
        if (ticks<=0 || self.commander()==null) return;
        String key=path(from,to);
        var last=read("Road",key);
        if (!reached && last!=null && !last.getBoolean("Open") && now()-last.getLong("When")<100) return;
        double travel=Math.max(5,(Math.sqrt(from.distSqr(to))-2)*5);
        // Evidence that a closed route has reopened supersedes the old obstruction.
        if (reached && last!=null && !last.getBoolean("Open")) last.putDouble("Cost",0);
        record("Road",32,key,to.toShortString(),reached,ticks,
                reached ? Mth.clamp((ticks-travel)/5,-3,10) : 21);
        read("Road",key).putBoolean("Open",reached);
        journal(true).putString("RoadWorld",world());
    }

    // Count only intervals during active execution. Time offline, on standby, in combat or
    // waiting for a missing chunk must not be charged as work done by the carrier.
    static int pulse(CompoundTag task,long now) {
        long gap=now-task.getLong("Pulse");
        int delta=task.contains("Pulse") && gap>0 && gap<=20 ? (int)gap : 0;
        task.putLong("Pulse",now);
        return delta;
    }

    static void advance(CompoundTag task,int elapsed) {
        task.putInt("Effort",Math.min(24000,task.getInt("Effort")+elapsed));
    }

    double colleague(UUID worker,Job work) {
        return estimate("Peer",worker+"/"+work);
    }

    void feedback(HandEntity worker,Job work,boolean success,int ticks,double expected) {
        if (self.commander()==null || !self.commander().equals(worker.commander()) || ticks<=0) return;
        double relative=ticks/Math.max(5,expected);
        double delta=success ? Mth.clamp(3*(relative-1)-3,-5,4) : 7;
        String key=worker.getUUID()+"/"+work;
        record("Peer",36,key,worker.getName().getString()+" "+work.label,success,ticks,delta);
        var row=read("Peer",key);
        row.putUUID("Worker",worker.getUUID());
        row.putString("Work",work.name());
    }

    double method(String recipe) { return estimate("Plan",recipe); }

    void production(String recipe,boolean ok,int ticks) {
        if (ticks<=0 || recipe.isEmpty()) return;
        record("Plan",32,recipe,recipe,ok,ticks,ok ? Mth.clamp((ticks-25)/10.0-1.2,-2,5) : 8);
    }

    String report() {
        var d=journal(false);
        if (d==null) return "";
        var out=new StringBuilder();
        // Only show suitable teammates from this band. Resolve their current names on request.
        if (self.level() instanceof net.minecraft.server.level.ServerLevel level && d.contains("Peer")) {
            var band=BandData.get(level).forHand(self.getUUID());
            if (band!=null && band.commander.equals(self.commander())) {
                var peers=d.getCompound("Peer");
                var line=new java.util.StringJoiner("，");
                for (var work:Job.values()) {
                    double best=-.4;
                    String name=null;
                    for (var key:peers.getAllKeys()) {
                        var row=peers.getCompound(key);
                        if (!row.hasUUID("Worker") || !work.name().equals(row.getString("Work"))) continue;
                        var who=row.getUUID("Worker");
                        var member=band.hands.get(who);
                        if (who.equals(self.getUUID()) || member==null) continue;
                        double cost=estimate(row);
                        if (cost<best) { best=cost; name=member.name; }
                    }
                    if (name!=null) line.add(work.label+"找"+name);
                }
                if (line.length()>0) out.append("\n熟悉的搭档  ").append(line);
            }
        }
        for (var key:new String[]{"Peer","Road","Plan"}) {
            if (!d.contains(key) || now()-d.getLong(key+"At")>=HORIZON
                    || key.equals("Road") && !world().equals(d.getString("RoadWorld"))) continue;
            out.append("\n").append(switch(key) { case "Peer" -> "分工"; case "Road" -> "路线"; default -> "工序"; })
                    .append("  ").append(d.getString(key+"Last"));
        }
        return out.toString();
    }
}
