package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.kind.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.*;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/** Single, explicitly authorized, pinned GT cycle. No direct or speculative stock counts as a receipt. */
final class CommissionGT {
    private static FluidStack fluid(net.minecraft.nbt.CompoundTag tag) {
        return FluidStack.parseOptional(NeoCivilCompat.REGISTRIES,tag);
    }
    private CommissionGT() {}
    private static final String USAGE="联检 机器 [配方ID] 或 联检 全厂 [页]。持样品 试车 机器 配方ID [流体] [回流] [核管]。查看 试车报告";

    static String command(ServerPlayer player,BandData.Band band,String[] args) {
        if (!band.canManage(player.getUUID()) || !player.isAlive() || player.isSpectator()) return "没有派工权限";
        var book=band.workOrder;
        if (args[0].equals("试车报告")) {
            for (var job:FactoryFleet.jobs(book.getCompound("Job")))
                if (job.getBoolean("Active") && job.contains("Trial")) return report(job);
            return book.contains("TrialReceipt")?book.getString("TrialReceipt"):"暂无完结的试车凭证";
        }
        boolean inspect=args[0].equals("联检");
        boolean factory=inspect && args.length>=2 && args[1].equals("全厂");
        if (args.length<(inspect?2:3) || args.length>(inspect?3:6) || !factory && !FactoryFleet.machine(args[1])) return USAGE;
        if (factory && args.length==3 && !args[2].matches("[1-8]")) return USAGE;
        var opts=new HashSet<>(Arrays.asList(args).subList(Math.min(3,args.length),args.length));
        if (!Set.of("流体","回流","核管").containsAll(opts)) return USAGE;
        var key=args[1];
        if (!factory && !book.contains(key)) return "未登记 "+key;
        var level=player.serverLevel();
        var hands=inspect?level.getEntitiesOfClass(HandEntity.class,player.getBoundingBox().inflate(32),
                h->h.isAlive() && band.commander.equals(h.commander()) && band.hands.containsKey(h.getUUID())):CrewOrders.nearby(player,band);
        var hand=hands.stream()
                .filter(h->!book.hasUUID("First") || book.getUUID("First").equals(h.getUUID()))
                .filter(h->inspect || !CrewOrder.assigned(level,h)).min(Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
        if (hand==null) return "请准备附近空闲、处于干活状态的受雇伙计，核对主办人";
        var w=new CrewOrder(level,hand,band);
        if (factory) return PlantDiagnosis.page(w,args.length==3?Integer.parseInt(args[2]):1);
        var port=IndustryPort.open(w,key);
        if (port==null) return key+" 未加载、未授权或不支持";
        var sheet=args.length>2?WetDesignGT.describe(WetDesignGT.byId(level,args[2])):null;
        if (inspect) return inspect(w,port,sheet);
        if (book.getCompound("Job").getBoolean("Active")) return "请先结束当前派工";
        if (book.contains("输入箱") || book.contains("输出箱")) return "试车需登记直连设备，请解绑外接物品箱";
        var sample=player.getMainHandItem().copyWithCount(1);
        String reply=start(w,player.getUUID(),port,sheet,sample,opts.contains("流体"),opts.contains("回流"));
        if (opts.contains("核管") && book.getCompound("Job").getBoolean("Active")) {
            book.getCompound("Job").getCompound("Trial").putBoolean("TracePipes",true);
            reply+="。投料前先核对流体管";
        }
        return reply;
    }

    static String inspect(CrewOrder w,IndustryPort p,WetDesignGT.Sheet sheet) {
        var parts=new StringJoiner("、");
        if (p.machine instanceof WorkableElectricMultiblockMachine m) {
            parts.add(m.isFormed()?"多方块已成型":"未成型");
            if (m.isFormed()) for (var part:m.getParts()) {
                if (!(part instanceof IMaintenanceMachine hatch)) continue;
                var pos=((MetaMachine)part).getPos();
                parts.add("维护仓 "+pos.toShortString()+" "+(!w.level.hasChunkAt(pos)
                        || !CrewSpace.mayUse(w.level,pos,w.band.commander) || !FactoryGT.allowed(w.level,pos,w.band.commander)
                        ?"未授权或未加载":hatch.hasMaintenanceProblems()?"需检修":hatch.isFullAuto()?"自动":"正常"));
            }
        } else parts.add("单方块");
        String why=PlantDiagnosis.conditions(w,p,sheet);
        return p.key+" "+p.at.toShortString()+" "+parts+" 物品进/出 "+p.inputs.keySet()+"/"+p.outputs.keySet()
                +" 流体进/出 "+p.sources.keySet()+"/"+p.drains.keySet()+" "+p.voltage+" V 储能 "+p.energy+"/"+p.capacity+" EU"
                +(sheet==null?"":"\n"+sheet.notes()+" 基础 "+sheet.recipe().getInputEUt().getTotalEU()+" EU/t")
                +PlantDiagnosis.pipeStatus(w,p)+"\n"+(why.isEmpty()?"设备预检通过。备料、仓容和实际配方仍需试车核实":why);
    }

    static String blocker(IndustryPort p,WetDesignGT.Sheet sheet) {
        String issue=p.blocked();
        if (!issue.isEmpty()) return issue;
        if (!CycleReceipt.read(p).isEmpty()) return "已有在机批次";
        if (p.machine instanceof WorkableElectricMultiblockMachine multi) for (var part:multi.getParts()) {
            if (!(part instanceof IMaintenanceMachine)) continue;
            var site=((MetaMachine)part).getPos();
            if (!part.hasController(p.at) || !p.level.hasChunkAt(site)
                    || MetaMachine.getMachine(p.level,site)!=part) return "维护仓脱离控制器或未加载 "+site.toShortString();
        }
        if (p.machine instanceof SimpleTieredMachine s && (s.isAutoOutputItems() || s.isAutoOutputFluids()))
            return "请手动关闭自动输出并隔离外部管路，试车只收本批实物";
        if (sheet==null) return "";
        var r=sheet.recipe();
        if (p.machine.getRecipeType()!=r.getType()) return "机器和配方类型不匹配";
        if (r.getInputEUt().voltage()>p.voltage || r.getInputEUt().amperage()>1)
            return "电压不足或多安配方需另行核验";
        if (sheet.circuit()>=0 && !CrewOrder.same(IntCircuitIngredient.circuit(sheet.circuit()).getItems()[0],p.circuit))
            return "请核对电路 "+sheet.circuit();
        if (!sheet.solids().isEmpty() && p.inputs.isEmpty() || !sheet.products().isEmpty()
                && (p.outputs.isEmpty() || p.itemOutputs()<sheet.products().size())) return "物品输入面或输出位不足";
        if (!sheet.feeds().isEmpty() && p.sources.isEmpty() || !sheet.drains().isEmpty() && p.drains.isEmpty())
            return "流体输入面或输出面不可用";
        if (!sheet.drains().isEmpty() && p.fluidOutput()!=0) return "请先清空流体输出仓，以便独立核账";
        if (p.energy<r.getInputEUt().getTotalEU()) return "电源不足";
        return "";
    }

    static String start(CrewOrder w,UUID issuer,IndustryPort p,WetDesignGT.Sheet sheet,ItemStack sample,boolean fluid,boolean recycle) {
        var band=w.band;
        var book=band.workOrder;
        if (!band.canManage(issuer) || book.getCompound("Job").getBoolean("Active")
                || !CrewOrders.eligible(w.hand,band) || !ProductionChain.permitted(w,p.key)) return "试车未获授权或队伍忙碌";
        var issue=blocker(p,sheet);
        if (!issue.isEmpty() && !issue.equals("电源不足") && !issue.equals("设备已关闭")
                && !issue.startsWith("请腾空物品输出") && !issue.startsWith("请先清空流体输出"))
            return p.at.toShortString()+" "+issue;
        String dest=fluid?"流体交付罐":"交付箱";
        if (!ProductionChain.permitted(w,dest) || !ProductionChain.permitted(w,"仓库"))
            return "请在本维度登记仓库和"+dest;
        var liquid=fluid?FluidUtil.getFluidContained(sample).orElse(FluidStack.EMPTY):FluidStack.EMPTY;
        int count=fluid?sheet.drains().stream().filter(liquid::isFluidEqual).mapToInt(FluidStack::getAmount).sum()
                :sheet.products().stream().filter(stack->CrewOrder.same(stack,sample)).mapToInt(ItemStack::getCount).sum();
        if (sample.isEmpty() || count<=0 || !fluid && count>sample.getMaxStackSize()) return "手持样品需对应本配方单批产物，流体样品请加 流体";
        var byproducts=sheet.products().stream().filter(s->fluid || !CrewOrder.same(sample,s)).toList();
        if (!byproducts.isEmpty() && !ProductionChain.permitted(w,"成品仓")) return "有固体副产物，请先指定独立的成品仓";
        if (sheet.products().size()!=byproducts.size()+(fluid?0:1)) return "本配方有重复产物槽，请手动拆分核对";
        var job=CrewOrders.build(band,issuer,w.hand,null,sample,count);
        job.putBoolean("Process",true);
        job.putInt("Batches",1);
        job.putInt("Need",count);
        job.putString("Stage","看机");
        var test=new CompoundTag();
        test.putString("Key",p.key);
        test.putString("Recipe",sheet.recipe().id.toString());
        test.putString("Ports",p.fingerprint());
        test.putLong("At",p.at.asLong());
        test.putString("World",w.level.dimension().location().toString());
        test.putLong("Start",w.now);
        test.putBoolean("Reclaim",recycle);
        if (p.machine instanceof SimpleTieredMachine mill) {
            test.putString("LessonSetup",MethodTrial.setup(mill,w.book.getCompound(p.key).getInt("Face")));
            test.putString("FullRecipe",MethodTrial.recipeKey(sheet));
        }
        if (fluid) {
            job.putString("Tank",dest);
            job.put("Fluid",liquid.save(NeoCivilCompat.REGISTRIES));
        }
        job.put("Trial",test);
        book.put("Job",job);
        BandData.get(w.level).setDirty();
        return "已授权单批试车 "+(issue.isEmpty()?"":issue+"，暂不投料，恢复后复查。")+sheet.notes()+"。"+(recycle?"副液装入仓库空容器后归仓":"副液留在设备输出仓")+"，以试车报告为准";
    }

    static ProcessPlanner.Option plan(CrewOrder w,ListTag seen) {
        var test=w.job.getCompound("Trial");
        var key=test.getString("Key");
        var p=IndustryPort.open(w,key);
        if (p==null || !p.fingerprint().equals(test.getString("Ports")) || !w.level.dimension().location().toString().equals(test.getString("World"))) {
            w.pause("试车位置、仓口、电路或权限变化 "+BlockPos.of(test.getLong("At")).toShortString());
            return null;
        }
        WetDesignGT.Sheet sheet;
        try { sheet=WetDesignGT.describe(WetDesignGT.byId(w.level,test.getString("Recipe"))); }
        catch (IllegalArgumentException e) { w.pause(e.getMessage()); return null; }
        if (!MethodTrial.setupUnchanged(w,p,test,sheet)) {
            w.pause("试车配方或输入设置已变化，暂不领料 "+p.at.toShortString());
            return null;
        }
        String issue=blocker(p,sheet);
        if (!issue.isEmpty()) { w.pause("试车 "+p.at.toShortString()+" "+issue);return null; }
        var quote=new ProcessPlanner(w,seen).trial(key,sheet.recipe());
        if (quote==null) return null;
        var lot=quote.lot();
        var rows=lot.getList("Rows",10);
        var kind=FluidDelivery.target(w);
        var sides=sheet.products().stream().filter(stack->!kind.isEmpty() || !CrewOrder.same(stack,w.product)).toList();
        var sideRows=new ListTag();
        for (int i=0;i<sheet.products().size();i++) {
            var side=sheet.products().get(i);
            var e=sheet.recipe().getOutputContents(ItemRecipeCapability.CAP).get(i);
            var row=(CompoundTag)side.save(NeoCivilCompat.REGISTRIES);
            row.putBoolean("Guaranteed",e.chance==e.maxChance);
            if (kind.isEmpty() && CrewOrder.same(side,w.product)) lot.putInt("Required",e.chance==e.maxChance?side.getCount():0);
            else sideRows.add(row);
        }
        lot.put("Side",sideRows);
        var outputs=new ListTag();
        // The planner already put the ordered amount here. A trial counts only what one cycle guarantees.
        if (!kind.isEmpty()) lot.putInt("Required",0);
        for (int i=0;i<sheet.drains().size();i++) {
            var out=sheet.drains().get(i);
            var e=sheet.recipe().getOutputContents(FluidRecipeCapability.CAP).get(i);
            if (kind.isFluidEqual(out)) {
                if (e.chance==e.maxChance) lot.putInt("Required",lot.getInt("Required")+out.getAmount());
                continue;
            }
            var fluid=(CompoundTag)out.save(NeoCivilCompat.REGISTRIES);
            fluid.putBoolean("Guaranteed",e.chance==e.maxChance);
            outputs.add(fluid);
            if (!test.getBoolean("Reclaim")) continue;
            if (!carrier(w,rows,seen,out)) {
                w.pause("回流缺少仓库空容器，可装 "+out.getDisplayName().getString()+" "+out.getAmount()+" mB");
                return null;
            }
        }
        lot.put("SideLiquids",outputs);
        long carriers=rows.stream().filter(n->((CompoundTag)n).getBoolean("Carrier") || ((CompoundTag)n).contains("mB")).count();
        if (rows.size()>7 || carriers+sides.size()>7) { w.pause("空容器与副产物超过货袋容量");return null; }
        // A pure-fluid reaction must not run a second cycle on an oversized bucket.
        var start=new ListTag();
        for (var feed:sheet.feeds()) {
            int initial=input(p,feed);
            int amount=0;
            for (var raw:rows) {
                var row=(CompoundTag)raw;
                if (row.contains("mB") && feed.isFluidEqual(FluidUtil.getFluidContained(NeoCivilCompat.item(row)).orElse(FluidStack.EMPTY)))
                    amount+=row.getInt("mB");
            }
            if (sheet.solids().isEmpty() && amount+initial!=feed.getAmount()) {
                w.pause("纯流体试车需精确备料，"+feed.getDisplayName().getString()+" 单批 "+feed.getAmount()+" mB，含机内 "+initial+" mB");
                return null;
            }
            var flow=(CompoundTag)feed.save(NeoCivilCompat.REGISTRIES);
            flow.putInt("Initial",initial);
            flow.putInt("Added",amount);
            start.add(flow);
        }
        lot.put("Flows",start);
        return quote;
    }

    private static boolean carrier(CrewOrder w,ListTag rows,ListTag seen,FluidStack out) {
        for (var raw:seen) {
            var row=(CompoundTag)raw;
            if (!row.getString("From").equals("仓库")) continue;
            var item=NeoCivilCompat.item(row);
            if (!FluidDelivery.canCarry(item,out,out.getAmount())) continue;
            int left=row.getInt("Qty")-FactoryFleet.reserved(w,"仓库",item);
            for (var r:rows) if (((CompoundTag)r).getString("From").equals("仓库") && CrewOrder.same(NeoCivilCompat.item((CompoundTag)r),item))
                left-=((CompoundTag)r).getInt("Qty");
            if (left<1) continue;
            var cell=row.copy();
            cell.putInt("Qty",1);
            cell.putBoolean("Carrier",true);
            cell.put("Recycle",out.save(NeoCivilCompat.REGISTRIES));
            rows.add(cell);
            return true;
        }
        return false;
    }

    private static int input(IndustryPort p,FluidStack fluid) {
        int amount=0;
        for (var tank:p.tanks(true)) for (int i=0;i<tank.getTanks();i++)
            if (fluid.isFluidEqual(tank.getFluidInTank(i))) amount+=tank.getFluidInTank(i).getAmount();
        return amount;
    }

    // Reserve capacity conservatively, including every chance output. A full or
    // unavailable store suspends this lot before a single warehouse withdrawal.
    static boolean buffers(CrewOrder w,CompoundTag lot,IndustryPort p) {
        if (p.machine instanceof SimpleTieredMachine s && (s.isAutoOutputItems() || s.isAutoOutputFluids())) {
            w.pause("自动输出已启用，请隔离 "+p.at.toShortString());return false;
        }
        var side=lot.getList("Side",10);
        if (!side.isEmpty() && !lot.getBoolean("SideReady")) {
            var box=w.box("成品仓");
            if (box==null) return false;
            var stacks=new ArrayList<ItemStack>();
            for (var raw:side) stacks.add(NeoCivilCompat.item((CompoundTag)raw));
            if (!fits(box,stacks)) {
                w.pause("副产物缓冲不足，清理成品仓 "+w.site("成品仓").toShortString()+" 后复查");return false;
            }
            lot.putBoolean("SideReady",true);
        }
        if (!lot.getBoolean("DestReady")) {
            int need=w.job.getInt("Need");
            int existing=0;
            if (w.job.contains("Tank")) {
                String key=w.job.getString("Tank");
                var pos=w.site(key);
                if (!w.reach(key,pos)) return false;
                var liquid=FluidDelivery.target(w).copyWithAmount(need);
                if (!ProductionChain.permitted(w,key) || !FluidDelivery.permitted(w.level,pos,w.face(key),w.band.commander)) {
                    w.pause("储罐未加载或未授权 "+pos.toShortString());return false;
                }
                var tank=FluidUtil.getFluidHandler(w.level,pos,w.face(key)).orElse(null);
                if (tank==null || tank.fill(liquid,IFluidHandler.FluidAction.SIMULATE)<need) {
                    w.pause("流体交付罐 "+pos.toShortString()+" 拒收，需 "+need+" mB 空间，请查介质与输入面");return false;
                }
                for (int i=0;i<tank.getTanks();i++) if (liquid.isFluidEqual(tank.getFluidInTank(i)))
                    existing+=tank.getFluidInTank(i).getAmount();
            } else {
                var dest=w.box("交付箱");
                if (dest==null) return false;
                if (!fits(dest,List.of(w.product.copyWithCount(need)))) {
                    w.pause("交付箱 "+w.site("交付箱").toShortString()+" 缺少缓冲空间");return false;
                }
                existing=CrewOrder.count(dest,w.product);
            }
            if (existing<0 || existing>Integer.MAX_VALUE-need) { w.pause("库存过大，请使用独立试车仓");return false; }
            w.job.putInt("Count",existing+need);
            lot.putBoolean("DestReady",true);
        }
        return true;
    }

    static boolean fits(Container box,List<ItemStack> stacks) {
        int slots=box.getContainerSize();
        if (slots>1024) return false;
        var shadow=new ItemStack[slots];
        for (int i=0;i<slots;i++) shadow[i]=box.getItem(i).copy();
        for (var stack:stacks) {
            int left=stack.getCount();
            int max=Math.min(stack.getMaxStackSize(),box.getMaxStackSize());
            for (int pass=0;pass<2;pass++) for (int i=0;i<slots && left>0;i++) {
                var here=shadow[i];
                if (!(pass==0?CrewOrder.same(stack,here):here.isEmpty()) || !box.canPlaceItem(i,stack)) continue;
                int moved=Math.min(left,Math.max(0,max-here.getCount()));
                if (moved>0) shadow[i]=stack.copyWithCount(here.getCount()+moved);
                left-=moved;
            }
            if (left>0) return false;
        }
        return true;
    }

    static boolean isolated(CompoundTag lot,IndustryPort p) {
        if (p.fluidOutput()!=0 || !p.blocked().isEmpty()) return false;
        for (var entry:lot.getList("Flows",10)) {
            var flow=(CompoundTag)entry;
            if (input(p,fluid(flow))!=flow.getInt("Initial")) return false;
        }
        return true;
    }

    static boolean reclaim(CrewOrder w,CompoundTag lot,IndustryPort p) {
        if (!lot.getBoolean("Measured")) {
            for (var entry:lot.getList("Flows",10)) {
                var flow=(CompoundTag)entry;
                flow.putInt("Left",input(p,fluid(flow)));
            }
            for (var entry:lot.getList("SideLiquids",10)) {
                var flow=(CompoundTag)entry;
                flow.putInt("Seen",FluidDelivery.output(p,fluid(flow)));
            }
            var actual=new ListTag();
            for (int i=1;i<=7;i++) {
                var item=w.bag.getItem(i);
                if (item.isEmpty()) continue;
                var row=lot.getList("Rows",10).getCompound(i-1);
                if (row.contains("mB") || row.getBoolean("Carrier")) continue;
                var record=(CompoundTag)item.save(NeoCivilCompat.REGISTRIES);
                record.putInt("Slot",i);
                actual.add(record);
            }
            lot.put("ActualSide",actual);
            if (!p.emptyInput()) lot.putBoolean("UnexpectedInput",true);
            lot.putBoolean("Measured",true);
        }
        var rows=lot.getList("Rows",10);
        for (int i=0;i<rows.size();i++) {
            var row=rows.getCompound(i);
            if (!row.contains("Recycle") || row.contains("Recovered")) continue;
            var target=fluid(row.getCompound("Recycle"));
            int amount=Math.min(target.getAmount(),FluidDelivery.output(p,target));
            if (amount<=0) { row.putInt("Recovered",0);continue; }
            var held=w.bag.getItem(i+1);
            var cell=FluidUtil.getFluidHandler(held.copy()).orElse(null);
            if (cell==null || !FluidDelivery.canCarry(held,target,amount)) {
                w.pause("回流容器不能精确接收 "+amount+" mB，未抽液");return false;
            }
            var liquid=target.copyWithAmount(amount);
            for (var dock:p.drains.entrySet()) {
                if (FluidUtil.tryFluidTransfer(cell,dock.getValue(),liquid,false).getAmount()!=amount) continue;
                if (!w.reach("流体输出仓",dock.getKey())) return false;
                var moved=FluidUtil.tryFluidTransfer(cell,dock.getValue(),liquid,true);
                if (moved.isEmpty()) break;
                w.bag.setItem(i+1,cell.getContainer());
                row.putInt("Recovered",moved.getAmount());
                break;
            }
            if (!row.contains("Recovered")) {
                w.pause("回流受阻，请核对流体输出仓、管路与过滤 "+p.drains.keySet());return false;
            }
        }
        return true;
    }

    static void buffered(CrewOrder w,CompoundTag lot,int slot,int amount) {
        var row=lot.getList("Rows",10).getCompound(slot-1);
        if (row.contains("Recovered") && amount==1)
            lot.putInt("Returned",lot.getInt("Returned")+row.getInt("Recovered"));
        for (var raw:lot.getList("ActualSide",10)) {
            var stored=(CompoundTag)raw;
            if (stored.getInt("Slot")==slot) stored.putInt("Stored",stored.getInt("Stored")+amount);
        }
    }

    static void checkpoint(CrewOrder w,CompoundTag lot,boolean deliver) {
        var test=w.job.getCompound("Trial");
        test.putInt("Actual",lot.getInt("Actual"));
        test.putInt("Returned",lot.getInt("Returned"));
        test.putInt("Required",lot.getInt("Required"));
        test.putBoolean("UnexpectedInput",lot.getBoolean("UnexpectedInput"));
        test.putUUID("Ticket",lot.getUUID("Ticket"));
        if (lot.hasUUID("Instructor")) for (String k:List.of("Instructor","Practiced","Example","PracticeAt","ReviewedPractice"))
            if (lot.contains(k)) test.put(k,lot.get(k).copy());
        for (String key:List.of("Rows","Flows","Side","ActualSide","SideLiquids")) test.put(key,lot.getList(key,10).copy());
        if (deliver) w.stage("交货");
        else finish(w);
    }

    static void finish(CrewOrder w) {
        var job=w.job;
        var test=job.getCompound("Trial");
        int actual=test.getInt("Actual"), stored=job.getInt(job.contains("Tank")?"DeliveredMB":"TrialStored");
        boolean ok=test.hasUUID("Ticket") && actual>0 && actual==stored && job.getInt("Cycles")==1
                && actual>=test.getInt("Required") && !test.getBoolean("UnexpectedInput");
        for (var expected:test.getList("Side",10)) {
            var row=(CompoundTag)expected;
            var kind=NeoCivilCompat.item(row);
            int expectedMin=0,expectedMax=0,received=0;
            for (var r:test.getList("Side",10)) {
                var side=(CompoundTag)r;
                var item=NeoCivilCompat.item(side);
                if (!CrewOrder.same(item,kind)) continue;
                expectedMax+=item.getCount();
                if (side.getBoolean("Guaranteed")) expectedMin+=item.getCount();
            }
            for (var r:test.getList("ActualSide",10)) if (CrewOrder.same(kind,NeoCivilCompat.item((CompoundTag)r)))
                received+=((CompoundTag)r).getInt("Stored");
            ok&=received>=expectedMin && received<=expectedMax;
        }
        for (var raw:test.getList("SideLiquids",10)) {
            var fluid=(CompoundTag)raw;
            int amount=fluid((CompoundTag)fluid).getAmount();
            ok&=fluid.getInt("Seen")<=amount && (!fluid.getBoolean("Guaranteed") || fluid.getInt("Seen")==amount);
        }
        for (var raw:test.getList("ActualSide",10)) {
            var item=(CompoundTag)raw;
            ok&=NeoCivilCompat.item(item).getCount()==item.getInt("Stored") && test.getList("Side",10).stream()
                    .anyMatch(r->CrewOrder.same(NeoCivilCompat.item(item),NeoCivilCompat.item((CompoundTag)r)));
        }
        for (var raw:test.getList("Flows",10)) {
            var flow=(CompoundTag)raw;
            ok&=flow.getInt("Initial")+flow.getInt("Added")-flow.getInt("Left")==fluid(flow).getAmount();
        }
        test.putBoolean("Verified",ok);
        if (test.hasUUID("Instructor"))
            MethodTrial.result(w,test,ok?TeachingEvidence.Cause.PASS:actual==0 && test.getInt("Required")==0
                    ?TeachingEvidence.Cause.CHANCE:TeachingEvidence.Cause.UNKNOWN);
        test.putLong("End",w.now);
        w.stage(ok?"试车签收":actual==0?"试车结束，目标未实收":"试车账目待复核");
        w.receipt();
        job.putBoolean("Active",false);
        String result=report(job);
        w.band.workOrder.putString("TrialReceipt",result);
        var player=w.level.getServer().getPlayerList().getPlayer(job.getUUID("Issuer"));
        if (player!=null) player.sendSystemMessage(CrewText.report(result));
    }

    static String report(CompoundTag job) {
        var t=job.getCompound("Trial");
        var current=job.getCompound("Industrial").getCompound("Lot");
        var data=t.hasUUID("Ticket")?t:current;
        String unit=job.contains("Tank")?" mB":" 件";
        var result=new StringJoiner("\n");
        result.add(job.getString("Stage")+" "+t.getString("Recipe")+" "+t.getString("World")+" "+BlockPos.of(t.getLong("At")).toShortString());
        if (job.getBoolean("Active")) result.add(job.getCompound("A").getString("Message"));
        String faults=PlantDiagnosis.summary(job);
        if (!faults.isEmpty()) result.add(faults);
        if (data.hasUUID("Ticket")) result.add("凭证 "+data.getUUID("Ticket"));
        var inputs=new StringJoiner("、");
        for (var raw:data.getList("Rows",10)) {
            var row=(CompoundTag)raw;
            if (!row.getBoolean("Done")) continue;
            inputs.add(row.getString("From")+" "+NeoCivilCompat.item(row).getHoverName().getString()+" ×"+row.getInt("Qty"));
        }
        if (inputs.length()>0) result.add("已投 "+inputs);
        for (var raw:data.getList("Flows",10)) {
            var f=(CompoundTag)raw;
            if (f.contains("Left")) result.add(fluid(f).getDisplayName().getString()+" 初存 "+f.getInt("Initial")
                    +"，新投 "+f.getInt("Added")+"，余 "+f.getInt("Left")+" mB");
        }
        for (var raw:data.getList("ActualSide",10)) {
            var side=(CompoundTag)raw;
            result.add("副产物 "+NeoCivilCompat.item(side).getHoverName().getString()+" 入库 "+side.getInt("Stored"));
        }
        for (var raw:data.getList("SideLiquids",10)) {
            var fluid=(CompoundTag)raw;
            if (fluid.contains("Seen")) result.add("副液 "+CommissionGT.fluid(fluid).getDisplayName().getString()+" 在机实测 "+fluid.getInt("Seen")+" mB");
        }
        if (data.getInt("Returned")>0) result.add("回流归库 "+data.getInt("Returned")+" mB");
        String name=job.contains("Tank")?fluid(job.getCompound("Fluid")).getDisplayName().getString()
                :NeoCivilCompat.item(job.getCompound("Product")).getHoverName().getString();
        result.add(name+" 目标实收 "+data.getInt("Actual")+unit+"，签收 "+job.getInt(job.contains("Tank")?"DeliveredMB":"TrialStored")+unit);
        return result.toString();
    }
}
