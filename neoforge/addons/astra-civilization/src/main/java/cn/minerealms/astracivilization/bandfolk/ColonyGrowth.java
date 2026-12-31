package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;
import static cn.minerealms.astracivilization.bandfolk.PlanetSupply.pos;

/** Per-rule, opt-in planning. Never modifies inventories, holds chunk tickets or issues flight orders. */
final class ColonyGrowth {
    private ColonyGrowth() {}
    private static final String HELP="基地 发展 规则编号 人均储备(0-64) 提前秒数(5-600)，拓建用预到岗人数代替人均储备。基地 发展 编号 关，基地 规划";
    private static final String KEY="Development";

    static String configure(ServerPlayer player,Band band,String[] args) {
        var office=band.workOrder.getCompound("Office");
        if (args[1].equals("规划")) return report(office);
        var list=office.getList("Rules",10);
        if (args.length<4 || !args[2].matches("[1-9][0-9]?")) return HELP;
        int n=Integer.parseInt(args[2]);
        if (n>list.size()) return "请先用 基地 状态 核对规则编号";
        var r=list.getCompound(n-1);
        if (!r.contains("Depot") || !(r.getBoolean("Cycle") || r.contains("Population") || r.contains("Blueprint")
                || r.contains("Receipt") || "供给".equals(r.getString("Mode")))) return "该规则没有可调整的发展目标";
        var depot=r.getCompound("Depot");
        if (!band.canManage(player.getUUID()) || !band.canManage(r.getUUID("Issuer"))
                || !band.canManage(depot.getUUID("Issuer"))) return "请核对队伍和授权";
        if (args.length==4 && args[3].equals("关")) {
            r.remove(KEY);
            BandData.get(player.serverLevel()).setDirty();
            return "已关闭规则 "+n+" 的发展预测，已接任务按原单结算";
        }
        if (args.length!=5 || !args[3].matches("[0-9]{1,2}") || !args[4].matches("[0-9]{1,3}")) return HELP;
        int per=Integer.parseInt(args[3]),seconds=Integer.parseInt(args[4]);
        if (per>64 || seconds<5 || seconds>600) return HELP;
        if (r.contains("Receipt") && r.getInt("Target")==0)
            return "此规则只按施工需求收货，请给拓建规则设置预到岗人数";
        if (r.getBoolean("Done") || r.contains("Center")) return "工程已完成或选址，按原计划继续";
        var p=new CompoundTag();
        p.putUUID("Issuer",player.getUUID());
        p.putInt("Per",per);
        p.putInt("Lead",seconds*20);
        r.put(KEY,p);
        var base=office.getCompound("Bases").getCompound(depot.getString("World"));
        base.remove("CensusAt");
        BandData.get(player.serverLevel()).setDirty();
        return "已开启规则 "+n+" 的发展预测，使用 基地 规划 查看";
    }

    // Shared with plot approval. One physical person counts once. Volunteers can
    // be doing other work, but their enrolment and its issuer must still be valid.
    static int population(ServerLevel level,Band band,BlockPos depot) {
        int people=level.getEntitiesOfClass(HandEntity.class,new AABB(depot).inflate(24),
                h->h.isAlive() && band.commander.equals(h.commander()) && band.hands.containsKey(h.getUUID())
                        && depot.closerToCenterThan(h.position(),24)).size();
        var board=band.workOrder.getCompound("Responders");
        for (var key:board.getAllKeys()) {
            if (!board.hasUUID(key) || !(level.getEntity(board.getUUID(key)) instanceof PathfinderMob m)
                    || m instanceof HandEntity || !m.isAlive() || !depot.closerToCenterThan(m.position(),24)) continue;
            var kit=m.getPersistentData().getCompound(Response.KEY);
            if (kit.hasUUID("Team") && band.commander.equals(kit.getUUID("Team"))
                    && kit.hasUUID("Issuer") && band.canManage(kit.getUUID("Issuer"))) people++;
        }
        return people;
    }

