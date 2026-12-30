package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/** One read-only inspection. A negative observation must be explicit. Losing
 * sight of a valve, switching recipes or timing out never clears an alarm. */
final class FactoryEvidence {
    interface Grid extends java.util.function.LongFunction<String> {
        BlockPos consumer();
        Map<BlockPos,Generator> generators();
    }
    record Generator(boolean empty,boolean enabled,boolean working,boolean buffered,
                     Map<String,Boolean> valves,java.util.function.Function<List<FactoryTrace.Stock>,String> fuel) {}

    private final Map<String,String> faults=new LinkedHashMap<>();
    private final Map<BlockPos,BlockPos> consumers=new LinkedHashMap<>();
    private final Set<String> measured=new HashSet<>();
    private final Set<BlockPos> shared=new LinkedHashSet<>();

    void condition(String id,String label,boolean failed) {
        if (measured.size()>=64) return;
        measured.add(id);
        if (failed) faults.putIfAbsent(id,label);
    }

    void read(Grid grid,List<FactoryTrace.Stock> stock) {
        for (var e:grid.generators().entrySet()) {
            var pos=e.getKey();
            var generator=e.getValue();
            var previous=consumers.putIfAbsent(pos,grid.consumer());
            if (previous!=null) {
                if (!grid.consumer().equals(previous)) shared.add(pos);
                continue;
            }
            var name="发电机 "+pos.toShortString();
            condition("Generator/"+pos.asLong(),name+" 开关关闭",!generator.enabled);
            if (generator.working || generator.buffered) continue;
            String available=stock==null?"，燃料库存待核实":
                    generator.empty && consumers.size()<=2?generator.fuel.apply(stock):"";
            condition("Tank/"+pos.asLong(),name+" 燃料仓空"+available,generator.empty);
            generator.valves.forEach((face,blocked)->condition("Valve/"+pos.asLong()+"/"+face,"供液管封闭 "+face,blocked));
        }
    }

    void save(CompoundTag trace,long now) {
        var parts=new StringJoiner("；");
        for (var pos:shared) parts.add("已沿两处用电端查到同一发电机 "+pos.toShortString()+"，是否为唯一故障仍待核实");
        var previous=trace.getCompound("ObservedFaults");
        long age=now-trace.getLong("Measured");
        if (trace.contains("Measured") && age>=0 && age<1200) {
            var clear=new StringJoiner("、");
            for (var id:previous.getAllKeys()) {
                if (measured.contains(id) && !faults.containsKey(id)) clear.add(previous.getString(id));
            }
            if (clear.length()>0) parts.add("本次逐项复测已排除 "+clear+"，未据此确认完工");
        }
        var current=new CompoundTag();
        var remain=new StringJoiner("、");
        for (var fault:faults.entrySet()) {
            if (current.size()>=16) break;
            String label=fault.getValue();
            current.putString(fault.getKey(),label.substring(0,Math.min(112,label.length())));
            if (remain.length()<320) remain.add(label);
        }
        if (remain.length()>0) parts.add("仍需处理 "+remain);
        if (faults.size()>1) parts.add("只解除一项仍有 "+(faults.size()-1)+" 项待查");
        trace.put("ObservedFaults",current);
        String details=parts.toString();
        trace.putString("Findings",details.substring(0,Math.min(640,details.length())));
    }
}
