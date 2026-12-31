package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcLessons;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;

/**
 * Evidence from completed work, separate from the short-lived inventory and reservation data.
 * These scores are estimates, never permission to claim an item, enter a site or change an order.
 */
final class WorkLessons extends NpcLessons<HandEntity> {
    enum Job {
        HAUL("搬运"), MAKE("制作"), SMELT("熔炼");
        final String label;
        Job(String label) { this.label=label; }
    }

    private static final String KEY="WorkLessons";
    WorkLessons(HandEntity self) { super(self); }

    @Override protected UUID craftTeacher(String key) {
        if (!self.getPersistentData().contains(FieldTeaching.SKILLS) || !key.startsWith("minecraft:")) return null;
        var skills=self.getPersistentData().getCompound(FieldTeaching.SKILLS);
        var methods=skills.getCompound("Methods");
        if (!methods.hasUUID(key) || !skills.hasUUID("Team") || !skills.getUUID("Team").equals(self.commander())
                || skills.getCompound("Steps").getCompound(key).contains("Workflow")
                || !(self.level() instanceof net.minecraft.server.level.ServerLevel level)) return null;
        var band=BandData.get(level).forHand(self.getUUID());
        var teacher=methods.getUUID(key);
        return band!=null && band.commander.equals(self.commander()) && band.canManage(teacher)?teacher:null;
    }

    @Override protected CompoundTag journal(boolean write) {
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

    double method(String recipe) {
        var report=read("TeamCraft",recipe);
        double demonstration=FieldTeaching.adjustment(self,recipe);
        if (report==null && demonstration==0) return estimate("Plan",recipe);
        var own=read("Plan",recipe);
        boolean recent=report!=null && world().equals(report.getString("World"))
                && report.getLong("When")<=now() && now()-report.getLong("When")<HORIZON
                && (own==null || report.getLong("When")>own.getLong("When"));
        // Keep the authorized player's demonstration. A failed attempt can
        // suspend its bonus while the bench is rechecked, never veto a recipe
        // or erase a machine setup. A subsequent real success restores it.
        if (demonstration<0 && own!=null && own.contains("LastOK") && !own.getBoolean("LastOK")
                && now()>=own.getLong("When") && now()-own.getLong("When")<1200
                && world().equals(own.getString("World"))
                && self.level() instanceof net.minecraft.server.level.ServerLevel level) {
            var id=net.minecraft.resources.ResourceLocation.tryParse(recipe);
            if (id!=null && level.getRecipeManager().byKey(id).map(net.minecraft.world.item.crafting.RecipeHolder::value)
                    .orElse(null) instanceof net.minecraft.world.item.crafting.CraftingRecipe) demonstration=0;
        }
        return (recent ? .8*estimate(report) : estimate("Plan",recipe))+demonstration;
    }

    // Order telemetry can change a supervisor's plan. It must never finish
    // their lesson, certify a walk, or let them demonstrate another's work.
    private boolean sameCrew(HandEntity worker) {
        return self.commander()!=null && self.commander().equals(worker.commander()) && self.level()==worker.level();
    }

    void routeReport(HandEntity worker,BlockPos bench,BlockPos to,boolean ok,int ticks) {
        if (ticks<=0 || !sameCrew(worker)) return;
        var key=path(bench,to);
        var last=read("TeamRoute",key);
        if (!ok && last!=null && !last.getBoolean("Open") && now()-last.getLong("When")<100) return;
        if (ok && last!=null && !last.getBoolean("Open")) last.putDouble("Cost",0);
        double travel=Math.max(5,(Math.sqrt(bench.distSqr(to))-2)*5);
        record("TeamRoute",16,key,to.toShortString(),ok,ticks,ok?Mth.clamp((ticks-travel)/5,-3,10):21);
        var report=read("TeamRoute",key);
        report.putBoolean("Open",ok);
        report.putUUID("Worker",worker.getUUID());
    }

    @Override public void reconsider(BlockPos bench,BlockPos store) {
        super.reconsider(bench,store);
        var report=read("TeamRoute",path(bench,store));
        if (report!=null && !report.getBoolean("Open")) report.putDouble("Cost",0);
    }

    void productionReport(HandEntity worker,String recipe,boolean ok,int ticks) {
        if (worker==self || ticks<=0 || recipe.isEmpty() || !sameCrew(worker)) return;
        record("TeamCraft",16,recipe,recipe,ok,ticks,ok?Mth.clamp((ticks-25)/10.0-1.2,-2,5):8);
        var report=read("TeamCraft",recipe);
        report.putUUID("Worker",worker.getUUID());
        report.putString("World",world());
    }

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
        for (var key:new String[]{"TeamRoute","TeamCraft"})
            if (d.contains(key) && now()-d.getLong(key+"At")<(key.equals("TeamRoute")?6000:HORIZON))
                out.append("\n同伴回执  ").append(d.getString(key+"Last"));
        return out.toString();
    }
}
