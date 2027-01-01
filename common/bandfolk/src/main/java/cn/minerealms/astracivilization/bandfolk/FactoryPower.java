package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.blockentity.CableBlockEntity;
import com.gregtechceu.gtceu.common.blockentity.FluidPipeBlockEntity;
import com.gregtechceu.gtceu.common.machine.electric.TransformerMachine;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

/** A one-survey, read-only snapshot. Never a permit to energise a line or
 * deliver fuel. Follow real faces, not the global pipe net (which can cross
 * unloaded chunks). Limit both expanded nodes and calls into land protection. */
final class FactoryPower implements FactoryEvidence.Grid {
    private final ServerLevel level;
    private final MetaMachine machine;
    private final UUID owner;
    private final Predicate<BlockPos> allowed;
    private final Map<BlockPos,FactoryEvidence.Generator> generators=new LinkedHashMap<>();
    @Override public String world() {return level.dimension().location().toString();}
    @Override public BlockPos consumer() {return machine.getPos();}
    @Override public Map<BlockPos,FactoryEvidence.Generator> generators() {return Collections.unmodifiableMap(generators);}

    private final List<Feed> feeds=new ArrayList<>();
    private final Set<BlockPos> visited=new HashSet<>();
    private boolean checked,partial;
    private int probes=96,segments=28,pipes=12;
    private long recent;
    private String blocked="";
    private final Map<String,String> stops=new LinkedHashMap<>();
    private final Set<String> cleared=new LinkedHashSet<>();

    @Override public Map<String,String> stops() {return stops;}
    @Override public Set<String> cleared() {return cleared;}
    @Override public boolean onlyStop(String id) {
        return checked && !partial && recent==0 && feeds.isEmpty() && stops.size()==1 && stops.containsKey(id);
    }

    private void obstruction(String id,String description,boolean failed) {
        if (failed) stops.putIfAbsent(id,description);
        else cleared.add(id);
    }

    private record Feed(BlockPos source,long voltage,boolean live,String detail) {}
    private long ceiling=Long.MAX_VALUE;
    private final Map<BlockPos,Long> ratings=new LinkedHashMap<>();
    private boolean transformed;
    // A supply is only an upper bound. Deduplicate physical outputs, including
    // sources seen on two hatches. Never sum both sides of a transformer.
    Map<BlockPos,Long> sources() {
        if (!checked) read();
        if (partial || !stops.isEmpty() || feeds.isEmpty() || ratings.size()>8) return Map.of();
        if (transformed) {
            var one=supply();
            if (one==null || !ratings.containsKey(one.source())) return Map.of();
            return Map.of(one.source(),Math.min(one.ceiling(),ratings.get(one.source())));
        }
        return Map.copyOf(ratings);
    }
    record Supply(BlockPos source,long ceiling) {}

    Supply supply() {
        if (!checked) read();
        if (partial || !stops.isEmpty() || feeds.size()!=1 || ceiling<=0 || ceiling==Long.MAX_VALUE) return null;
        return new Supply(feeds.get(0).source,ceiling);
    }

    boolean retested(String id) {
        return checked && !partial && cleared.contains(id) && !stops.containsKey(id);
    }
    int outcome(String cause) {
        if (!checked || partial) return FactoryExperiment.UNKNOWN;
        if (cause.startsWith("Source/")) {
            if (feeds.size()!=1 || !stops.isEmpty()) return FactoryExperiment.UNKNOWN;
            var at=feeds.get(0).source;
            if (!cause.equals("Source/"+at.asLong())) return FactoryExperiment.UNKNOWN;
            var g=generators.get(at);
            if (g==null) return FactoryExperiment.UNKNOWN;
            if (!g.working() && !g.buffered()) return !g.enabled() || g.empty()
                    ?FactoryExperiment.DOWN:FactoryExperiment.UNKNOWN;
        } else {
            if (stops.containsKey(cause)) return FactoryExperiment.DOWN;
            if (!retested(cause)) return FactoryExperiment.UNKNOWN;
        }
        return receiving()?FactoryExperiment.POWERED:FactoryExperiment.CLEAR;
    }

