package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import java.util.function.BiFunction;
import java.util.function.LongFunction;
import java.util.function.Predicate;
import net.minecraft.world.item.ItemStack;
import static cn.minerealms.astracivilization.bandfolk.FactoryTrace.*;

/** Recipe catalogue, separated from material custody. Absent machines may
 * explain a missing step but never bid for work, reserve or operate a port. */
final class FactoryGuide<K> implements Lookup {
    record Station<K>(K type,String name,long voltage,long stored,long floor,
                      ItemStack circuit,Map<String,String> faults,LongFunction<String> supply,
                      Predicate<ItemStack> inlet) {
        Station(K type,String name,long voltage,long stored,long floor,ItemStack circuit,Map<String,String> faults) {
            this(type,name,voltage,stored,floor,circuit,faults,null,null);
        }
    }
    private final Map<K,String> examples;
    private final List<Station<K>> stations;
    private final BiFunction<K,ItemStack,List<Rule>> recipes;
    FactoryGuide(Map<K,String> examples,List<Station<K>> stations,BiFunction<K,ItemStack,List<Rule>> recipes) {
        this.examples=examples;
        this.stations=stations;
        this.recipes=recipes;
    }

    @Override public List<Site> options(ItemStack target) {
        var found=new ArrayList<Site>();
        var looked=new IdentityHashMap<K,List<Rule>>();
        for (var s:stations) {
            for (var rule:looked.computeIfAbsent(s.type,key->recipes.apply(key,target))) {
                var issues=new LinkedHashMap<>(s.faults);
                if (rule.voltage()>s.voltage) issues.put("Voltage","需至少 "+rule.voltage()+" V，复核机器电压");
                long floor=Math.max(rule.rate(),s.floor);
                if (s.stored<floor) {
                    String advice="恢复供电，启动储能 "+s.stored+"/"+floor+" EU";
                    issues.put("Power",advice);
                }
                for (var fixed:rule.fixed()) if (s.circuit.isEmpty() || !fixed.accepts().test(s.circuit))
                    issues.put("Fixed","核对电路或固定输入 "+fixed.label());
                found.add(new Site(s.name,rule,issues,s.supply,s.inlet));
                if (found.size()>=16) return found;
            }
        }
        if (!found.isEmpty()) return found;
        // Probe only a small set of supported, common solid lines. Never
        // guess a missing station from a translation key or item suffix.
        for (var e:examples.entrySet()) {
            if (looked.containsKey(e.getKey())) continue;
            for (var rule:recipes.apply(e.getKey(),target)) {
                String advice="核对或登记 "+e.getValue()+" 输入面（至少 "+rule.voltage()+" V）";
                for (var fixed:rule.fixed()) advice+="，固定输入 "+fixed.label();
                found.add(new Site(e.getValue(),rule,Map.of("Build",advice)));
                if (found.size()>=16) return found;
            }
        }
        return found;
    }

    private String upstream(ItemStack goal,Input part,int quantity) {
        if (part.variants().length==0 || quantity>4096) return "";
        // A tag may include many materials. Explain one concrete route,
        // explicitly restricted to the named variant, never all of them.
        var sample=part.variants()[0];
        if (sample.isEmpty() || sample.getItem()==goal.getItem()) return "";
        for (var site:options(sample)) {
            var rule=site.rule();
            if (rule.yield()<=0 || rule.inputs().stream().anyMatch(i->i.accepts().test(goal) || i.accepts().test(sample)))
                continue;
            int count=1+(quantity-1)/rule.yield();
            var materials=new StringJoiner("、");
            for (var input:rule.inputs()) materials.add(input.label()+" ×"+(long)input.count()*count);
            for (var fixed:rule.fixed()) materials.add("固定 "+fixed.label());
            return "缺 "+sample.getHoverName().getString()+" 时可先用"+site.name()+"加工 "+count+" 批，备 "
                    +materials+"，预计产 "+(long)count*rule.yield()+"，基础 "
                    +(long)Math.min(Long.MAX_VALUE,(double)count*rule.ticks()*rule.rate())+" EU";
        }
        return "";
    }

    // On a tie, show recipes using the requested material form first.
    // This display preference has no authority over stock or execution.
    private static int sameForm(Site site,ItemStack target) {
        var tags=target.getTags().filter(t->!t.location().getPath().contains("/"))
                .filter(t->t.location().getNamespace().equals("forge") || t.location().getNamespace().equals("c"))
                .limit(16).toList();
        if (tags.isEmpty()) return 0;
        int n=0;
        for (var in:site.rule().inputs()) {
            if (in.variants().length>0 && tags.stream().anyMatch(t->in.variants()[0].is(t))) n++;
        }
        return n*100/Math.max(1,site.rule().inputs().size());
    }

    String preview(ItemStack target,String[] words) {
        if (target.isEmpty() || words.length>2 || words.length==2 && !words[1].matches("[1-9][0-9]?"))
            return "手持目标成品，输入 /ia crew 推演 4，可选数量 1–99";
        int quantity=words.length==1?1:Integer.parseInt(words[1]);
        var choices=new ArrayList<>(options(target));
        if (choices.isEmpty()) return "常用固体工序中未找到确定性配方，请核对服务器配方、电路与其他机型";
        choices.removeIf(s->s.rule().yield()<=0);
        if (choices.isEmpty()) return "配方产量异常，请核对服务器数据";
        choices.sort(Comparator.comparingDouble((Site s)->{
            var r=s.rule();
            return (1+(quantity-1)/r.yield())*r.ticks()*(1.0+r.rate()/64.0);
        }).thenComparingInt(s->-sameForm(s,target)).thenComparingInt(s->s.rule().id().length())
                .thenComparing(s->s.rule().id()));
        var text=new StringJoiner("\n");
        text.add("配方推演 "+target.getHoverName().getString()+" ×"+quantity+"，按基础耗时和能耗排序，未查库存或派工");
        int probes=6;
        for (int i=0;i<Math.min(3,choices.size());i++) {
            var s=choices.get(i);
            var r=s.rule();
            int times=1+(quantity-1)/r.yield();
            var parts=new StringJoiner("、");
            for (var in:r.inputs()) parts.add(in.label()+" ×"+times*in.count());
            for (var fixed:r.fixed()) parts.add("固定 "+fixed.label());
            text.add(s.name()+" "+r.id()+" "+times+" 批，产 "+(long)times*r.yield()+"，"
                    +(long)times*r.ticks()+" 刻，至少 "+r.voltage()+" V，"
                    +(long)Math.min(Long.MAX_VALUE,(double)times*r.ticks()*r.rate())+" EU。备 "+parts);
            for (var input:r.inputs()) {
                if (probes--<=0) break;
                String option=upstream(target,input,times*input.count());
                if (!option.isEmpty()) text.add("  "+option);
            }
        }
        text.add("按其中一种方案准备，登记仓库、交付箱及机器输入面。缺中间件可手持它继续推演。");
        return text.toString();
    }
}
