package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Counterfactual diagnosis after a rejected bid. No inventory or executable
 * lot is returned. Siblings debit one private copy of the authorised survey.
 * Incompatible recipes compete as separate explanations. */
final class FactoryTrace {
    record Stock(ItemStack sample,int free) {}
    record Input(int count,ItemStack[] variants,Predicate<ItemStack> accepts) {
        String label() {
            return variants.length==0?"配方标签原料":variants[0].getHoverName().getString()
                    +(variants.length>1?"（或同标签原料）":"");
        }
    }
    record Rule(String id,int yield,int ticks,long voltage,long rate,List<Input> inputs,List<Input> fixed) {}
    record Site(String name,Rule rule,Map<String,String> faults) {}
    interface Lookup { List<Site> options(ItemStack target); }

    private static final int MAX_STEPS=10;
    private final List<Stock> stock;
    private final Lookup lookup;
    private int remaining=48;
    private boolean limited;
    private int allowance;
    private final List<Route> proposals=new ArrayList<>(16);

    // Only cache the ingredient predicate for this single survey. Slot
    // balances and reservations always belong to the individual route.
    private final Map<Input,BitSet> tests=new IdentityHashMap<>();
    private boolean matches(Input in,int slot) {
        if (slot>=256 || tests.size()>=96 && !tests.containsKey(in))
            return in.accepts.test(stock.get(slot).sample);
        var bits=tests.computeIfAbsent(in,k->new BitSet());
        if (!bits.get(slot*2)) {
            bits.set(slot*2+1,in.accepts.test(stock.get(slot).sample));
            bits.set(slot*2);
        }
        return bits.get(slot*2+1);
    }

    FactoryTrace(List<Stock> stock,Lookup lookup) {
        this.stock=stock;
        this.lookup=lookup;
    }

    private static final class Route {
        final int[] free;
        final List<String> chain=new ArrayList<>();
        final Map<String,String> faults=new LinkedHashMap<>();
        int runs,used;
        String origin;
        boolean grounded() {
            return used>0 && faults.keySet().stream().noneMatch(k->k.startsWith("Need/") || k.startsWith("Build/"));
        }
        int priority(int left) {
            if (grounded()) return runs<=left?0:1;
            return runs<=left?2:3;
        }
        double score;
        Route(int[] free) {this.free=free.clone();}
        void absorb(Route child) {
            System.arraycopy(child.free,0,free,0,free.length);
            for (var step:child.chain) if (chain.size()<MAX_STEPS) chain.add(step);
            child.faults.forEach(faults::putIfAbsent);
            used+=child.used;
            score+=child.score;
            runs+=child.runs;
        }
    }

    // An early dead-end (e.g. dust when the warehouse holds nuggets) must
    // not exhaust the depth-first budget before a stocked route is visited.
    // Survey at most one upstream hop. This only orders work. The real walk
    // still checks predicates and debits siblings against the same balance.
    private record Probe(ItemStack target,List<Site> options) {}
    private final List<Probe> probes=new ArrayList<>();
    private int comparisons=1536;

    private List<Site> options(ItemStack target,boolean probe) {
        for (var entry:probes) if (ItemStack.matches(entry.target,target)) return entry.options;
        if (probes.size()>=12) return probe?List.of():lookup.options(target);
        var options=lookup.options(target);
        probes.add(new Probe(target,options));
        return options;
    }

    private int coverage(Rule rule,int quantity,int[] source,boolean upstream) {
        if (rule.yield<=0 || rule.inputs.isEmpty() || rule.inputs.size()>7) return 0;
        int runs=1+(quantity-1)/rule.yield;
        int score=0;
        for (var in:rule.inputs) {
            if (in.count<1 || in.count>64) return 0;
            int need=in.count*runs,rest=need;
            for (int i=0;i<source.length && rest>0 && comparisons>0;i++) {
                if (source[i]<=0) continue;
                comparisons--;
                if (matches(in,i)) rest-=source[i];
            }
            int points=rest<=0?100:rest<need?40:0;
            if (upstream && rest>0 && rest<=262144) {
                for (int i=0;i<Math.min(3,in.variants.length) && comparisons>0 && points<90;i++) {
                    if (in.variants[i].isEmpty()) continue;
                    for (var site:options(in.variants[i],true)) {
                        if (site.faults.containsKey("Build")) continue;
                        points=Math.max(points,coverage(site.rule,rest,source,false)*9/10);
                        if (points>=90 || comparisons<=0) break;
                    }
                }
            }
            score+=points;
        }
        return score/rule.inputs.size();
    }