    boolean receiving() {return checked && recent>0;}
    @Override public int effort() {return Math.max(1,96-probes);}
    // Voltage/current limits apply only to the contiguous cable span. Keep
    // the final consumer's voltage distinct from the transformer's input.
    private record Span(BlockPos at,long limit,long amps,long loss,long output,int wires,int stages,String path) {
        String label() {
            return path+(wires==0?"":wires+" 段电缆"+(loss>0?"（额定线损 "+loss+" V）":"")+" → ");
        }
    }

    FactoryPower(ServerLevel level,MetaMachine machine,UUID owner,Predicate<BlockPos> allowed) {
        this.level=level;
        this.machine=machine;
        this.owner=owner;
        this.allowed=allowed;
    }

    private boolean visible(BlockPos at) {
        if (--probes>=0 && level.hasChunkAt(at) && allowed.test(at)) {
            var neighbor=MetaMachine.getMachine(level,at);
            if (neighbor==null || neighbor.getOwnerUUID()==null || neighbor.getOwnerUUID().equals(owner)) return true;
        }
        partial=true;
        return false;
    }

    private void read() {
        checked=true;
        var start=machine.getPos();
        if (!visible(start) || MetaMachine.getMachine(level,start)!=machine) {partial=true;return;}
        var queue=new ArrayDeque<Span>();
        visited.add(start);
        if (machine instanceof SimpleTieredMachine mill) {
            recent=mill.energyContainer.getInputPerSec();
            queue.add(new Span(start,mill.energyContainer.getInputVoltage(),Long.MAX_VALUE,0,0,0,0,""));
        } else if (machine instanceof WorkableElectricMultiblockMachine multi && multi.isFormed()
                && multi.getEnergyContainer()!=null && multi.getParts().size()<=32) {
            for (var part:multi.getParts()) {
                if (!(part instanceof EnergyHatchPartMachine hatch)) continue;
                var at=hatch.getPos();
                if (!visible(at) || MetaMachine.getMachine(level,at)!=hatch || !part.hasController(start)
                        || part.getControllers().size()!=1 || part.getControllers().first()!=multi
                        || queue.size()>=4 || !visited.add(at)) {partial=true;return;}
                var energy=hatch.energyContainer;
                if (energy.getInputVoltage()<=0) continue;
                recent=Math.max(recent,energy.getInputPerSec());
                queue.add(new Span(at,energy.getInputVoltage(),Long.MAX_VALUE,0,0,0,0,"能源仓 "+at.toShortString()+" → "));
            }
            if (queue.isEmpty()) {partial=true;return;}
        } else {partial=true;return;}
        while (!queue.isEmpty() && segments-->0 && probes>0) {
            var span=queue.removeFirst();
            var current=level.getBlockEntity(span.at);
            var consumer=current instanceof CableBlockEntity?null:MetaMachine.getMachine(level,span.at);
            for (var side:Direction.values()) {
                if (current instanceof CableBlockEntity wire) {
                    if (!wire.isConnected(side)) continue;
                    if (wire.getCoverContainer().hasCover(side)) {partial=true;continue;}
                    obstruction("Cable/"+span.at.asLong()+"/"+side.getName(),
                            "电缆封闭 "+span.at.toShortString()+" "+side.getName(),wire.isBlocked(side));
                    if (wire.isBlocked(side)) continue;
                } else {
                    if (consumer==null || consumer.getCoverContainer().hasCover(side)) {partial=true;continue;}
                    var input=GTCapabilityHelper.getEnergyContainer(level,span.at,side);
                    if (input==null || !input.inputsEnergy(side)) continue;
                }
                var at=span.at.relative(side);
                if (visited.contains(at) || !visible(at)) continue;
                var back=side.getOpposite();
                if (level.getBlockEntity(at) instanceof CableBlockEntity wire) {
                    if (wire.getCoverContainer().hasCover(back)) {partial=true;continue;}
                    boolean closed=!wire.isConnected(back) || wire.isBlocked(back);
                    obstruction("Cable/"+at.asLong()+"/"+back.getName(),
                            "电缆接口未通 "+at.toShortString()+" "+back.getName()+"，复查接线与输入面",closed);
                    if (closed) continue;
                    visited.add(at);
                    queue.add(new Span(at,Math.min(span.limit,wire.getMaxVoltage()),
                            Math.min(span.amps,wire.getMaxAmperage()),span.loss+Math.max(0,wire.getNodeData().getLossPerBlock()),
                            span.output,span.wires+1,span.stages,span.path));
                    continue;
                }
                var source=MetaMachine.getMachine(level,at);
                if (source==null) continue;
                if (source.getCoverContainer().hasCover(back)) {partial=true;continue;}
                String name=span.label()+(source instanceof TransformerMachine?"变压器 ":
                        source instanceof SimpleGeneratorMachine?"发电机 ":"供电端 ")+at.toShortString();
                if (source instanceof TransformerMachine transformer) {
                    obstruction("Transformer/"+at.asLong(),"变压器 "+at.toShortString()+" 已停用",!transformer.isWorkingEnabled());
                    if (!transformer.isWorkingEnabled()) continue;
                }
                var out=GTCapabilityHelper.getEnergyContainer(level,at,back);
                if (out==null || !out.outputsEnergy(back) || out.getOutputVoltage()<=0 || out.getOutputAmperage()<=0) {
                    if (source instanceof SimpleGeneratorMachine || source instanceof TransformerMachine)
                        obstruction("Face/"+at.asLong()+"/"+back.getName(),name+" 输出面未对接，核对朝向与档位",true);
                    continue;
                }
                cleared.add("Face/"+at.asLong()+"/"+back.getName());
                long volts=out.getOutputVoltage();
                if (volts>span.limit || out.getOutputAmperage()>span.amps) {
                    obstruction("Rating/"+at.asLong()+"/"+span.at.asLong(),
                            name+" 输出 "+volts+" V / "+out.getOutputAmperage()+" A 超过输入或线路额定值，勿强送电",true);
                    continue;
                }
                if (volts<=span.loss) {
                    obstruction("Loss/"+at.asLong()+"/"+span.at.asLong(),name+" 额定线损已达输出电压",true);
                    continue;
                }
                long rating=volts>Long.MAX_VALUE/out.getOutputAmperage()?Long.MAX_VALUE:volts*out.getOutputAmperage();
                ceiling=Math.min(ceiling,rating);
                cleared.add("Rating/"+at.asLong()+"/"+span.at.asLong());
                cleared.add("Loss/"+at.asLong()+"/"+span.at.asLong());
                long end=span.output==0?volts:span.output;
                if (source instanceof TransformerMachine transformer) {
                    transformed=true;
                    String path=name+"（"+transformer.energyContainer.getInputVoltage()+" → "+volts+" V）";
                    if (out.getEnergyStored()>0) feeds.add(new Feed(at,end,true,path+" 有储能，复查出线负载"));
                    if (span.stages>=3) {partial=true;continue;}
                    visited.add(at);
                    queue.add(new Span(at,transformer.energyContainer.getInputVoltage(),Long.MAX_VALUE,
                            0,end,0,span.stages+1,path+" → "));
                    if (blocked.isEmpty()) blocked=path+"，未核实进线电源";
                    continue;
                }
                boolean charged=out.getEnergyStored()>0;
                String detail=name+(charged?" 有储能，复查输出与负载":" 储能为零");
                if (source instanceof SimpleGeneratorMachine generator) {
                    var logic=generator.getRecipeLogic();
                    var valves=new LinkedHashMap<String,Boolean>();
                    boolean busy=logic.isWorking() || logic.getProgress()>0;
                    if (!logic.isWorkingEnabled()) detail+="，发电开关关闭";
                    if (!charged) {
                        if (logic.isWorking()) detail+="，正在发电，复查负载";
                        else if (busy) detail+="，已有燃料批次，复查停等原因";
                        else detail+="，"+fuel(generator,valves);
                    }
                    if (generator.importFluids.getTanks()>0)
                        generators.putIfAbsent(at,new FactoryEvidence.Generator(generator.importFluids.isEmpty(),
                                logic.isWorkingEnabled(),busy,charged,valves,stock->FactoryAdvice.fuelStock(level,generator,stock)));
                    charged|=logic.isWorking();
                }
                // A disabled or empty generator with no buffer has no power
                // to offer this tick. Keep the physical source in the set.
                long offered=source instanceof SimpleGeneratorMachine && !charged?0:rating;
                ratings.merge(at,offered,Math::max);
                feeds.add(new Feed(at,end,charged,detail));
            }
        }
        if (!queue.isEmpty()) partial=true;
    }

