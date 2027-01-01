package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.recipe.GTRecipe;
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

    // Spend a bounded number of independent read-only probes. Lack of
    // power and lack of material can coexist. Do not silently assume a
    // matching item in a reserve or a blocked inventory is available.
    private String otherCauses(IndustryPort p,GTRecipe r,java.util.List<ProcessPlanner.Stock> stock) {
        var why=new java.util.StringJoiner("、");
        if (!p.machine.getRecipeLogic().isWorkingEnabled()) why.add("开关关闭");
        var available=stock.stream().mapToInt(ProcessPlanner.Stock::amount).toArray();
        var needs=new java.util.ArrayList<Ingredient>();
        for (var e:r.getInputContents(com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP))
            if (e.chance>0 && e.content instanceof Ingredient in) needs.add(in);
        needs.sort(java.util.Comparator.comparingInt(i->i.getItems().length));
        for (var in:needs) {
            if (probes--<=0) break;
            int count=in instanceof com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient sized?sized.getAmount():1;
            if (count<1 || count>64) continue;
            int left=count;
            boolean refused=false;
            for (int i=0;i<stock.size() && left>0;i++) {
                if (available[i]<=0 || !in.test(stock.get(i).kind().copyWithCount(count))) continue;
                int n=Math.min(available[i],left);
                if (p.itemDock(stock.get(i).kind().copyWithCount(n))==null) {refused=true;continue;}
                available[i]-=n;
                left-=n;
            }
            if (left<=0) continue;
            var kinds=in.getItems();
            String label=kinds.length==0?"原料":kinds[0].getHoverName().getString();
            why.add(refused?label+" 有货但输入被拒":"已查库存还缺 "+label+" ×"+left);
        }
        return why.length()>0?"，另有 "+why:"";
    }

    void fixed(IndustryPort p,GTRecipe recipe,Ingredient fixed,long minimum,java.util.List<ProcessPlanner.Stock> stock) {
        if (facts.containsKey(p.key) || probes--<=0) return;
        // Check other prerequisites independently. Changing a circuit alone
        // cannot cure a simultaneous outage. Never replace a filter or catalyst.
        var variants=fixed.getItems();
        String what=variants.length==1?variants[0].getHoverName().getString():"对应电路或固定催化剂";
        add(p,recipe.id+" 需要"+what+(p.energy<minimum?"，供电也不足 "+p.energy+"/"+minimum+" EU":"，储能已过启动门槛")+otherCauses(p,recipe,stock));
    }

    void low(IndustryPort p,GTRecipe recipe,long minimum,java.util.List<ProcessPlanner.Stock> stock) {
        if (facts.containsKey(p.key) || probes--<=0) return;
        add(p,recipe.id+" 电压及固定输入匹配，储能 "+p.energy+"/"+minimum+" EU"+otherCauses(p,recipe,stock));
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
        int order=FactoryScenario.earlier(a.scenario(),b.scenario());
        if (order!=0) return order<0?a:b;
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