    // Called on the existing 40-tick team offset. Check at most one base and
    // count its residents just once, regardless of how many products it holds.
    static void tick(ServerLevel context,Band band,CompoundTag office,long now) {
        var rows=office.getList("Rules",10);
        for (int i=0;i<rows.size();i++) {
            int index=Math.floorMod(office.getInt("DevelopmentCursor")+i,rows.size());
            var r=rows.getCompound(index);
            if (!r.contains(KEY) || r.getBoolean("Done")) continue;
            var depot=r.getCompound("Depot");
            var base=office.getCompound("Bases").getCompound(depot.getString("World"));
            if (base.contains("CensusAt") && now>=base.getLong("CensusAt") && now-base.getLong("CensusAt")<100) continue;
            office.putInt("DevelopmentCursor",(index+1)%rows.size());
            base.putLong("CensusAt",now);
            var level=PlanetNetwork.world(context,depot);
            var at=pos(depot);
            var box=level!=null && band.canManage(depot.getUUID("Issuer")) && level.hasChunkAt(at)
                    && level.isPositionEntityTicking(at) ? PlanetSupply.store(level,band,at):null;
            int people=-1;
            for (var raw:rows) {
                var rule=(CompoundTag)raw;
                if (!rule.contains(KEY) || rule.getBoolean("Done") || !depot.equals(rule.getCompound("Depot"))) continue;
                var p=rule.getCompound(KEY);
                if (!band.canManage(p.getUUID("Issuer")) || !band.canManage(rule.getUUID("Issuer"))) {
                    rule.remove(KEY);
                    continue;
                }
                if (box==null) {
                    // Loaded depots are still checked above. Stagger repeated projections while asleep.
                    if (!p.getBoolean("Offline") || now>=p.getLong("NextProjection")
                            || p.getLong("NextProjection")>now+1200) {
                        project(p,now);
                        p.putLong("NextProjection",now+600+Math.floorMod(rule.getUUID("Id").hashCode(),600));
                    }
                    continue;
                }
                if (people<0) people=population(level,band,at);
                var item=NeoCivilCompat.item(rule.getCompound("Sample"));
                observe(rule,p,people,CrewOrder.count(box,item),now);
            }
            BandData.get(context).setDirty();
            return;
        }
    }

    // One bounded update from the last confirmed observation, even across a
    // restart. A predicted deficit is never an inventory withdrawal.
    static void project(CompoundTag p,long now) {
        p.putBoolean("Offline",true);
        if (!p.contains("Seen")) return;
        long age=Math.min(24000,Math.max(0,now-p.getLong("Seen")));
        int loss=(int)Math.floor(p.getDouble("Rate")*age);
        int estimate=Math.max(0,p.getInt("Stock")-loss);
        p.putInt("Projection",estimate);
        p.putInt("Pending",Math.max(0,p.getInt("Trigger")-estimate));
        p.putInt("Age",(int)age);
        // Keep the conservative one-day stock estimate for existing saves. The strategic
        // queue looks up to four weeks ahead without loading chunks or minting products.
        long span=Math.min(28L*24000,Math.max(0,now-p.getLong("Seen")));
        int future=Math.max(0,p.getInt("Stock")-(int)Math.min(Integer.MAX_VALUE,span*Math.max(0,p.getDouble("Rate"))));
        p.putInt("Outlook",future);
        p.putInt("Backlog",Math.max(0,p.getInt("Trigger")-future));
        p.putInt("ElapsedDays",(int)(span/24000));
    }

    static void observe(CompoundTag r,CompoundTag p,int people,int stock,long now) {
        boolean known=p.contains("Seen");
        long dt=now-p.getLong("Seen");
        boolean resumed=known && (p.getBoolean("Offline") || dt<0 || dt>1200);
        double rate=p.getDouble("Rate");
        if (known && !resumed && dt>0) {
            int used=Math.max(0,p.getInt("Stock")-stock);
            // Smooth net outflow over about a minute. No consumption is inferred
            // from an unobserved span or on the first sample after reactivation.
            rate=(1200*rate+used)/(1200+dt);
            if (rate<0.00001) rate=0;
            if (people>p.getInt("People")) {
                p.putInt("Newcomers",people-p.getInt("People"));
                p.putLong("Until",now+p.getInt("Lead"));
            } else if (people<p.getInt("People")) p.remove("Newcomers");
        }
        if (resumed) {
            p.putInt("Reconciled",p.getInt("Reconciled")+1);
            p.putInt("Correction",stock-(p.getBoolean("Offline")?p.getInt("Projection"):p.getInt("Stock")));
            p.remove("Newcomers");
        }
        if (now>=p.getLong("Until")) p.remove("Newcomers");
        if (resumed) {
            // An estimate may move the next inspection forward. Only a confirmed
            // physical shortage can increase dispatch priority.
            int shortage=Math.min(p.getInt("Backlog"),Math.max(0,p.getInt("Trigger")-stock));
            if (shortage>0) {
                p.putLong("FirstResponse",now+Math.min(1200,p.getInt("ElapsedDays")*100L));
                r.putLong("After",now);
            } else p.remove("FirstResponse");
        }
        p.remove("Outlook");
        p.remove("Backlog");
        p.remove("ElapsedDays");
        p.remove("Offline");
        p.remove("NextProjection");
        p.remove("Pending");
        p.remove("Age");
        p.putDouble("Rate",rate);
        p.putInt("Stock",stock);
        p.putLong("Seen",now);
        p.putInt("People",people);
        int predicted=people+p.getInt("Newcomers");
        int spend=(int)Math.min(4096,Math.ceil(rate*p.getInt("Lead")));
        p.putInt("Use",spend);
        int threshold=Math.max(r.getInt("Threshold"),Math.max(r.getInt("Min"),r.getInt("Keep")));
        int target=r.getBoolean("Cycle") || r.contains("Receipt")?r.getInt("Target"):4096;
        int trigger=Math.min(target,Math.max(threshold,Math.min(4096,predicted*p.getInt("Per")+spend)));
        if (r.contains("Population")) {
            // Stage material only. Site approval still requires a real census.
            boolean soon=people>0 && predicted+p.getInt("Per")>=r.getInt("Population");
            trigger=soon?r.getInt("Target")-r.getInt("Placed"):0;
        }
        p.putInt("Trigger",trigger);
        boolean urgent=stock<trigger;
        if (urgent && (!p.getBoolean("Urgent") || resumed)) r.putLong("After",now);
        p.putBoolean("Urgent",urgent);
        if (!urgent || now>=p.getLong("FirstResponse")) p.remove("FirstResponse");
    }