    private record Pipe(BlockPos at,Direction inlet) {}

    // Only an idle, empty fuel tank warrants a second walk. A sealed valve
    // proves a local obstruction, never the absence of fuel beyond it.
    private String fuel(SimpleGeneratorMachine generator,Map<String,Boolean> valves) {
        if (generator.importFluids.getTanks()==0) return "未核实燃料仓";
        if (!generator.importFluids.isEmpty()) return "燃料仓有液体，核对燃料配方和用量";
        var queue=new ArrayDeque<Pipe>();
        var seen=new HashSet<BlockPos>();
        var start=generator.getPos();
        queue.add(new Pipe(start,null));
        seen.add(start);
        String finding="";
        while (!queue.isEmpty() && pipes-->0 && probes>0) {
            var node=queue.removeFirst();
            var tile=level.getBlockEntity(node.at);
            for (var side:Direction.values()) {
                var at=node.at.relative(side);
                if (seen.contains(at)) continue;
                if (tile instanceof FluidPipeBlockEntity pipe) {
                    if (!pipe.isConnected(side)) continue;
                    if (pipe.getCoverContainer().hasCover(side)) {partial=true;continue;}
                    valves.put(node.at.toShortString()+" "+side.getName(),pipe.isBlocked(side));
                    if (pipe.isBlocked(side)) {finding="流体管封闭 "+node.at.toShortString();continue;}
                }
                if (!visible(at) || !(level.getBlockEntity(at) instanceof FluidPipeBlockEntity next)) continue;
                var back=side.getOpposite();
                if (!next.isConnected(back)) continue;
                if (next.getCoverContainer().hasCover(back)) {partial=true;continue;}
                var inlet=node.inlet==null?side:node.inlet;
                if (node.inlet==null && generator.getCoverContainer().hasCover(inlet)) {partial=true;continue;}
                var port=GTCapabilityHelper.getFluidHandler(level,start,inlet);
                if (port==null || port.getTanks()==0) {finding="发电机该面无进液口";continue;}
                valves.put(at.toShortString()+" "+back.getName(),next.isBlocked(back));
                if (next.isBlocked(back)) {finding="流体管封闭 "+at.toShortString();continue;}
                for (var fluid:next.getContainedFluids()) {
                    if (fluid==null || fluid.isEmpty()) continue;
                    if (finding.isEmpty()) finding="上游管 "+at.toShortString()+" 有液体，"+FactoryAdvice.probeFuel(port,fluid);
                    break;
                }
                seen.add(at);
                queue.add(new Pipe(at,inlet));
            }
        }
        if (!queue.isEmpty()) partial=true;
        return "燃料仓空，"+(!finding.isEmpty()?finding:seen.size()>1?"已查管段无流体，核对供液与泵":"未见接通的供液管，核对燃料配送");
    }