    private List<Site> ranked(ItemStack target,int quantity,int[] source,boolean upstream) {
        var sites=options(target,false);
        if (sites.size()<2 || stock.isEmpty() || comparisons<=0) return sites;
        var scores=new IdentityHashMap<Site,Integer>();
        for (var site:sites) scores.put(site,coverage(site.rule,quantity,source,upstream));
        var sorted=new ArrayList<>(sites);
        sorted.sort(Comparator.<Site>comparingInt(scores::get).reversed()
                .thenComparingInt(s->s.faults.size()));
        return sorted;
    }

    private Route trace(ItemStack target,int quantity,int[] source,Set<Item> path) {
        if (target.isEmpty() || quantity<1 || quantity>262144 || path.contains(target.getItem())) return null;
        if (path.size()>=6 || remaining--<=0) {limited=true;return null;}
        path.add(target.getItem());
        Route best=null;
        for (var site:ranked(target,quantity,source,path.size()==1)) {
            if (remaining--<=0) {limited=true;break;}
            var r=site.rule;
            if (r.yield<=0 || r.inputs.isEmpty() || r.inputs.size()>7) continue;
            int runs=1+(quantity-1)/r.yield;
            var route=new Route(source);
            route.runs=runs;
            route.score=Math.min(4,((double)r.ticks+r.rate/64.0)*runs/1200);
            for (var fault:site.faults.entrySet()) {
                route.faults.put(fault.getKey()+"/"+site.name,site.name+" "+fault.getValue());
                route.score+=fault.getKey().equals("Build")?25:5;
            }
            boolean invalid=false;
            for (var input:r.inputs) {
                if (input.count<1 || input.count>64) {invalid=true;break;}
                int need=input.count*runs;
                for (int i=0;i<route.free.length && need>0;i++) {
                    if (route.free[i]<=0 || !matches(input,i)) continue;
                    int take=Math.min(need,route.free[i]);
                    route.free[i]-=take;
                    need-=take;
                    route.used+=take;
                }
                if (need==0) continue;
                Route next=null;
                for (int i=0;i<Math.min(3,input.variants.length);i++) {
                    var child=trace(input.variants[i],need,route.free,path);
                    // Do not turn an unrelated, completely unstocked alternative
                    // into a shopping list. A recipe is useful here only if it
                    // explains how to process a material in this survey.
                    if (child!=null && child.used>0 && (next==null || child.score<next.score)) next=child;
                    if (next!=null && next.faults.isEmpty()) break;
                }
                if (next!=null) route.absorb(next);
                else {
                    route.faults.put("Need/"+site.name+"/"+r.id+"/"+route.faults.size(),
                            site.name+" 补 "+input.label()+" ×"+need);
                    route.score+=100.0*need/(input.count*runs)+Math.min(40,need);
                }
            }
            if (invalid) continue;
            route.chain.add(site.name+" "+target.getHoverName().getString()+" ×"+quantity+"（"+runs+" 批）");
            if (path.size()==1) {
                route.origin=site.name+" "+r.id;
                proposals.add(route);
            }
            int preference=best==null?-1:Integer.compare(route.priority(allowance),best.priority(allowance));
            if (preference<0 || preference==0 && (route.score<best.score
                    || route.score==best.score && route.used>best.used)) best=route;
            // Reserve the rest of the walk for sibling ingredients. A fully
            // supplied, operational sub-route already explains this input.
            if (path.size()>1 && route.used>0 && route.faults.isEmpty()) break;
        }
        path.remove(target.getItem());
        return best;
    }

    // Never propose a hypothetical purchase as a machine workaround. Keep a
    // second independent, stocked route only if it avoids a specific blocker.
    private void contrast(CompoundTag trace,Route chosen,int left) {
        if (chosen.runs<=left && chosen.faults.isEmpty()) return;
        Route backup=null;
        for (var candidate:proposals) {
            if (candidate==chosen || candidate.runs>left || !candidate.grounded()
                    || candidate.faults.keySet().containsAll(chosen.faults.keySet()) && chosen.runs<=left) continue;
            if (backup==null || candidate.score<backup.score) backup=candidate;
        }
        if (backup==null) return;
        String condition=backup.faults.isEmpty()?"仍须核对输入面与机台占用":
                "另需 "+String.join("、",backup.faults.values());
        trace.putString("Fallback",shorten(backup.origin+"，"+backup.runs+" 批，"+condition,240));
    }

