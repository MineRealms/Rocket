package cn.minerealms.astracivilization.bandfolk;

import static cn.minerealms.astracivilization.bandfolk.CrewOrder.*;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.kind.GTRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import static cn.minerealms.astracivilization.bandfolk.CrewOrder.*;

/** The mill, not the courier, chooses and runs a real recipe. One outstanding cycle per ticket. */
final class FactoryWork {
    static void tick(CrewOrder w) {
        if (w.job.contains("Industrial") || w.stage().equals("看机") && IndustryPort.advanced(w)) {
            FactoryProcess.tick(w);
            return;
        }
        switch (w.stage()) {
            case "中转" -> ProductionChain.transfer(w);
            case "补半成品" -> ProductionChain.topUp(w);
            case "巡检" -> {
                if (!w.book.contains("维护仓")) { w.stage("看机"); return; }
                if (!authorized(w, "维护仓")) return;
                if (!FactoryGT.hatch(w.level, w.site("维护仓"))) { w.pause("未找到维护仓，请核对标记"); return; }
                w.stage(FactoryGT.broken(w.level, w.site("维护仓")) ? "领胶带" : "看机");
            }
            case "领胶带" -> {
                String from = w.fetch(SupplyPlan.Need.TAPE,"维护耗材",new String[]{"工具箱","备件箱"},
                        "维护仓", item -> same(item,FactoryGT.tape()),1,8,false);
                if (from == null) return;
                if (!from.isEmpty()) {
                    w.job.remove("AskedTape");
                    w.job.putString("TapeFrom",from);
                    w.stage("维护");
                    return;
                }
                // A resupply at the original toolbox wins over a new paid or crafted batch.
                if (w.job.getBoolean("AskedTape") && Workshop.begin(w,FactoryGT.tape(),1,"维护")) {
                    w.job.putString("TapeFrom",Workshop.BOX);
                    w.pause("确认维护仓故障，缺格雷胶带，请求工坊协作");
                    return;
                }
                w.job.putBoolean("AskedTape",true);
                w.stage("巡检");
                w.pause("确认维护仓故障，缺格雷胶带，补齐后继续");
                // Empty sites become eligible again after 40 ticks. Do not interpret the
                // planner's cooldown as a second on-site confirmation of a shortage.
                w.hand.jobs.dispatchAfter=w.now+45;
            }
            case "维护", "复核维护" -> {
                if (!authorized(w,"维护仓")) return;
                if (!FactoryGT.hatch(w.level, w.site("维护仓"))) { w.pause("维护仓已变更，请检查"); return; }
                if (!FactoryGT.broken(w.level,w.site("维护仓"))) {
                    w.stage(w.bag.getItem(8).isEmpty() ? "看机" : "退工具");
                    w.job.putBoolean("Checked",true);
                } else if (w.stage().equals("复核维护")) {
                    w.pause("胶带已交维护仓，等待故障清除 " + w.site("维护仓").toShortString());
                } else if (repair(w,"维护仓",8)) w.stage("复核维护");
            }
            case "退工具" -> {
                var box = w.box(w.job.getString("TapeFrom"));
                if (box == null) return;
                if (w.put(box,8,1)>0) w.stage("看机");
                else w.pause("维修耗材退回箱已满");
            }
            case "备料" -> {
                if (w.job.getLong("RequestUntil")>w.now) {
                    w.actor.putString("Message","等待互助成员带料开机");
                    return;
                }
                String id = w.job.getString("Recipe");
                var recipe = w.level.getRecipeManager().byKey(ResourceLocation.parse(id))
                        .map(net.minecraft.world.item.crafting.RecipeHolder::value).orElse(null);
                if (!(recipe instanceof GTRecipe gt)) { w.stage("巡检"); return; }
                int required = w.job.getInt("Batch");
                String from = w.fetch(SupplyPlan.Need.BATCH,id,new String[]{"原料箱","仓库","仓库2","仓库3"},
                        "机器", item -> gt.getInputContents(ItemRecipeCapability.CAP).stream().anyMatch(entry ->
                            entry.chance > 0 && GtPart.item(entry.content) instanceof GtPart.Item ingredient
                                    && ingredient.test(item.copyWithCount(required))), required,7,false);
                if (from == null) return;
                if (!from.isEmpty()) { w.stage("投料"); return; }
                for (var entry:gt.getInputContents(ItemRecipeCapability.CAP))
                    if (entry.chance>0 && GtPart.item(entry.content) instanceof GtPart.Item input
                            && ProductionChain.request(w,input.ingredient())) return;
                if (w.book.contains(Workshop.BOX)) {
                    for (var entry : gt.getInputContents(ItemRecipeCapability.CAP))
                        if (entry.chance>0 && GtPart.item(entry.content) instanceof GtPart.Item input)
                            for (var sample : input.getItems())
                                if (input.test(sample.copyWithCount(required)) && Workshop.begin(w,sample,required,"投料")) return;
                }
                ProductionChain.missing(w,"工序 "+id+" 缺原料×"+required+"，保留原单，补货后复查");
            }
            case "交输入箱" -> {
                var input = w.box("输入箱");
                if (input == null) return;
                int amount = w.bag.getItem(7).getCount();
                if (amount == 0 || HandJobs.capacity(input,w.bag.getItem(7)) < amount
                        || w.put(input,7,amount) != amount) { w.pause("输入箱未接收本批，检查空间及过滤"); return; }
                submitted(w);
            }
            case "取输出箱" -> {
                var output = w.box("输出箱");
                if (output == null) return;
                int actual = w.take("输出箱",output,ProductionChain.target(w),64,0);
                if (actual > 0) collected(w,actual);
                else if (w.job.getInt("Pending") > 0) {
                    w.stage("看机");
                    w.pause("已投料，输出箱尚无成品，请检查管道或过滤 " + w.site("输出箱").toShortString());
                } else {
                    w.job.putBoolean("OutputChecked",true);
                    w.stage("看机");
                }
            }
            default -> machine(w);
        }
    }

