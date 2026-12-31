package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.common.blockentity.FluidPipeBlockEntity;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import java.util.*;

/** Independent, read-only observations. A cleared contact never certifies production. */
final class PlantDiagnosis {
    private PlantDiagnosis() {}
    private static final int PAGE=4, MAX_PIPES=24;
    private record PipeCheck(int count,List<String> sealed,boolean incomplete) {
        String describe() {
            if (sealed.isEmpty() && count==0) return "";
            return "\n"+(sealed.isEmpty()?"已查 "+count+" 节管道，未验证流量":String.join("，",sealed)+"，请人工核对阀门")
                    +(incomplete?"（只查到部分管段）":"");
        }
    }

    // Traverse pipe faces, not arbitrary nearby machinery. No force loading.
    private static PipeCheck pipes(CrewOrder w,IndustryPort p) {
        var todo=new ArrayDeque<BlockPos>();
        var seen=new HashSet<BlockPos>();
        var closed=new ArrayList<String>();
        var docks=new LinkedHashSet<>(p.sources.keySet());
        docks.addAll(p.drains.keySet());
        boolean incomplete=false;
        for (var at:docks) {
            if (todo.size()>=72) { incomplete=true;break; }
            for (var d:Direction.values()) {
                var pos=at.relative(d);
                if (!w.level.hasChunkAt(pos)) { incomplete=true;continue; }
                if (w.level.getBlockEntity(pos) instanceof FluidPipeBlockEntity node
                        && (node.isConnected(d.getOpposite()) || node.isBlocked(d.getOpposite()))) todo.add(pos);
            }
        }
        while (!todo.isEmpty() && seen.size()<MAX_PIPES) {
            var at=todo.removeFirst();
            if (!seen.add(at)) continue;
            if (!w.level.hasChunkAt(at) || !CrewSpace.mayUse(w.level,at,w.band.commander)) {
                incomplete=true;
                continue;
            }
            if (!(w.level.getBlockEntity(at) instanceof FluidPipeBlockEntity pipe)) continue;
            for (var d:Direction.values()) {
                if (pipe.isBlocked(d)) {
                    if (closed.size()<4) closed.add("流体管封闭 "+at.toShortString()+" 面 "+d);
                    else incomplete=true;
                    continue;
                }
                var next=at.relative(d);
                if (!pipe.isConnected(d) || seen.contains(next)) continue;
                if (!w.level.hasChunkAt(next)) { incomplete=true;continue; }
                if (w.level.getBlockEntity(next) instanceof FluidPipeBlockEntity peer
                        && (peer.isConnected(d.getOpposite()) || peer.isBlocked(d.getOpposite()))) todo.add(next);
            }
        }
        return new PipeCheck(seen.size(),closed,incomplete || !todo.isEmpty());
    }

    static String pipeStatus(CrewOrder w,IndustryPort p) { return pipes(w,p).describe(); }

    // Recheck immediately before arming the ticket. A valve can close while the
    // courier is fetching material. Keep the bag sealed until the route is clear.
    static boolean maySubmit(CrewOrder w,IndustryPort p) {
        var test=w.job.getCompound("Trial");
        if (!MethodTrial.setupUnchanged(w,p,test,null)) {
            observe(w,"Setup","试车配方、机器朝向或输入设置已变 "+p.at.toShortString());
            w.pause("请恢复试车配方和登记时的机台设置，未投料");
            return false;
        }
        observe(w,"Setup","");
        if (!test.getBoolean("TracePipes")) return true;
        var trace=pipes(w,p);
        String issue=!trace.sealed.isEmpty()?String.join("，",trace.sealed)+"，仅玩家可调整":
                trace.incomplete || trace.count==0?"管线未查全，请加载并接通已登记设备的流体管":"";
        observe(w,"Pipe",issue);
        if (issue.isEmpty()) return true;
        w.pause(issue+"，已领原料留在货袋");
        return false;
    }

    private static String electric(CrewOrder w,IndustryPort p,long need) {
        if (p.energy>=need) return "";
        var from=p.at;
        if (p.machine instanceof WorkableElectricMultiblockMachine multi && multi.isFormed()) {
            for (var part:multi.getParts()) if (part instanceof EnergyHatchPartMachine hatch && part.hasController(p.at)
                    && w.level.hasChunkAt(hatch.getPos()) && CrewSpace.mayUse(w.level,hatch.getPos(),w.band.commander)
                    && FactoryGT.allowed(w.level,hatch.getPos(),w.band.commander)
                    && MetaMachine.getMachine(w.level,hatch.getPos())==hatch) { from=hatch.getPos();break; }
        }
        return "电源不足 "+from.toShortString()+" "+p.energy+"/"+need+" EU，"+PowerInquiry.trace(w,from);
    }

