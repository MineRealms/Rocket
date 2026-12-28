package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;

/**
 * One bounded observation window per order. The meter, accepted charge and recipe
 * progress are different evidence. Neither an energy receipt nor a running
 * generator proves that the destination can finish this job.
 */
final class PowerProof {
    private PowerProof() {}
    private static final String KEY="PowerProof";
    private static final int HORIZON=40;
    private static final int NO_GAIN=5;
    private static final int RETRY=40;

    static long target(CompoundTag job) {
        long stop=job.getCompound("Industrial").getCompound("Lot").getLong("StopEU");
        return stop>0?stop:Math.max(1024,job.getLong("MinEU")*2);
    }

    private static boolean same(CompoundTag sample,ServerLevel level,BlockPos at) {
        return sample.contains("At") && sample.getLong("At")==at.asLong()
                && level.dimension().location().toString().equals(sample.getString("World"));
    }

    // Called once per regular decision, not on the four intervening packet ticks.
    static void observe(ServerLevel level,CompoundTag job,BlockPos at,long stored,long now) {
        var p=job.getCompound(KEY);
        long target=target(job);
        if (!(MetaMachine.getMachine(level,at) instanceof SimpleTieredMachine machine)) return;
        var logic=machine.getRecipeLogic();
        int progress=logic.getProgress();
        long dt=now-p.getLong("Tick");
        if (!same(p,level,at) || p.getLong("Target")!=target || dt<0 || dt>10) {
            p=new CompoundTag();
            p.putLong("At",at.asLong());
            p.putString("World",level.dimension().location().toString());
            p.putLong("Target",target);
            job.put(KEY,p);
            dt=0;
        } else if (dt==0) return;
        if (dt>0) {
            long accepted=p.getLong("Accepted");
            long gain=stored-p.getLong("Store");
            boolean working=logic.isWorking() || progress>p.getInt("Progress");
            p.remove("WatchGrid");
            if (accepted>0) {
                long unmet=Math.max(0,accepted-gain);
                // This is a net rate. It cannot identify a thief, a hidden load,
                // or a fault behind an inaccessible cable.
                p.putLong("Load",Math.min(unmet/dt,Long.MAX_VALUE/4));
                int stalled=working || gain>0?0:p.getInt("Stalled")+(int)dt;
                p.putInt("Stalled",stalled);
                p.putString("Reading","近 "+dt+" 刻送入 "+accepted+" EU，净增 "+gain+" EU，"
                        +(working?"有加工活动":"未见加工推进"));
                if (stalled>=NO_GAIN) {
                    int attempts=Math.min(6,p.getInt("Backoffs")+1);
                    int cooldown=RETRY<<(attempts-1);
                    p.putInt("Backoffs",attempts);
                    p.putLong("SkipCell",now+cooldown);
                    p.putInt("Stalled",0);
                    p.putInt("Changes",Math.min(9999,p.getInt("Changes")+1));
                    p.putString("Correction","连续 "+stalled+" 刻补电后储能未增且未见加工，暂缓电池 "+cooldown+" 刻，核查供电线路、负载及燃料");
                    // A failed earlier fuel search is stale evidence now.
                    if (!job.contains("FuelCheck")) job.remove("FuelProbe");
                }
            } else {
                p.putInt("Stalled",0);
                p.remove("Load");
                long wait=gain>0?eta(target-stored,gain,dt):Long.MAX_VALUE;
                if (wait<=HORIZON && stored<target) {
                    p.putBoolean("WatchGrid",true);
                    p.putInt("ETA",(int)wait);
                    p.putString("Reading","未用随身电池，近 "+dt+" 刻储能回升 "+gain+" EU，按当前速度约 "+wait+" 刻到线");
                } else if (p.contains("ETA") && stored<target) {
                    p.remove("ETA");
                    p.putString("Correction","回电低于预期，重查可用电池、燃料及线路");
                    p.putInt("Changes",Math.min(9999,p.getInt("Changes")+1));
                    if (!job.contains("FuelCheck")) job.remove("FuelProbe");
                }
            }
            if (gain>0 || working) {
                p.remove("SkipCell");
                p.remove("Backoffs");
            }
        }
        if (stored>=target) {
            p.putString("Reading","实测储能 "+stored+" EU，达到 "+target+" EU 调度线，产出由原单另验");
            p.remove("WatchGrid");
            p.remove("SkipCell");
            p.remove("ETA");
        }
        p.putLong("Tick",now);
        p.putLong("Store",stored);
        p.putInt("Progress",progress);
        p.remove("Accepted");
    }

    static void charged(CompoundTag job,ServerLevel level,BlockPos at,long eu) {
        var p=job.getCompound(KEY);
        if (eu>0 && same(p,level,at)) p.putLong("Accepted",p.getLong("Accepted")+eu);
    }

    static boolean waitForGrid(CompoundTag job) {
        var p=job.getCompound(KEY);
        if (!p.getBoolean("WatchGrid")) return false;
        // A positive meter reading after we delivered fuel is evidence for
        // the previous dispatch, not a new plan. Preserve its actual feeder.
        if (!job.contains("FuelBefore"))
            job.putString("PowerPlan","储能正回升，先观察一个调度周期，暂不消耗备电或燃料");
        return true;
    }

    static boolean pauseCell(CompoundTag job,long now) {
        return job.getCompound(KEY).getLong("SkipCell")>now;
    }

    private static long eta(long missing,long net,long dt) {
        return missing<=0?0:net<=0?Long.MAX_VALUE:(long)Math.ceil((double)missing*dt/net);
    }

    // Charge in the kit and the actual voltage accepted at this face cap the
    // forecast. A partly discharged battery cannot promise more than it holds.
    static int ticks(CompoundTag job,long deficit,long packet,long charge) {
        long load=job.getCompound(KEY).getLong("Load");
        long time=eta(deficit,packet-load,1);
        if (time>HORIZON || time<=0 || deficit>charge || load>(charge-deficit)/time) return -1;
        return (int)time;
    }

    // A cell which can barely finish the run remains a valid fallback, but
    // should not outrank a nearby, confirmed fuel route merely by being closer.
    static double reserveCost(CompoundTag job,int ticks,long packet,long charge,long missing) {
        if (ticks<=0) return Double.POSITIVE_INFINITY;
        long spare=charge-missing-job.getCompound(KEY).getLong("Load")*ticks;
        return spare<packet*2?12:spare<packet*8?5:0;
    }

    static void forecast(CompoundTag job,PathfinderMob actor,int ticks,long packet,long missing,long charge) {
        var p=job.getCompound(KEY);
        if (p.isEmpty()) return;
        String name=actor.getName().getString();
        if (name.length()>48) name=name.substring(0,48);
        p.putString("Estimate",name+" 携带 "+charge+" EU，每刻最多补 "+packet+" EU，缺 "+missing+" EU，"
                +(ticks>0?"预计到位后 "+ticks+" 刻补足":"无法确认 40 刻内能补足")
                +(ticks>0 && reserveCost(job,ticks,packet,charge,missing)>0?"，余电偏少，比较可用燃料":""));
    }

    static String report(CompoundTag job) {
        var p=job.getCompound(KEY);
        if (p.isEmpty()) return "";
        var text=new java.util.StringJoiner("。");
        for (var key:java.util.List.of("Estimate","Correction","Reading"))
            if (p.contains(key)) text.add(p.getString(key));
        return text.length()==0?"":"供电核对 "+BlockPos.of(p.getLong("At")).toShortString()+" "+text;
    }
}