    // Only the selected explanation survives; it is never passed to the
    // executor. A missing or unvisited warehouse cannot prove a shortage.
    void diagnose(CompoundTag job,ItemStack target,int wanted,int left,long now,String unknown) {
        if (!job.hasUUID("Id") || target.isEmpty()) return;
        proposals.clear();
        probes.clear();
        tests.clear();
        limited=false;
        remaining=48;
        comparisons=1536;
        allowance=Math.max(0,left);
        var route=trace(target,wanted,stock.stream().mapToInt(Stock::free).toArray(),new HashSet<>());
        var trace=existing(job);
        if (trace.isEmpty() || trace.contains("Resume")) {
            trace=new CompoundTag();
            trace.putUUID("Order",job.getUUID("Id"));
            trace.putLong("Since",now);
            job.put("FactoryTrace",trace);
        }
        trace.remove("Fallback");
        trace.remove("Compared");
        if (route!=null && unknown.isEmpty()) {
            contrast(trace,route,left);
            trace.putInt("Compared",proposals.size());
        }
        var causes=new CompoundTag();
        StringJoiner steps=new StringJoiner("；");
        if (!unknown.isEmpty()) {
            causes.putBoolean("Access",true);
            steps.add(unknown+"，请先复查登记、区块与授权");
        }
        if (route==null) {
            causes.putBoolean("Unresolved",true);
            steps.add("未核实完整固体工艺，请核对工位登记和配方条件，或直接补交目标成品");
        } else {
            for (var e:route.faults.entrySet()) {
                String kind=e.getKey().split("/",2)[0];
                if (!unknown.isEmpty() && kind.equals("Need")) continue;
                causes.putBoolean(kind,true);
                if (steps.length()<480) steps.add(limited && kind.equals("Need")?"若走此路线，"+e.getValue():e.getValue());
            }
            if (route.runs>left) {
                causes.putBoolean("Limit",true);
                steps.add("本路线需 "+route.runs+" 批，剩 "+left+" 批，可直接补中间件");
            }
            if (steps.length()==0) steps.add("复核输入面、过滤、槽位竞争和其他占用");
        }
        if (limited) steps.add("只核对了部分候选");
        String path=route==null?"":String.join(" → ",route.chain);
        trace.putString("Route",shorten(path,360));
        trace.put("Causes",causes);
        trace.putLong("ReadAt",now);
        trace.putString("Advice",shorten(steps.toString(),640));
        if (!trace.contains("First")) trace.putString("First",trace.getString("Advice"));
    }

    private static String shorten(String s,int limit) {
        return s.length()>limit?s.substring(0,limit-1)+"…":s;
    }

    private static CompoundTag existing(CompoundTag job) {
        var trace=job.getCompound("FactoryTrace");
        return job.hasUUID("Id") && trace.hasUUID("Order") && job.getUUID("Id").equals(trace.getUUID("Order"))
                ?trace:new CompoundTag();
    }

    static void resumed(CompoundTag job,CompoundTag lot,long now) {
        var trace=existing(job);
        if (trace.isEmpty() || trace.hasUUID("Ticket") || !lot.contains("Recipe")) return;
        trace.putString("Resume",lot.getString("Key")+" "+lot.getString("Recipe"));
        trace.putLong("ResumedAt",now);
        trace.putLong("At",lot.getLong("At"));
        trace.putString("Recipe",lot.getString("Recipe"));
    }

    static void armed(CompoundTag job,CompoundTag lot,UUID ticket) {
        var trace=existing(job);
        if (trace.contains("Resume") && !trace.hasUUID("Ticket")
                && trace.getLong("At")==lot.getLong("At") && trace.getString("Recipe").equals(lot.getString("Recipe")))
            trace.putUUID("Ticket",ticket);
    }