    private static boolean authorized(CrewOrder w, String key) {
        if (key.equals("机器") && w.book.contains(w.machineKey())
                && !ProductionChain.permitted(w,w.machineKey())) {
            w.pause("设备登记权限或所在维度已变，保留原单"); return false;
        }
        if (!w.reach(key)) return false;
        if (FactoryGT.allowed(w.level, w.site(key), w.band.commander) && CrewSpace.mayUse(w.level, w.site(key),w.band.commander))
            return true;
        w.pause("设备已移除或不属于队长，请核对 " + w.site(key).toShortString());
        return false;
    }

    static boolean repair(CrewOrder w, String key, int slot) {
        var tape = w.bag.getItem(slot);
        var port = FactoryGT.port(w.level, w.site(key), w.face(key));
        if (!same(tape,FactoryGT.tape()) || port == null
                || !ItemHandlerHelper.insertItem(port,tape.copyWithCount(1),true).isEmpty()
                || !ItemHandlerHelper.insertItem(port,tape.copyWithCount(1),false).isEmpty()) {
            w.pause("维护面未接收胶带，检查过滤、库存和维护设置 " + w.site(key).toShortString());
            return false;
        }
        tape.shrink(1);
        w.job.putInt("TapeUsed",w.job.getInt("TapeUsed")+1);
        return true;
    }

    private static void machine(CrewOrder w) {
        GridPlan.select(w);
        if (!authorized(w,"机器")) return;
        var pos = w.site("机器");
        if (w.job.contains("TraceAt")) PowerInquiry.recheck(w.job,pos,GridPlan.stored(w.level,pos));
        var line = FactoryGT.line(w.level,pos,w.face("机器"),ProductionChain.target(w));
        if (line.batch()!=null || w.job.getInt("Pending")>0) w.job.putString("Inspecting",w.machineKey());
        else w.job.remove("Inspecting");
        var held = w.bag.getItem(7);
        if (held.isEmpty()) {
            if (collect(w,line.output())) return;
            if (w.book.contains("成品仓")) {
                var prior = FactoryGT.otherOutput(w.level,pos,line.output(),ProductionChain.target(w));
                if (!prior.isEmpty()) { w.bag.setItem(0,prior); w.stage("清输出"); return; }
            }
            if (w.book.contains("输出箱") && !w.job.getBoolean("OutputChecked")) {
                w.stage("取输出箱");
                return;
            }
        }
        if (!line.problem().isEmpty()) {
            if (!GridPlan.enabled(w.level,pos)) w.job.putString("Reason","停机 → 工作开关关闭或设备不支持，等待玩家核实 "+pos.toShortString());
            else PowerInquiry.inspect(w,pos,GridPlan.stored(w.level,pos),Math.max(1,w.job.getLong("MinEU")));
            if (held.isEmpty() && w.job.getInt("Pending")==0 && !line.busy()
                    && ProductionChain.depth(w.job)>0 && !GridPlan.enabled(w.level,pos)) {
                ProductionChain.missing(w,line.problem()+" "+pos.toShortString()); return;
            }
            if (w.job.getInt("Pending") > 0 && w.book.contains("维护仓")) w.stage("巡检");
            w.pause(line.problem() + " " + pos.toShortString());
            return;
        }
        if (line.busy() || w.job.getInt("Pending") > 0) {
            if (w.job.getInt("Pending") > 0 && w.now - w.job.getLong("Sent") > 200 && w.book.contains("维护仓"))
                w.stage("巡检");
            w.pause((line.busy() ? "机器运行中" : "本批尚无成品，请核对输出与管线") + " " + pos.toShortString());
            return;
        }
        var batch = line.batch();
        if (batch == null) { w.pause("配方不可确认 " + pos.toShortString()); return; }
        if (held.isEmpty()) {
            if (line.input()==null && !w.book.contains("输入箱")) {
                w.pause("此面禁止输入，请登记输入箱或重新指定机器输入面 "+pos.toShortString());
                return;
            }
            GridPlan.estimate(w,batch);
            w.job.putString("Recipe",batch.id());
            w.job.putInt("Batch",batch.amount());
            w.job.putInt("Yield",batch.produced());
            w.stage("备料");
        } else if (!batch.id().equals(w.job.getString("Recipe")) || !batch.input().test(held)
                || held.getCount() != batch.amount()) {
            w.pause("电路或输入已变，保留原料，等待恢复 " + pos.toShortString());
        } else if (w.book.contains("输入箱")) w.stage("交输入箱");
        else if (line.input() == null || !ItemHandlerHelper.insertItem(line.input(),held.copy(),true).isEmpty()) {
            w.pause("输入面或过滤拒绝，请配置输入箱 " + pos.toShortString());
        } else {
            var rest = ItemHandlerHelper.insertItem(line.input(),held.copy(),false);
            w.bag.setItem(7,rest);
            if (rest.isEmpty()) submitted(w);
            else w.pause("机器只接收了部分原料，等待玩家检查");
        }
    }

