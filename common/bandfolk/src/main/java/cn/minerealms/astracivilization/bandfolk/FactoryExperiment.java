package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

/** Order-local predictions about a physical cut. A comparison requires all
 * endpoints to be observable in the SAME inspection. A caller must verify
 * permissions again on every read. Store no cached machine or item handle. */
final class FactoryExperiment {
    private FactoryExperiment() {}
    private static final String KEY="Predictions";
    private static final int LIMIT=4;
    static final int UNKNOWN=-1, DOWN=0, CLEAR=1, POWERED=2;

    static void suspect(CompoundTag trace,String world,String cause,Set<BlockPos> consumers,long now) {
        if (consumers.size()<2 || cause.isBlank() || world.isBlank()) return;
        long[] points=consumers.stream().limit(4).mapToLong(BlockPos::asLong).sorted().toArray();
        var rows=trace.getList(KEY,10);
        for (int i=rows.size()-1;i>=0;i--) {
            var old=rows.getCompound(i);
            if (!world.equals(old.getString("Level"))) continue;
            if (!fresh(old,world,now)) {rows.remove(i);continue;}
            if (!cause.equals(old.getString("Cause"))) continue;
            if (Arrays.equals(points,old.getLongArray("Ends")) && old.getInt("Cleared")==0) {
                old.putLong("Seen",now);
                return;
            }
            rows.remove(i);
        }
        var r=new CompoundTag();
        r.putString("Cause",cause);
        r.putString("Level",world);
        r.putLongArray("Ends",points);
        r.putLong("Seen",now);
        while (rows.size()>=LIMIT) rows.remove(0);
        rows.add(r);
        trace.put(KEY,rows);
    }

    private static boolean fresh(CompoundTag row,String world,long now) {
        long age=now-row.getLong("Seen");
        return age>=0 && age<=600 && world.equals(row.getString("Level"));
    }

    private static int bit(CompoundTag row,long at) {
        var e=row.getLongArray("Ends");
        if (e.length<2 || e.length>4) return 0;
        for (int i=0;i<e.length;i++) if (e[i]==at) return 1<<i;
        return 0;
    }

    // Select whole groups before enumerating machines. A partially loaded or
    // inaccessible group must yield its turn too. Never combine different ticks.
    static Set<Long> survey(CompoundTag trace,String world,long now) {
        var rows=trace.getList(KEY,10);
        var pending=new ArrayList<CompoundTag>(LIMIT);
        for (int i=rows.size()-1;i>=0;i--) {
            var r=rows.getCompound(i);
            if (!world.equals(r.getString("Level"))) continue;
            if (!fresh(r,world,now)) {rows.remove(i);continue;}
            var ends=r.getLongArray("Ends");
            if (r.contains("Verified") || ends.length<2 || ends.length>4) continue;
            if (!r.contains("Turn") || now-r.getLong("Turn")>=20 || now<r.getLong("Turn")) pending.add(r);
        }
        pending.sort(Comparator.comparingLong((CompoundTag r)->r.contains("Turn")?r.getLong("Turn"):-1)
                .thenComparingInt(r->r.getInt("Powered")==0?1:0));
        var selected=new LinkedHashSet<Long>();
        for (var r:pending) {
            long[] ends=r.getLongArray("Ends");
            int count=selected.size();
            for (long p:ends) if (!selected.contains(p)) count++;
            if (count>LIMIT) continue;
            for (long p:ends) selected.add(p);
            r.putLong("Turn",now);
            // Cut stale observations even if every endpoint was just unloaded.
            begin(r,now);
        }
        return selected;
    }

    private static void begin(CompoundTag r,long now) {
        if (r.contains("Read") && r.getLong("Read")==now) return;
        int all=(1<<r.getLongArray("Ends").length)-1;
        int live=r.getInt("Powered");
        boolean separated=r.getInt("Cleared")==all && live!=0 && live!=all;
        if (separated && r.getLong("Read")<now && now-r.getLong("Read")<=160) {
            r.putInt("PriorSplit",all^live);
        } else r.remove("PriorSplit");
        r.putLong("Read",now);
        r.putInt("Cleared",0);
        r.putInt("Powered",0);
        r.putInt("Down",0);
    }

    static boolean needs(CompoundTag trace,String world,long at,long now) {
        var rows=trace.getList(KEY,10);
        for (int i=rows.size()-1;i>=0;i--) {
            var r=rows.getCompound(i);
            if (!world.equals(r.getString("Level"))) continue;
            if (!fresh(r,world,now)) {rows.remove(i);continue;}
            if (r.contains("Verified") || bit(r,at)==0) continue;
            if (!r.contains("Read") || r.getLong("Read")==now || now-r.getLong("Read")>=20) return true;
        }
        return false;
    }

    static void check(CompoundTag trace,String world,long at,long now,java.util.function.ToIntFunction<String> probe) {
        for (var raw:trace.getList(KEY,10)) {
            var r=(CompoundTag)raw;
            int b=bit(r,at);
            if (b==0 || !fresh(r,world,now) || r.contains("Verified")) continue;
            if (r.contains("Turn") && r.getLong("Turn")!=now) continue;
            begin(r,now);
            int state=probe.applyAsInt(r.getString("Cause"));
            // A re-read supersedes an earlier sample, including an unknown state.
            for (String name:List.of("Down","Cleared","Powered")) r.putInt(name,r.getInt(name)&~b);
            if (state==UNKNOWN) continue;
            if (state==DOWN) r.putInt("Down",r.getInt("Down")|b);
            if (state>=CLEAR) r.putInt("Cleared",r.getInt("Cleared")|b);
            if (state==POWERED) r.putInt("Powered",r.getInt("Powered")|b);
            int all=(1<<r.getLongArray("Ends").length)-1;
            if (r.getInt("Powered")==all) r.putLong("Verified",now);
        }
    }

    static int attention(CompoundTag trace,long at,long now) {
        int priority=0;
        for (var raw:trace.getList(KEY,10)) {
            var r=(CompoundTag)raw;
            int b=bit(r,at);
            long age=now-r.getLong("Seen");
            if (b==0 || age<0 || age>600 || r.contains("Verified")) continue;
            // The two ends no longer agree. Probe the end without input
            // first, before proposing another switch repair.
            if ((r.getInt("Powered")&b)==0 && r.getInt("Powered")!=0 && (r.getInt("Cleared")&b)!=0)
                priority=Math.max(priority,(r.getInt("PriorSplit")&b)!=0?4:3);
            if ((r.getInt("Powered")&b)==0) priority=Math.max(priority,1);
        }
        return priority;
    }

    static String describe(CompoundTag trace) {
        var text=new StringJoiner("；");
        for (var raw:trace.getList(KEY,10)) {
            var r=(CompoundTag)raw;
            int total=r.getLongArray("Ends").length;
            int clear=Integer.bitCount(r.getInt("Cleared")),live=Integer.bitCount(r.getInt("Powered"));
            String type=r.getString("Cause").startsWith("Source/")?"共用发电端":"共用线路";
            String next=r.contains("Verified")?"各端均见入电，待同票出料":
                    clear<total?(r.getInt("Down")!=0?"阻断仍在":"仍有未核实支路"):
                    live==0?"上游已恢复但各端未见入电，查负载和电压":
                    (r.getInt("PriorSplit") & ~r.getInt("Powered"))!=0?"连续两轮同一支路无入电，优先查该支路电压、线损与负载":
                    "仅修上游不足以解释差异，先查未入电支路，再核对本机";
            text.add(type+"解除 "+clear+"/"+total+"，入电 "+live+"/"+total+"，"+next);
        }
        return text.toString();
    }
}