    // During a paid run recovery belongs to the exact receipt, even across
    // reload or relief. A restored switch alone is not evidence of progress.
    static void running(CompoundTag job,CompoundTag lot,UUID ticket,long now,long energy,
                        boolean enabled,boolean working,int progress,String waiting) {
        if (!job.hasUUID("Id")) return;
        var rec=job.getCompound("StalledLot");
        boolean same=same(job,lot,ticket,rec);
        boolean low=energy>=0 && energy<lot.getLong("EU");
        if (enabled && !working && !low && waiting.isBlank() && lot.getInt("Idle")>=40)
            waiting="持续未见进度，核对输入、配方前提和输出空间";
        boolean halted=!enabled || !working && (low || !waiting.isBlank());
        FactoryDelays.observe(lot,now,halted);
        if (halted) {
            if (!same || rec.contains("Moved")) {
                rec=new CompoundTag();
                rec.putUUID("Order",job.getUUID("Id"));
                rec.putUUID("Ticket",ticket);
                rec.putLong("At",lot.getLong("At"));
                rec.putString("Recipe",lot.getString("Recipe"));
                rec.putLong("Since",now);
                rec.putInt("Progress",progress);
                job.put("StalledLot",rec);
            }
            var issues=new StringJoiner("，");
            if (!enabled) issues.add("工作开关关闭");
            if (low) issues.add("储能 "+energy+"/"+lot.getLong("EU")+" EU");
            if (!waiting.isBlank()) issues.add(shorten(waiting,100));
            rec.putString("Issue",issues.toString());
            if (!rec.contains("First")) rec.putString("First",issues.toString());
            rec.putInt("Last",progress);
        } else if (same && !rec.contains("Moved") && enabled && working && progress>rec.getInt("Last")) {
            rec.putLong("Moved",now);
            rec.putInt("Reached",progress);
        } else if (same && !rec.contains("Moved")) rec.putInt("Last",progress);
    }

    private static boolean same(CompoundTag job,CompoundTag lot,UUID ticket,CompoundTag rec) {
        return rec.hasUUID("Order") && job.hasUUID("Id") && job.getUUID("Id").equals(rec.getUUID("Order"))
                && rec.hasUUID("Ticket") && ticket.equals(rec.getUUID("Ticket"))
                && rec.getLong("At")==lot.getLong("At") && rec.getString("Recipe").equals(lot.getString("Recipe"));
    }

    static void received(CompoundTag job,CompoundTag lot,UUID ticket,int actual,long now) {
        var rec=job.getCompound("StalledLot");
        if (same(job,lot,ticket,rec)) {
            rec.putLong("Finished",now);
            rec.putInt("Actual",actual);
        }
        var trace=existing(job);
        if (same(job,lot,ticket,trace) && !trace.contains("Verified")) {
            trace.putLong("Verified",now);
            trace.putString("Received",lot.getString("Key")+" "+lot.getString("Recipe")+" 实收 "+actual);
        }
    }

    static String report(CompoundTag job) {
        var trace=existing(job);
        var text=new StringJoiner("\n");
        if (!trace.isEmpty()) {
            if (!trace.getString("Route").isBlank()) text.add("倒查路线 "+trace.getString("Route"));
            if (!trace.getString("First").equals(trace.getString("Advice"))) text.add("首次排查 "+trace.getString("First"));
            if (!trace.contains("Resume") && job.getBoolean("Active") && trace.contains("Fallback"))
                text.add("备选（未领料） "+trace.getString("Fallback"));
            if (trace.contains("Resume")) {
                text.add("此前 "+trace.getString("Advice")+"。原单重新选定 "+trace.getString("Resume")
                        +(trace.contains("Verified")?"，"+trace.getString("Received"):"，等待实收"));
            } else {
                text.add((job.getBoolean("Active")?"复查建议 ":"上次排查 ")+trace.getString("Advice"));
            }
        }
        var rec=job.getCompound("StalledLot");
        if (rec.hasUUID("Order") && job.hasUUID("Id") && job.getUUID("Id").equals(rec.getUUID("Order"))) {
            String result=rec.contains("Finished")?"同批完工，实收 "+rec.getInt("Actual"):
                    rec.contains("Moved")?"原批恢复推进至 "+rec.getInt("Reached")+" 刻":
                    rec.getString("Issue")+"，保留原批复查，勿重复投料";
            text.add(BlockPos.of(rec.getLong("At")).toShortString()+" 原批在 "+rec.getInt("Progress")+" 刻中断，"
                    +rec.getString("First")+" → "+result);
        }
        return text.toString();
    }
}
