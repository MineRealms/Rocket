package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

/** Internal bids in planning units. Cargo and flight costs stay with the actual freight ledger. */
final class FreightTerms {
    static final String USAGE="合同 报价 供给编号 单价 单件运费 路程秒数，合同 签订 需求编号 每批件数 成本预算 天数，合同 查询/暂停/恢复/延期 编号 [天数]";
    static String configure(BandData.Band team,UUID player,String[] words,long now) {
        if (words.length<3 || !team.canManage(player)) return USAGE;
        var rows=team.workOrder.getCompound("Office").getList("Rules",10);
        for (int i=2;i<words.length;i++) if (!words[i].matches("[0-9]{1,7}")) return USAGE;
        int n=Integer.parseInt(words[2])-1;
        if (n<0 || n>=rows.size()) return "请用 基地 状态 核对规则编号";
        var r=rows.getCompound(n);
        if (!r.hasUUID("Port") || !allowed(team,r) || !allowed(team,r.getCompound("Depot"))) return "港口或授权失效";
        var c=r.getCompound("Terms");
        if (words.length==6) {
            int x=Integer.parseInt(words[3]),y=Integer.parseInt(words[4]),z=Integer.parseInt(words[5]);
            if (x<1 || z<1) return USAGE;
            if (words[1].equals("报价") && "供给".equals(r.getString("Mode")) && x+y<=10000 && z<=86400) {
                var bid=new CompoundTag();
                bid.putUUID("Issuer",player);
                bid.putInt("Unit",x+y);
                bid.putInt("Freight",y);
                bid.putInt("Seconds",z);
                r.put("Quote",bid);
                return "已报价，每件到岸 "+(x+y)+"，含运费 "+y+"，预计 "+z+" 秒";
            }
            if (!"签订".equals(words[1]) || !"需求".equals(r.getString("Mode")) || x>128 || y==0 || z>365) return USAGE;
            if (r.getCompound("Receipt").hasUUID("Sender") || c.hasUUID("Sender")) return "前次货运尚未结清，请在结清后签订";
            c.putUUID("Issuer",player);
            c.putInt("Batch",x);
            c.putLong("Limit",c.getLong("Spent")+y);
            c.putLong("Expires",now+z*24000L);
            c.remove("Paused");
            r.put("Terms",c);
        } else if (words[1].equals("查询") && r.contains("Quote")) {
            var q=r.getCompound("Quote");
            return "每件到岸 "+q.getInt("Unit")+"，预计 "+q.getInt("Seconds")+" 秒，履约 "+r.getLong("Fulfilled")+" 件";
        } else if (!r.contains("Terms")) return "此需求尚未签约";
        else if ("延期".equals(words[1]) && words.length==4) {
            int days=Integer.parseInt(words[3]);
            if (days<1 || days>365) return USAGE;
            c.putLong("Expires",Math.max(now,c.getLong("Expires"))+24000L*days);
        } else if (words.length==3 && ("暂停".equals(words[1]) || "恢复".equals(words[1]))) {
            c.putBoolean("Paused",words[1].equals("暂停"));
        } else if (words.length!=3 || !"查询".equals(words[1])) return USAGE;
        return describe(c,now)+" "+r.getString("Note");
    }

    static String describe(CompoundTag c,long now) {
        return "合同"+(c.getBoolean("Paused")?"暂停":now>=c.getLong("Expires")?"到期":"有效")+"，每批上限 "+c.getInt("Batch")
                +"，本批待签 "+c.getInt("Pending")+"，已签 "+c.getLong("Accepted")+"，计划成本 "+c.getLong("Spent")
                +"/"+c.getLong("Limit")+"（不扣绿宝石），剩余 "+Math.max(0,c.getLong("Expires")-now)/20+" 秒";
    }

    static boolean allowed(BandData.Band team,CompoundTag point) {
        return point.hasUUID("Issuer") && team.canManage(point.getUUID("Issuer"));
    }