    static String page(CrewOrder w,int page) {
        var machines=FactoryFleet.machines(w.book);
        if (page<1 || (page-1)*PAGE>=machines.size()) return "请先登记设备，联检 全厂 页号 每页最多四台";
        var out=new StringJoiner("\n");
        out.add("工厂联检 "+page+"/"+((machines.size()+PAGE-1)/PAGE)+"，库存与交货另验");
        for (int i=PAGE*(page-1);i<Math.min(page*PAGE,machines.size());i++) {
            String key=machines.get(i);
            var p=IndustryPort.open(w,key);
            if (p==null) { out.add(key+" 未加载、未授权或不支持");continue; }
            var findings=machine(w,p,null);
            var receipt=CycleReceipt.read(p);
            if (!receipt.isEmpty()) findings.put("Ticket",receipt.getBoolean("Done")?"已完工，待核账":"有在机批次");
            out.add(key+" "+p.at.toShortString()+" "+p.voltage+" V "+p.energy+" EU "
                    +(findings.isEmpty()?"未见停机证据":String.join("，",findings.values()))+pipeStatus(w,p));
        }
        return out.toString();
    }

    private static Map<String,String> machine(CrewOrder w,IndustryPort p,WetDesignGT.Sheet sheet) {
        var found=new LinkedHashMap<String,String>();
        if (!p.error.isEmpty()) {
            found.put("Ports",p.error);
            if (p.voltage<=0) return found;
        }
        long need=sheet==null?1:sheet.recipe().getInputEUt().getTotalEU();
        if (p.energy<need) found.put("Power",electric(w,p,need));
        if (!p.machine.getRecipeLogic().isWorkingEnabled()) found.put("Switch","手动停机，等待玩家恢复");
        if (p.outputOccupied()) found.put("Output","输出槽或总线已有实物 "+p.outputs.keySet());
        if (sheet!=null && !sheet.drains().isEmpty() && p.fluidOutput()>0)
            found.put("Liquid","流体输出未清空 "+p.drains.keySet());
        if (sheet!=null) {
            String other=CommissionGT.blocker(p,sheet);
            if (!other.isEmpty() && found.values().stream().noneMatch(msg->msg.startsWith(other))
                    && !(other.startsWith("请腾空物品输出") && found.containsKey("Output"))
                    && !(other.startsWith("设备已关闭") && found.containsKey("Switch")))
                found.put("Gate",other);
        }
        return found;
    }

    static String conditions(CrewOrder w,IndustryPort p,WetDesignGT.Sheet sheet) {
        return String.join("，",machine(w,p,sheet).values());
    }

    // Called before surveying raw materials, at most once on a successful plan.
    // Only the courier physically opening the authorized side store establishes its free capacity.
    static boolean ready(CrewOrder w,CompoundTag state) {
        var test=w.job.getCompound("Trial");
        if (test.isEmpty() || state.getBoolean("Inspected")) return true;
        var p=IndustryPort.open(w,test.getString("Key"));
        if (p==null || !test.getString("World").equals(w.level.dimension().location().toString())
                || !test.getString("Ports").equals(p.fingerprint())) {
            observe(w,"Ports","登记设备、权限或区块待复核");
            w.pause("联检暂缓，请检查原机、仓口、电路与授权");
            return false;
        }
        WetDesignGT.Sheet sheet;
        try { sheet=WetDesignGT.describe(WetDesignGT.byId(w.level,test.getString("Recipe"))); }
        catch (IllegalArgumentException bad) { w.pause(bad.getMessage());return false; }
        var list=machine(w,p,sheet);
        if (!MethodTrial.setupUnchanged(w,p,test,sheet)) list.put("Setup","试车配方、机器朝向或输入设置已变 "+p.at.toShortString());
        for (String k:List.of("Power","Switch","Output","Liquid","Ports","Gate","Setup")) observe(w,k,list.getOrDefault(k,""));
        if (test.getBoolean("TracePipes") || !list.isEmpty()) {
            var trace=pipes(w,p);
            String seal=String.join("，",trace.sealed);
            if (test.getBoolean("TracePipes")) {
                if (!seal.isEmpty()) list.put("Pipe",seal+"，仅玩家可调整");
                else if (trace.incomplete || trace.count==0) list.put("Pipe","管线未查全，请加载并接通已登记设备的流体管");
                observe(w,"Pipe",list.getOrDefault("Pipe",""));
            } else if (!seal.isEmpty()) test.putString("PipeHint",seal+"，请人工确认，独立容器试车不依赖此管线");
        }
        var sides=sheet.products().stream().filter(it->w.job.contains("Tank") || !CrewOrder.same(it,w.product)).toList();
        if (!sides.isEmpty()) {
            if (!ProductionChain.permitted(w,"成品仓")) {
                observe(w,"Buffer","成品仓缺少当前授权");w.pause("请核实成品仓授权");return false;
            }
            var box=w.box("成品仓");
            if (box==null) return false;
            if (!CommissionGT.fits(box,sides)) list.put("Buffer","副产物缓冲不足，清理成品仓 "+w.site("成品仓").toShortString());
            observe(w,"Buffer",list.getOrDefault("Buffer",""));
        }
        if (!list.isEmpty()) {
            String text="试车 "+p.at.toShortString()+" "+String.join("，",list.values());
            w.job.putString("Reason",text);
            w.pause(text+"，未领料，复查后继续");
            return false;
        }
        state.putBoolean("Inspected",true);
        if (!checks(w.job).isEmpty()) w.job.putString("Reason","停机条件已排除，须等格雷完工及入库回执");
        return true;
    }

