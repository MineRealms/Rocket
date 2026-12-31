package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import com.gregtechceu.gtceu.common.blockentity.CableBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.Direction;
import java.util.*;

/** Trace only live, accessible connections. An invisible upstream segment is never reported as an empty generator. */
final class PowerInquiry {
    static void inspect(CrewOrder w, BlockPos at, long stored, long need) {
        if (stored<0 || !w.level.hasChunkAt(at)) return;
        recheck(w.job,at,stored);
        if (stored>=need) return;
        if (w.job.getLong("TraceAgain")>w.now && w.job.getLong("TraceAt")==at.asLong()) return;
        w.job.putLong("TraceAgain",w.now+100);
        w.job.putLong("TraceAt",at.asLong());
        String prefix="设备 "+at.toShortString()+" 储能 "+stored+"/"+need+" EU → ";
        var reason=prefix+trace(w,at);
        w.job.putString("Reason",reason);
        w.job.putString("TraceReason",reason);
        w.job.putLong("TraceNeed",need);
    }

    // An external refill need not go through Watch's own generator hand-off.
    static void recheck(net.minecraft.nbt.CompoundTag job,BlockPos pos,long stored) {
        if (!job.contains("TraceAt") || job.getLong("TraceAt")!=pos.asLong()
                || job.getLong("TraceNeed")<=0 || stored<job.getLong("TraceNeed")) return;
        if (job.contains("TraceReason") && job.getString("TraceReason").equals(job.getString("Reason")))
            job.putString("Reason","设备 "+pos.toShortString()+" 储能已回升至 "+stored+" EU，达到本次加工用电门槛");
        job.remove("TraceAt");
        job.remove("TraceAgain");
        job.remove("TraceReason");
        job.remove("TraceNeed");
    }

    static String trace(CrewOrder w,BlockPos start) {
        if (w.level.hasChunkAt(start) && CrewSpace.mayUse(w.level,start,w.band.commander)
                && MetaMachine.getMachine(w.level,start) instanceof SimpleTieredMachine machine)
            return new FactoryPower(w.level,machine,w.band.commander,at->at.closerToCenterThan(w.hand.position(),48)
                    && CrewSpace.mayUse(w.level,at,w.band.commander)).apply(0);
        return survey(w.level,w.band.commander,start).report();
    }

    /** A single bounded reading for all registered sources at this machine.
     * It must not be retained between dispatches or used as a fuel permit. */
    record Survey(Set<BlockPos> dry,Set<BlockPos> unsafe,boolean live,String report) {}
    private record Segment(BlockPos at,long voltage,long amps) {}

    static Survey survey(ServerLevel level,UUID owner,BlockPos start) {
        if (!level.hasChunkAt(start) || !CrewSpace.mayUse(level,start,owner) || !FactoryGT.allowed(level,start,owner))
            return new Survey(Set.of(),Set.of(),false,"用电端未加载或授权失效");
        var queue=new ArrayDeque<Segment>();
        var seen=new HashSet<BlockPos>();
        var dry=new HashSet<BlockPos>();
        var unsafe=new HashSet<BlockPos>();
        queue.add(new Segment(start,Long.MAX_VALUE,Long.MAX_VALUE));
        seen.add(start);
        boolean unknown=false;
        int cables=0;
        String empty=null;
        while (!queue.isEmpty() && cables<24) {
            var segment=queue.removeFirst();
            var here=segment.at();
            var tile=level.getBlockEntity(here);
            if (tile instanceof CableBlockEntity) cables++;
            for (var dir:Direction.values()) {
                if (tile instanceof CableBlockEntity cable) {
                    if (!cable.isConnected(dir) || cable.isBlocked(dir)) continue;
                    if (cable.getCoverContainer().hasCover(dir)) {unknown=true;continue;}
                }
                long voltage=segment.voltage();
                if (here.equals(start)) {
                    if (MetaMachine.getMachine(level,start).getCoverContainer().hasCover(dir)) {unknown=true;continue;}
                    var input=GTCapabilityHelper.getEnergyContainer(level,start,dir);
                    if (input==null || !input.inputsEnergy(dir)) continue;
                    voltage=input.getInputVoltage();
                }
                var at=here.relative(dir);
                if (seen.contains(at)) continue;
                if (!level.hasChunkAt(at) || !CrewSpace.mayUse(level,at,owner)) { unknown=true;continue; }
                var back=dir.getOpposite();
                if (level.getBlockEntity(at) instanceof CableBlockEntity next) {
                    if (!next.isConnected(back) || next.isBlocked(back)) continue;
                    if (next.getCoverContainer().hasCover(back)) {unknown=true;continue;}
                    if (seen.add(at)) {
                        var rating=next.getNodeData();
                        queue.addLast(new Segment(at,Math.min(voltage,rating.getVoltage()),
                                Math.min(segment.amps(),rating.getAmperage())));
                    }
                    continue;
                }
                if (!level.getBlockState(at).hasBlockEntity()) continue;
                var machine=MetaMachine.getMachine(level,at);
                if (machine==null) continue;
                if (!FactoryGT.allowed(level,at,owner) || machine.getCoverContainer().hasCover(back)) {unknown=true;continue;}
                var source=GTCapabilityHelper.getEnergyContainer(level,at,back);
                if (source==null || !source.outputsEnergy(back) || source.getOutputVoltage()<=0) continue;
                if (source.getEnergyStored()>0 || MetaMachine.getMachine(level,at) instanceof SimpleGeneratorMachine active
                        && active.getRecipeLogic().isWorking())
                    return new Survey(Set.of(),Set.of(),true,"上游 "+at.toShortString()+" 有储能或正在发电，检查输出档位、线损和负载");
                // A matching fuel and connector are insufficient if energising this
                // path could overload a wire or the consumer. Never rewire either.
                if (source.getOutputVoltage()>voltage || source.getOutputAmperage()>segment.amps()) {
                    unsafe.add(at);
                    continue;
                }
                if (source.getEnergyStored()==0) dry.add(at);
                empty="输出端 "+at.toShortString()+" 储能为零，请检查上游供能或燃料";
            }
        }
        if (unknown || !queue.isEmpty()) return new Survey(Set.of(),unsafe,false,"供电链未查全，检查区块、授权和覆盖板，保留原单");
        String report=!unsafe.isEmpty() ? "供电路径超过电压或线缆额定值，请核对档位"
                :empty!=null ? empty
                :cables>0?"已连通 "+cables+" 段线缆，未找到可确认的供电端，检查接线和输出面"
                :"未找到接通的格雷电源或线缆，检查输入面";
        return new Survey(dry,unsafe,false,report);
    }
}
