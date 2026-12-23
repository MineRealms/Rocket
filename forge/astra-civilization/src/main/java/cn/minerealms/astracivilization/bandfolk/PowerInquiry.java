package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import com.gregtechceu.gtceu.common.blockentity.CableBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import java.util.*;

/** Trace only live, accessible connections. An invisible upstream segment is never reported as an empty generator. */
final class PowerInquiry {
    static void inspect(CrewOrder w, BlockPos at, long stored, long need) {
        if (stored<0 || stored>=need || !w.level.hasChunkAt(at)) return;
        if (w.job.getLong("TraceAgain")>w.now && w.job.getLong("TraceAt")==at.asLong()) return;
        w.job.putLong("TraceAgain",w.now+100);
        w.job.putLong("TraceAt",at.asLong());
        String prefix="设备 "+at.toShortString()+" 储能 "+stored+"/"+need+" EU → ";
        w.job.putString("Reason",prefix+trace(w,at));
    }

    static String trace(CrewOrder w,BlockPos start) {
        var queue=new ArrayDeque<BlockPos>();
        var seen=new HashSet<BlockPos>();
        queue.add(start);
        seen.add(start);
        boolean unknown=false;
        int cables=0;
        String empty=null;
        while (!queue.isEmpty() && cables<24) {
            var here=queue.removeFirst();
            var tile=w.level.getBlockEntity(here);
            if (tile instanceof CableBlockEntity) cables++;
            for (var dir:Direction.values()) {
                if (tile instanceof CableBlockEntity cable && !cable.isConnected(dir)) continue;
                if (here.equals(start)) {
                    var input=GTCapabilityHelper.getEnergyContainer(w.level,start,dir);
                    if (input==null || !input.inputsEnergy(dir)) continue;
                }
                var at=here.relative(dir);
                if (seen.contains(at)) continue;
                if (!w.level.hasChunkAt(at) || !CrewSpace.mayUse(w.level,at,w.band.commander)) { unknown=true;continue; }
                var back=dir.getOpposite();
                if (w.level.getBlockEntity(at) instanceof CableBlockEntity next) {
                    if (next.isConnected(back) && seen.add(at)) queue.addLast(at);
                    continue;
                }
                if (!w.level.getBlockState(at).hasBlockEntity()) continue;
                if (!FactoryGT.allowed(w.level,at,w.band.commander)) { unknown=true; continue; }
                var source=GTCapabilityHelper.getEnergyContainer(w.level,at,back);
                if (source==null || !source.outputsEnergy(back) || source.getOutputVoltage()<=0) continue;
                if (source.getEnergyStored()>0) return "上游 "+at.toShortString()+" 有储能，检查输出档位、线损和负载";
                empty="输出端 "+at.toShortString()+" 储能为零，请检查上游供能或燃料";
            }
        }
        if (empty!=null) return empty;
        if (unknown || !queue.isEmpty()) return "供电链未查全，检查区块和授权，保留原单";
        return cables>0?"已连通 "+cables+" 段线缆，未找到可确认的供电端，检查接线和输出面":
                "未找到接通的格雷电源或线缆，检查输入面";
    }
}