    // Reuse the bounded walk. Even one unverified branch, charged
    // transformer or recent packet defeats a single-source attribution.
    @Override public boolean onlyIdleSource(BlockPos source,long required) {
        if (!checked || partial || recent>0 || feeds.isEmpty() || !stops.isEmpty()) return false;
        for (var feed:feeds) {
            if (feed.live || feed.voltage<required || !source.equals(feed.source)) return false;
        }
        return true;
    }

    @Override public String apply(long required) {
        if (!checked) read();
        if (partial && visited.isEmpty()) return "用电端未核实，复查授权、区块和设备";
        String prefix=(partial?"部分线路未核实（区块、授权、覆盖板或巡查上限），":"")
                +(recent>0?"上秒入电 "+recent+" EU，":"");
        Feed best=null,other=null;
        int rank=0;
        for (var feed:feeds) {
            int score=(feed.voltage>=required?2:0)+(feed.live?2:1);
            if (score>rank) {other=best;best=feed;rank=score;}
            else if (other==null) other=feed;
        }
        String obstruction=String.join("；",stops.values().stream().limit(3).toList());
        if (!obstruction.isEmpty()) blocked=obstruction;
        if (best==null && partial && blocked.isEmpty()) return prefix+"可查邻面未确认电源";
        if (best==null) return prefix+(!blocked.isEmpty()?blocked:visited.size()>1?
                "已查电缆未见接通的供电端，复查上游":"邻面未见格雷供电端，复查接线与输入面");
        return prefix+best.detail+(best.voltage<required?"，输出 "+best.voltage+" V 低于配方 "+required+" V":"")
                +(other!=null?"。另一路 "+other.detail:"")+(obstruction.isEmpty()?"":"。另查 "+obstruction);
    }
}