    static boolean paused(CompoundTag r) {
        if (!r.contains(KEY)) return false;
        var p=r.getCompound(KEY);
        return !p.contains("Seen") || p.getBoolean("Offline");
    }

    static int trigger(CompoundTag r,int normal) {
        return !r.contains(KEY) || paused(r)?normal:Math.max(normal,r.getCompound(KEY).getInt("Trigger"));
    }

    static int priority(CompoundTag r) {
        if (!r.contains(KEY) || paused(r)) return 0;
        var p=r.getCompound(KEY);
        int goal=p.getInt("Trigger");
        return goal<=0?0:Math.max(0,goal-p.getInt("Stock"))*180/goal+(p.contains("FirstResponse")?120:0);
    }

    static boolean staging(CompoundTag r) {
        return r.contains("Population") && !r.contains("Center") && trigger(r,0)>0;
    }

    // No carrier is reserved for a depot with no exportable stock and no
    // machine. Let exactly one authorized upstream rule prepare that item.
    static CompoundTag upstream(Band band,CompoundTag source,ItemStack item) {
        CompoundTag best=null;
        for (var raw:band.workOrder.getCompound("Office").getList("Rules",10)) {
            var r=(CompoundTag)raw;
            if (!r.contains(KEY) || paused(r) || r.getBoolean("Done") || !band.canManage(r.getUUID("Issuer"))
                    || !(r.getBoolean("Cycle") || r.contains("Blueprint"))
                    || !source.getCompound("Depot").equals(r.getCompound("Depot"))
                    || !CrewOrder.same(item,NeoCivilCompat.item(r.getCompound("Sample")))
                    || r.contains("Seam") && r.getList("Seam",10).isEmpty()
                    || r.getBoolean("Cycle") && r.getCompound(KEY).getInt("Stock")>=r.getInt("Target")) continue;
            if (best==null || r.getInt("Rank")>best.getInt("Rank")) best=r;
        }
        return best;
    }

    static void request(CompoundTag r,int count,long now) {
        if (r.getLong("AskedUntil")>now) return;
        r.putLong("After",now);
        r.putLong("AskedUntil",now+400);
        r.getCompound(KEY).putInt("Export",count);
    }

    static int expansion(CompoundTag r,long now) {
        int normal=trigger(r,r.getInt("Threshold"));
        return !paused(r) && r.getLong("AskedUntil")>now?Math.max(normal,r.getCompound(KEY).getInt("Export")):normal;
    }

    private static String report(CompoundTag office) {
        StringBuilder out=new StringBuilder("基地发展 · 人口含已登记互助居民");
        int i=0,enabled=0;
        for (var raw:office.getList("Rules",10)) {
            i++;
            var r=(CompoundTag)raw;
            if (!r.contains(KEY)) continue;
            enabled++;
            var p=r.getCompound(KEY);
            out.append("\n").append(i).append(" ").append(r.getCompound("Depot").getString("World"))
                    .append(" ").append(r.getString("Mode")).append(" ")
                    .append(NeoCivilCompat.item(r.getCompound("Sample")).getHoverName().getString());
            if (r.getBoolean("Done")) { out.append(" 已完成"); continue; }
            if (!p.contains("Seen")) { out.append(" 等待首次实查"); continue; }
            out.append(" 人口 ").append(p.getInt("People")).append(" 新增 ").append(p.getInt("Newcomers"))
                    .append(" 实存 ").append(p.getInt("Stock")).append(" 预耗 ").append(p.getInt("Use"))
                    .append("/").append(p.getInt("Lead")/20).append("秒 备货线 ").append(p.getInt("Trigger"));
            if (p.getBoolean("Offline")) out.append(" 离线估存 ").append(p.getInt("Projection"))
                    .append(" 待核缺口 ").append(p.getInt("Pending"))
                    .append(" 长期推算 ").append(p.getInt("ElapsedDays")).append(" 天，待核积压 ").append(p.getInt("Backlog"));
            else if (staging(r)) out.append(" 提前筹备，等待人员到岗");
            else if (p.getInt("Reconciled")>0) out.append(" 已重新清点 ").append(p.getInt("Reconciled")).append(" 次");
        }
        return enabled>0?out.toString():HELP;
    }
}