    static void submitted(CrewOrder w) {
        w.job.putInt("Pending",w.job.getInt("Yield"));
        w.job.putInt("Batches",w.job.getInt("Batches")+1);
        w.job.putLong("Sent",w.now);
        w.job.putLong("RunStart",w.now);
        w.job.remove("OutputChecked");
        w.stage("收线");
    }

    private static boolean collect(CrewOrder w, IItemHandler output) {
        if (output == null || !w.bag.getItem(0).isEmpty()) return false;
        for (int i = 0; i < output.getSlots(); i++) {
            var sample = output.extractItem(i,64,true);
            if (!same(sample,ProductionChain.target(w))) continue;
            var actual = output.extractItem(i,sample.getCount(),false);
            if (actual.isEmpty()) continue;
            w.bag.setItem(0,actual);
            collected(w,actual.getCount());
            return true;
        }
        return false;
    }

    private static void collected(CrewOrder w, int amount) {
        int pending = w.job.getInt("Pending");
        if (pending > 0 && amount >= pending) {
            w.job.putInt("Cycles",w.job.getInt("Cycles")+1);
            w.hand.mind.success(HandMind.Skill.FACTORY, w.hand.blockPosition());
            if (ProductionChain.depth(w.job)>0)
                w.job.putInt("Upstream",w.job.getInt("Upstream")+1);
            if (w.job.contains("RunStart")) {
                w.hand.mind.lessons.production(w.job.getString("Recipe"),true,
                        (int)Math.min(24000,w.now-w.job.getLong("RunStart")));
                w.job.remove("RunStart");
            }
        }
        w.job.putInt("Pending",Math.max(0,pending-amount));
        w.job.remove("OutputChecked");
        w.stage(ProductionChain.depth(w.job)>0 ? "中转" : "交货");
    }
    static void verifyRunning(CrewOrder w,String key) {
        if (!authorized(w,key)) return;
        var report = FactoryGT.report(w.level,w.site(key));
        if (!report.isEmpty()) w.pause(report+" "+w.site(key).toShortString());
        else w.job.putBoolean("MachineRunning",true);
    }

    static void lunar(CrewOrder w) {
        String key="月面维护仓";
        if (!authorized(w,key)) return;
        if (!FactoryGT.hatch(w.level,w.site(key))) { w.pause("未识别维护仓，请核实标记"); return; }
        if (!FactoryGT.broken(w.level,w.site(key))) { w.job.putBoolean("LunarGT",true); return; }
        if (w.job.getBoolean("LunarTape")) { w.pause("等待维护仓复查 "+w.site(key).toShortString()); return; }
        for(int i=1;i<=6;i++) if (same(w.bag.getItem(i),FactoryGT.tape())) {
            if (repair(w,key,i)) w.job.putBoolean("LunarTape",true);
            return;
        }
        if (!LunarService.request(w,"胶带",item -> same(item,FactoryGT.tape())))
            w.pause("月面维护仓确有故障，等待携带维修胶带的同伴，保留月球维修箱");
    }

    private FactoryWork() {}
}
