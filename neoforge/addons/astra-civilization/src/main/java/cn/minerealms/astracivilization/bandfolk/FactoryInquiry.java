package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.recipe.kind.GTRecipe;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.crafting.Ingredient;

/** Bounded experiments for unfamiliar lines, using only registered, accessible
 * ports. Simulation is read-only. Execution still requires a normal GT lot. */
final class FactoryInquiry {
    private final Map<String,String> facts=new LinkedHashMap<>();
    private int probes=8;
    private void add(IndustryPort p,String text) {
        if (facts.size()<4) facts.putIfAbsent(p.key,p.key+" "+p.at.toShortString()+" "+text);
    }

    void blocked(IndustryPort p,String reason) {
        if (p.error.isEmpty()) add(p,reason);
    }

    void fixed(IndustryPort p,GTRecipe recipe,Ingredient fixed,long minimum) {
        if (facts.containsKey(p.key) || probes--<=0) return;
        // Check other prerequisites independently. Changing a circuit alone
        // cannot cure a simultaneous outage. Never replace a filter or catalyst.
        var variants=fixed.getItems();
        String what=variants.length==1?variants[0].getHoverName().getString():"对应电路或固定催化剂";
        add(p,recipe.id+" 需要"+what+(p.energy<minimum?"，供电也不足 "+p.energy+"/"+minimum+" EU":"，储能已过启动门槛"));
    }

    void low(IndustryPort p,GTRecipe recipe,long minimum) {
        add(p,recipe.id+" 电压及固定输入匹配，储能 "+p.energy+"/"+minimum+" EU");
    }

    void shortage(IndustryPort p,GTRecipe recipe,Ingredient input,int deficit) {
        if (facts.containsKey(p.key) || probes--<=0) return;
        var variants=input.getItems();
        if (variants.length==0) return;
        // itemDock calls insertItemStacked(..., true) and does not spend stock.
        int checked=0;
        for (var v:variants) {
            if (++checked>4) break;
            if (v.isEmpty() || v.getMaxStackSize()<deficit) continue;
            if (p.itemDock(v.copyWithCount(deficit))!=null) {
                add(p,recipe.id+" 模拟输入通过，补查 "+v.getHoverName().getString()+" ×"+deficit);
                return;
            }
        }
        add(p,"模拟输入未通过，先查输入面、过滤与余量，再决定是否补料");
    }

    // Unblock the slowest dependency first. A request to another supplier can
    // run asynchronously; it is not a receipt or permission to buy material.
    static ProcessPlanner.Option first(ProcessPlanner.Option a,ProcessPlanner.Option b) {
        if (a==null) return b;
        boolean asyncA=a.lot().hasUUID("RestockRule"),asyncB=b.lot().hasUUID("RestockRule");
        if (asyncA!=asyncB) return asyncB?b:a;
        return b.cost()>a.cost()?b:a;
    }

    void conclude(CrewOrder w,ProcessPlanner.Option choice) {
        if (facts.isEmpty() && !w.job.contains("Investigation")
                && !FactoryOffice.rule(w.book,w.job).contains("Investigation")) return;
        String evidence=String.join(" / ",facts.values());
        String action=choice==null?"核实条件后重算":"可执行 "+choice.steps();
        String report=(evidence.isEmpty()?"已重新核对设备":evidence)+" → "+action;
        report=report.substring(0,Math.min(480,report.length()));
        w.job.putString("Investigation",report);
        CompoundTag rule=FactoryOffice.rule(w.book,w.job);
        if (rule.isEmpty()) return;
        int same=choice==null && report.equals(rule.getString("Investigation"))?
                Math.min(8,rule.getInt("Identical")+1):0;
        rule.putInt("Identical",same);
        rule.putString("Investigation",report);
    }
}
