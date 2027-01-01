package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/** One read-only inspection. A negative observation must be explicit. Losing
 * sight of a valve, switching recipes or timing out never clears an alarm. */
final class FactoryEvidence {
    interface Grid extends java.util.function.LongFunction<String> {
        BlockPos consumer();
        default String world() {return "";}
        default int effort() {return 1;}
        Map<BlockPos,Generator> generators();
        boolean onlyIdleSource(BlockPos source,long required);
        Map<String,String> stops();
        Set<String> cleared();
        boolean onlyStop(String id);
    }
    record Generator(boolean empty,boolean enabled,boolean working,boolean buffered,
                     Map<String,Boolean> valves,java.util.function.Function<List<FactoryTrace.Stock>,String> fuel) {}

    private String dimension="";
    private final Map<String,String> faults=new LinkedHashMap<>();
    private final Map<BlockPos,BlockPos> consumers=new LinkedHashMap<>();
    private final Set<String> measured=new HashSet<>();
    private final Map<String,Set<BlockPos>> cuts=new LinkedHashMap<>();
    private final Map<String,Set<BlockPos>> blocked=new LinkedHashMap<>();
    private final Set<BlockPos> shared=new LinkedHashSet<>();
    private final Map<BlockPos,Set<BlockPos>> isolated=new LinkedHashMap<>();
    private final Map<String,Set<BlockPos>> fuelStops=new LinkedHashMap<>();

    void condition(String id,String label,boolean failed) {
        if (!measured.contains(id) && (measured.size()>=192 || failed && faults.size()>=48)) return;
        measured.add(id);
        if (failed) faults.putIfAbsent(id,label);
    }

    void read(Grid grid,long required,List<FactoryTrace.Stock> stock) {
        dimension=grid.world();
        for (var id:grid.cleared()) condition(id,"",false);
        grid.stops().forEach((id,label)->{
            condition(id,label,true);
            blocked.computeIfAbsent(id,k->new LinkedHashSet<>()).add(grid.consumer());
            if (grid.onlyStop(id)) cuts.computeIfAbsent(id,k->new LinkedHashSet<>()).add(grid.consumer());
        });
        for (var e:grid.generators().entrySet()) {
            var pos=e.getKey();
            var generator=e.getValue();
            if (!generator.working && !generator.buffered && (generator.empty || !generator.enabled)
                    && grid.onlyIdleSource(pos,required))
                isolated.computeIfAbsent(pos,p->new LinkedHashSet<>()).add(grid.consumer());
            if (generator.empty && generator.enabled && !generator.working && !generator.buffered
                    && grid.onlyIdleSource(pos,required)) {
                generator.valves.forEach((face,closed)->{
                    if (closed) fuelStops.computeIfAbsent(face,k->new LinkedHashSet<>()).add(pos);
                });
            }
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
            generator.valves.forEach((face,blocked)->condition("Valve/"+face,"供液管封闭 "+face,blocked));
        }
    }

    void save(CompoundTag trace,long now) {
        var parts=new StringJoiner("；");
        trace.remove("Cascade");
        trace.remove("CommonStop");
        for (var entry:blocked.entrySet()) {
            var id=entry.getKey();
            if (entry.getValue().size()<2 || !faults.containsKey(id)) continue;
            var affected=cuts.get(id);
            if (affected==null || affected.size()<2) {
                parts.add("两处线路均见 "+faults.get(id)+"，另有馈线或未核实分支");
                continue;
            }
            var root=new CompoundTag();
            var it=affected.iterator();
            root.putLong("A",it.next().asLong());
            root.putLong("B",it.next().asLong());
            root.putString("Stop",id);
            root.putLong("When",now);
            trace.put("CommonStop",root);
            trace.put("Retest",root.copy());
            FactoryExperiment.suspect(trace,dimension,id,affected,now);
            parts.add("共因候选 "+faults.get(id)+" → "+affected.size()+" 处启动储能不足，复查修复后各端入电");
        }
        for (var entry:fuelStops.entrySet()) {
            if (entry.getValue().size()<2) continue;
            parts.add("供液管封闭 "+entry.getKey()+"，"+entry.getValue().size()
                    +" 台空仓发电机均受此处阻断，复查旁路、管内余液和供给");
        }
        for (var pos:shared) {
            String source="两处用电端接入同一发电机 "+pos.toShortString();
            var affected=isolated.get(pos);
            if (affected==null || affected.size()<2) {
                parts.add(source+"，仅接线相同，缺电共因尚未证实");
                continue;
            }
            // Two independently traced physical consumers, no other
            // observed feed and a concrete fault upstream. A blocked
            // valve alone cannot prove this generator must depend on it.
            var root=new CompoundTag();
            root.putLong("Source",pos.asLong());
            root.putLong("When",now);
            var it=affected.iterator();
            root.putLong("A",it.next().asLong());
            root.putLong("B",it.next().asLong());
            boolean closed=faults.containsKey("Generator/"+pos.asLong());
            root.putBoolean("Closed",closed);
            root.putBoolean("Empty",faults.containsKey("Tank/"+pos.asLong()));
            trace.put("Cascade",root);
            FactoryExperiment.suspect(trace,dimension,"Source/"+pos.asLong(),affected,now);
            boolean empty=root.getBoolean("Empty");
            String reason=closed?"发电开关关闭"+(empty?"且燃料仓空":""):"燃料仓空";
            parts.add(source+"。共因候选 "+reason+" → 发电端无储能 → 两处启动储能不足。"
                    +"先复查发电与两端入电，各机开关和物料另验");
        }
        var previous=trace.getCompound("ObservedFaults");
        var last=trace.getCompound("FaultSeen");
        var seen=new CompoundTag();
        var current=new CompoundTag();
        var clear=new StringJoiner("、");
        var untested=new ArrayList<String>();
        for (var id:previous.getAllKeys()) {
            long age=now-(last.contains(id)?last.getLong(id):trace.getLong("Measured"));
            if (age<0 || age>=1200 || faults.containsKey(id)) continue;
            if (!measured.contains(id)) untested.add(id);
            else if (clear.length()<220) clear.add(previous.getString(id));
        }
        if (clear.length()>0) parts.add("本次逐项复测已排除 "+clear+"，未据此确认完工");
        var remain=new StringJoiner("、");
        for (var fault:faults.entrySet()) {
            if (current.size()>=16) break;
            String label=fault.getValue();
            current.putString(fault.getKey(),label.substring(0,Math.min(112,label.length())));
            seen.putLong(fault.getKey(),now);
            if (remain.length()<320) remain.add(label);
        }
        if (remain.length()>0) parts.add("仍需处理 "+remain);
        if (faults.size()>1) parts.add("只解除一项仍有 "+(faults.size()-1)+" 项待查");
        // A hidden branch remains unresolved. Never display old locations,
        // fuel sources or stock labels while the observer has no access.
        for (var id:untested) {
            if (current.size()>=16) break;
            current.putString(id,previous.getString(id));
            seen.putLong(id,last.contains(id)?last.getLong(id):trace.getLong("Measured"));
        }
        if (!untested.isEmpty()) parts.add("另有 "+untested.size()+" 项未复测，保留待查");
        trace.put("FaultSeen",seen);
        trace.put("ObservedFaults",current);
        String details=parts.toString();
        trace.putString("Findings",details.substring(0,Math.min(640,details.length())));
    }
}