    static boolean sideRoom(CrewOrder w,CompoundTag lot) {
        if (!w.book.contains("成品仓") || lot.getBoolean("RoomChecked") || !lot.contains("Recipe")) return true;
        if (!lot.contains("SidePreview")) {
            var products=new net.minecraft.nbt.ListTag();
            try {
                var sheet=WetDesignGT.describe(WetDesignGT.byId(w.level,lot.getString("Recipe")));
                var goal=NeoCivilCompat.item(lot.getCompound("Goal"));
                for (var item:sheet.products()) if (!CrewOrder.same(item,goal) && !CrewOrder.same(item,w.product))
                    products.add(item.save(NeoCivilCompat.REGISTRIES));
            } catch (IllegalArgumentException unknown) {
                // A custom recipe outside the wet-design catalog keeps its existing route.
            }
            lot.put("SidePreview",products);
        }
        var products=lot.getList("SidePreview",10);
        if (!products.isEmpty()) {
            if (!ProductionChain.permitted(w,"成品仓")) { w.pause("成品仓授权已变更，请核对");return false; }
            var box=w.box("成品仓");
            if (box==null) return false;
            if (!CommissionGT.fits(box,products.stream().map(n->NeoCivilCompat.item((CompoundTag)n)).toList())) {
                String msg="副产物缓冲不足，清理成品仓 "+w.site("成品仓").toShortString();
                observe(w,"Buffer",msg);
                w.pause(msg+"，本批未投料");
                return false;
            }
            observe(w,"Buffer","");
        }
        lot.putBoolean("RoomChecked",true);
        return true;
    }

    /** FactoryScenario keeps its own list under "PlantChecks". Orders saved before the split hold this record there. */
    static CompoundTag checks(CompoundTag job) {
        return job.getCompound(job.contains("Stoppages")?"Stoppages":"PlantChecks");
    }

    static void observe(CrewOrder w,String key,String reason) {
        var checks=checks(w.job);
        var row=checks.getCompound(key);
        if (reason.isEmpty()) {
            if (!row.contains("Open")) return;
            row.putLong("Cleared",w.now);
            row.putLong("Wait",row.getLong("Wait")+Math.max(0,w.now-row.getLong("Open")));
            row.remove("Open");
        } else {
            if (!row.contains("Open")) {
                row.putLong("Open",w.now);
                if (!row.contains("First")) row.putLong("First",w.now);
                row.putInt("Incidents",row.getInt("Incidents")+1);
            }
            row.putString("Reason",reason);
        }
        row.putLong("Seen",w.now);
        checks.put(key,row);
        w.job.put("Stoppages",checks);
    }

    static String summary(CompoundTag job) {
        var checks=checks(job);
        var text=new StringJoiner("\n");
        for (var key:new TreeSet<>(checks.getAllKeys())) {
            var row=checks.getCompound(key);
            text.add((row.contains("Open")?"待确认":"已复核")+" "+row.getString("Reason")
                    +"，累计 "+row.getInt("Incidents")+" 次，已排查 "+row.getLong("Wait")+" 刻");
        }
        var hint=job.getCompound("Trial").getString("PipeHint");
        if (!hint.isEmpty()) text.add("此前发现 "+hint);
        return text.toString();
    }
}
