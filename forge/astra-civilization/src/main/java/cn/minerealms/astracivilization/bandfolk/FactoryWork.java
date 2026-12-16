package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import static cn.minerealms.astracivilization.bandfolk.CrewOrder.*;

/** The mill, not the courier, chooses and runs a real recipe. One outstanding cycle per ticket. */
final class FactoryWork {
    static void tick(CrewOrder w) {
        switch (w.stage()) {
            case "巡检" -> {
                if (!w.book.contains("维护仓")) { w.stage("看机"); return; }
                if (!authorized(w, "维护仓")) return;
                if (!FactoryGT.hatch(w.level, w.site("维护仓"))) { w.pause("未找到维护仓，请核对标记"); return; }
                w.stage(FactoryGT.broken(w.level, w.site("维护仓")) ? "领胶带" : "看机");
            }
            case "领胶带" -> {
                for (String key : new String[]{"工具箱","备件箱"}) {
                    if (!w.book.contains(key) || w.job.getBoolean("TryParts") && key.equals("工具箱")) continue;
                    var box = w.box(key);
                    if (box == null) return;
                    if (w.take(key, box, FactoryGT.tape(), 1, 8) == 1) {
                        w.job.putString("TapeFrom",key);
                        w.job.remove("TryParts");
                        w.stage("维护");
                        return;
                    }
                    if (key.equals("工具箱") && w.book.contains("备件箱")) { w.job.putBoolean("TryParts",true); return; }
                }
                w.job.remove("TryParts");
                w.stage("巡检");
                w.pause("确认维护仓故障，缺格雷胶带，补齐后继续");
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
                String from = w.book.contains("原料箱") ? "原料箱" : "仓库";
                var store = w.box(from);
                if (store == null) return;
                var recipe = w.level.getRecipeManager().byKey(ResourceLocation.parse(w.job.getString("Recipe"))).orElse(null);
                if (!(recipe instanceof GTRecipe gt)) { w.stage("巡检"); return; }
                int required = w.job.getInt("Batch");
                for (var entry : gt.getInputContents(ItemRecipeCapability.CAP)) {
                    if (entry.chance <= 0 || !(entry.content instanceof Ingredient ingredient)) continue;
                    for (int i = 0; i < store.getContainerSize(); i++) {
                        var sample = store.getItem(i);
                        if (sample.isEmpty() || !ingredient.test(sample.copyWithCount(required))
                                || count(store, sample) - w.reserve(from,sample) < required) continue;
                        if (w.take(from,store,sample,required,7)==required) { w.stage("投料"); return; }
                    }
                }
                w.stage("清点");
                w.pause(from + " 缺可用原料×" + required + "，请补货 " + w.site(from).toShortString());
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
                int actual = w.take("输出箱",output,w.product,64,0);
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
        if (!authorized(w,"机器")) return;
        var pos = w.site("机器");
        var line = FactoryGT.line(w.level,pos,w.face("机器"),w.product);
        var held = w.bag.getItem(7);
        if (held.isEmpty()) {
            if (collect(w,line.output())) return;
            if (w.book.contains("成品仓")) {
                var prior = FactoryGT.otherOutput(w.level,pos,line.output(),w.product);
                if (!prior.isEmpty()) { w.bag.setItem(0,prior); w.stage("清输出"); return; }
            }
            if (w.book.contains("输出箱") && !w.job.getBoolean("OutputChecked")) {
                w.stage("取输出箱");
                return;
            }
        }
        if (!line.problem().isEmpty()) {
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

    private static void submitted(CrewOrder w) {
        w.job.putInt("Pending",w.job.getInt("Yield"));
        w.job.putInt("Batches",w.job.getInt("Batches")+1);
        w.job.putLong("Sent",w.now);
        w.job.remove("OutputChecked");
        w.stage("收线");
    }

    private static boolean collect(CrewOrder w, IItemHandler output) {
        if (output == null || !w.bag.getItem(0).isEmpty()) return false;
        for (int i = 0; i < output.getSlots(); i++) {
            var sample = output.extractItem(i,64,true);
            if (!same(sample,w.product)) continue;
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
        if (pending > 0 && amount >= pending) w.job.putInt("Cycles",w.job.getInt("Cycles")+1);
        w.job.putInt("Pending",Math.max(0,pending-amount));
        w.job.remove("OutputChecked");
        w.stage("交货");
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
        w.pause("月面维护仓确有故障，等待携带维修胶带的同伴，保留月球维修箱");
    }

    private FactoryWork() {}
}