    static boolean frozen(BandData.Band team,CompoundTag r,long now) {
        var c=r.getCompound("Terms");
        return c.getBoolean("Paused") || r.contains("Terms") && (now>=c.getLong("Expires")
                || !allowed(team,c) || c.getLong("Spent")>=c.getLong("Limit"))
                || r.contains("Pact") && (!allowed(team,r.getCompound("Pact"))
                || r.getCompound("Pact").getLong("Expires")<=now);
    }

    static int size(CompoundTag r,CompoundTag s,int requested) {
        if (!r.contains("Terms")) return requested;
        var c=r.getCompound("Terms");
        int unit=s.getCompound("Quote").getInt("Unit");
        if (unit<=0) return 0;
        long affordable=(c.getLong("Limit")-c.getLong("Spent"))/unit;
        return (int)Math.max(0,Math.min(Math.min(requested,c.getInt("Batch")),affordable));
    }

    static int adjust(CompoundTag r,CompoundTag s,int inventory) {
        if (!r.contains("Terms")) return 0;
        var q=s.getCompound("Quote");
        int seconds=Math.max(q.getInt("Seconds"),s.getInt("LastSeconds"));
        double rate=r.getCompound("Development").getDouble("Rate");
        boolean priority=inventory<=rate*seconds*20;
        return Math.min(100,s.getInt("Timely")*10)-Math.min(300,s.getInt("Late")*50)
                -Math.min(1200,seconds/(priority?1:10))-q.getInt("Unit")*(priority?2:12);
    }

    static void start(CompoundTag r,CompoundTag s,CompoundTag picked,int batch,long now) {
        if (!r.contains("Terms")) return;
        var c=r.getCompound("Terms");
        c.putUUID("Sender",s.getUUID("Port"));
        c.putInt("Price",s.getCompound("Quote").getInt("Unit"));
        c.putInt("ETA",s.getCompound("Quote").getInt("Seconds"));
        c.putLong("Since",now);
        c.putLong("Cursor",picked.getLong("Signed"));
        c.putInt("Pending",batch);
    }

    static void settle(CompoundTag r,CompoundTag s,long signed,long now) {
        var c=r.getCompound("Terms");
        if (s==null || !c.hasUUID("Sender") || !c.getUUID("Sender").equals(s.getUUID("Port"))) return;
        if (signed<=c.getLong("Cursor")) return;
        int accepted=(int)Math.min(c.getInt("Pending"),signed-c.getLong("Cursor"));
        if (accepted<=0) return;
        c.putInt("Pending",c.getInt("Pending")-accepted);
        c.putLong("Cursor",signed);
        c.putLong("Spent",c.getLong("Spent")+(long)accepted*c.getInt("Price"));
        c.putLong("Accepted",c.getLong("Accepted")+accepted);
        s.putLong("Fulfilled",s.getLong("Fulfilled")+accepted);
        int elapsed=(int)Math.min(Integer.MAX_VALUE,Math.max(0,now-c.getLong("Since"))/20);
        s.putInt("LastSeconds",elapsed);
        if (c.getInt("Pending")==0) {
            String k=elapsed<=c.getInt("ETA")?"Timely":"Late";
            s.putInt(k,Math.min(1000,s.getInt(k)+1));
        }
    }

    static void detachReceipt(CompoundTag r,CompoundTag state) {
        long n=Math.min(Math.max(0,state.getInt("Available")),Math.max(0,state.getLong("Signed")-r.getLong("Stored")));
        if (n>0) r.putInt("DockBalance",(int)n);
        else r.remove("DockBalance");
    }

    static int remaining(CompoundTag r,CompoundTag live) {
        if (!r.hasUUID("Port") || !live.hasUUID("Port") || !r.getUUID("Port").equals(live.getUUID("Port"))
                || live.getBoolean("Sending") || live.getBoolean("Occupied") || live.getBoolean("Busy")
                || live.getLong("Signed")!=r.getLong("Signed")) return 0;
        return Math.max(0,Math.min(live.getInt("Available"),r.getInt("DockBalance")));
    }

    static void finish(CompoundTag r) {
        var c=r.getCompound("Terms");
        c.remove("Sender");
        c.remove("Pending");
        r.remove("Requote");
    }
}
