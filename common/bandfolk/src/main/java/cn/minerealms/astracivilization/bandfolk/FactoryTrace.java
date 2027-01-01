package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import java.util.function.Predicate;
import java.util.function.LongFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Counterfactual diagnosis after a rejected bid. No inventory or executable
 * lot is returned. Siblings debit one private copy of the authorised survey.
 * Incompatible recipes compete as separate explanations. */
final class FactoryTrace {
    record Stock(ItemStack sample,int free,String source) {
        Stock(ItemStack sample,int free) {this(sample,free,"");}
    }
    record Input(int count,ItemStack[] variants,Predicate<ItemStack> accepts) {
        String label() {
            return variants.length==0?"配方标签原料":variants[0].getHoverName().getString()
                    +(variants.length>1?"（或同标签原料）":"");
        }
    }
    record Rule(String id,int yield,int ticks,long voltage,long rate,List<Input> inputs,List<Input> fixed) {}
    record Site(String name,Rule rule,Map<String,String> faults,LongFunction<String> supply,Predicate<ItemStack> inlet) {
        Site(String name,Rule rule,Map<String,String> faults) {this(name,rule,faults,null,null);}
    }
    private record Sample(Site site,ItemStack stack) {}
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
        final List<Sample> samples=new ArrayList<>();
        final List<Site> stages=new ArrayList<>();
        final List<String> chain=new ArrayList<>();
        final Map<String,String> faults=new LinkedHashMap<>();
        // Dependencies are appended before their consumer. Only the
        // leaves that have no outstanding material request can start.
        final List<Site> ready=new ArrayList<>();
        int runs,used;
        long ticks,eu;
        boolean verifiedMix;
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
            for (var sample:child.samples) if (samples.size()<12) samples.add(sample);
            for (var site:child.stages) if (stages.size()<MAX_STEPS) stages.add(site);
            for (var leaf:child.ready) if (ready.size()<MAX_STEPS) ready.add(leaf);
            verifiedMix|=child.verifiedMix;
            used+=child.used;
            score+=child.score;
            runs+=child.runs;
            ticks=saturatedAdd(ticks,child.ticks);
            eu=saturatedAdd(eu,child.eu);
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

    /**
     * Dry run of a capacitated matching problem. The recipe's original order
     * is retained in the answer because the physical ports check it again.
     * Augment only on shortages. A visit limit discards the entire speculative
     * assignment and lets the old conservative planner handle this recipe.
     */
    static final class Allocation {
        @FunctionalInterface interface Accept { boolean test(int role,int slot); }
        private final int[] free;
        private final int[][] taken;
        private final BitSet[] choices;
        private int budget=4096;
        private Allocation(int[] pool,int[] wanted,Accept accepts) {
            free=pool.clone();
            taken=new int[wanted.length][pool.length];
            choices=new BitSet[wanted.length];
            for (int r=0;r<wanted.length;r++) {
                choices[r]=new BitSet();
                for(int s=0;s<pool.length;s++) if (free[s]>0 && accepts.test(r,s)) choices[r].set(s);
            }
        }
        static int[][] tryPlan(int[] pool,int[] wanted,Accept accepts) {
            if (wanted.length<2 || wanted.length>7 || pool.length<2 || pool.length>128) return null;
            for (int n:wanted) if (n<=0 || n>16777216) return null;
            var a=new Allocation(pool,wanted,accepts);
            for (int r=0;r<wanted.length;r++) {
                int n=wanted[r];
                while (n>0) {
                    int moved=a.move(r,n,0);
                    if (a.budget<=0 || moved==0) return null;
                    n-=moved;
                }
            }
            return a.taken;
        }
        private int move(int role,int request,int seen) {
            if ((seen&(1<<role))!=0 || --budget<=0) return 0;
            var allowed=choices[role];
            for (int i=allowed.nextSetBit(0);i>=0;i=allowed.nextSetBit(i+1)) {
                if (--budget<=0) return 0;
                if (free[i]<=0) continue;
                int n=Math.min(free[i],request);
                taken[role][i]+=n;
                free[i]-=n;
                return n;
            }
            for (int i=allowed.nextSetBit(0);i>=0;i=allowed.nextSetBit(i+1)) {
                for (int r=0;r<taken.length;r++) {
                    if (--budget<=0) return 0;
                    if (r==role || taken[r][i]<=0) continue;
                    int n=move(r,Math.min(taken[r][i],request),seen|(1<<role));
                    if (n>0) {
                        taken[r][i]-=n;
                        taken[role][i]+=n;
                        return n;
                    }
                }
            }
            return 0;
        }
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
            route.ticks=(long)runs*Math.max(1,r.ticks);
            route.eu=(long)Math.min(Long.MAX_VALUE,(double)route.ticks*Math.max(0,r.rate));
            route.stages.add(site);
            route.score=Math.min(4,((double)r.ticks+r.rate/64.0)*runs/1200);
            for (var fault:site.faults.entrySet()) {
                route.faults.put(fault.getKey()+"/"+site.name,site.name+" "+fault.getValue());
                route.score+=fault.getKey().equals("Build")?25:5;
            }
            boolean invalid=false;
            var assignment=r.inputs.size()>1 ? Allocation.tryPlan(source,r.inputs.stream()
                    .mapToInt(in->in.count*runs).toArray(),(role,slot)->matches(r.inputs.get(role),slot)):null;
            if (assignment!=null) route.verifiedMix=true;
            int role=-1;
            for (var input:r.inputs) {
                role++;
                if (input.count<1 || input.count>64) {invalid=true;break;}
                int need=input.count*runs;
                for (int i=0;i<route.free.length && need>0;i++) {
                    if (route.free[i]<=0 || !matches(input,i)) continue;
                    int take=assignment!=null?assignment[role][i]:Math.min(need,route.free[i]);
                    if (take>0 && site.inlet!=null && route.samples.size()<12)
                        route.samples.add(new Sample(site,stock.get(i).sample));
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
                    route.faults.put("Need/"+site.name+"/"+r.id+"/"+role,
                            site.name+" 补 "+input.label()+" ×"+need);
                    route.score+=100.0*need/(input.count*runs)+Math.min(40,need);
                }
            }
            if (invalid) continue;
            if (route.chain.isEmpty() && route.faults.isEmpty() && route.used>0) route.ready.add(site);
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

    // First use the already read slots, controls and circuit. Only probe
    // a real, stocked specimen through an otherwise free registered face.
    // The handlers receive copies with simulate=true. A rejection applies
    // to this variant and face, never to every member of an ingredient tag.
    // Price a field check in observed neighbour/permission probes. Rechecking
    // both sides of a suspected common cut answers three questions at once.
    // Unvisited branches age ahead of repeated walks, even after a reload.
    private static double probeCost(Site site,CompoundTag history,CompoundTag trace,long now) {
        var old=history.getCompound(site.name);
        long age=now-old.getLong("When");
        boolean known=age>=0 && age<=600 && old.getString("Recipe").equals(site.rule.id);
        int cost=known?Math.max(1,Math.min(128,old.getInt("Probes"))):12;
        int benefit=1;
        var retest=trace.getCompound("Retest");
        if (site.supply instanceof FactoryEvidence.Grid g && trace.contains("Predictions"))
            benefit+=FactoryExperiment.attention(trace,g.consumer().asLong(),now);
        else if (site.supply instanceof FactoryEvidence.Grid grid && retest.contains("Stop") && !retest.contains("Verified")
                && (grid.consumer().asLong()==retest.getLong("A") || grid.consumer().asLong()==retest.getLong("B")))
            benefit+=2;
        return cost/(double)benefit-(known?Math.min(120,age/2):history.isEmpty()?0:128);
    }

    private String check(Route route,CompoundTag trace,long now,boolean surveyed) {
        var evidence=new FactoryEvidence();
        var excluded=new StringJoiner("、");
        var root=route.stages.get(0);
        if (root.inlet!=null) {
            if (!root.faults.containsKey("Power")) excluded.add("启动储能不足");
            if (!root.faults.containsKey("Switch")) excluded.add("开关关闭");
            if (!root.faults.containsKey("Output")) excluded.add("物品输出占用");
            if (!root.rule.fixed.isEmpty() && !root.faults.containsKey("Fixed")) excluded.add("固定输入错误");
        }
        if (surveyed && route.grounded()) excluded.add("本路线账面缺料");
        int tests=0,accepted=0;
        var tried=new ArrayList<Sample>();
        if (surveyed) for (var sample:route.samples) {
            var site=sample.site;
            if (site.faults.containsKey("Input") || site.faults.containsKey("Busy") || site.faults.containsKey("Feed")) continue;
            if (tried.stream().anyMatch(s->s.site==site && ItemStack.matches(s.stack,sample.stack))) continue;
            if (tests>=6) break;
            tests++;
            tried.add(sample);
            if (site.inlet.test(sample.stack.copyWithCount(1))) accepted++;
            else route.faults.putIfAbsent("Filter/"+site.name,site.name+" 输入面试放拒收 "+sample.stack.getHoverName().getString());
        }
        // Deep checks run only for the selected route, never for the
        // dozens of speculative recipes visited during catalogue lookup.
        var low=new CompoundTag();
        var pending=new LinkedHashMap<String,Site>();
        for (var site:route.stages) {
            if (site.inlet!=null && !site.faults.containsKey("Build")) {
                for (String kind:List.of("Power","Switch","Busy","Input","Feed","Output","Fixed","Voltage")) {
                    String id=kind+"/"+site.name;
                    evidence.condition(id+"/"+site.rule.id,route.faults.getOrDefault(id,""),site.faults.containsKey(kind));
                }
            }
            if (surveyed) for (int i=0;i<site.rule.inputs.size();i++) {
                String id="Need/"+site.name+"/"+site.rule.id+"/"+i;
                evidence.condition(id,route.faults.getOrDefault(id,""),route.faults.containsKey(id));
            }
            if (!site.faults.containsKey("Power")) continue;
            if (site.supply!=null) pending.putIfAbsent(site.name,site);
            FactoryRecovery.low(trace,site.name,site.rule.id,now);
            low.putString(site.name,site.rule.id);
        }
        var history=trace.getCompound("WalkHistory");
        var costs=new CompoundTag();
        var ordered=new ArrayList<>(pending.values());
        ordered.sort(Comparator.comparingDouble(s->probeCost(s,history,trace,now)));
        int walks=0,probes=0;
        var sequence=new StringJoiner(" → ");
        for (var site:ordered) {
            if (walks>=4 || probes>=144) {
                if (history.contains(site.name)) costs.put(site.name,history.getCompound(site.name).copy());
                continue;
            }
            String detail=site.supply.apply(site.rule.voltage);
            if (site.supply instanceof FactoryEvidence.Grid grid) evidence.read(grid,site.rule.voltage,surveyed?stock:null);
            route.faults.computeIfPresent("Power/"+site.name,(key,text)->text+"，"+detail);
            int cost=site.supply instanceof FactoryEvidence.Grid power?power.effort():1;
            var row=new CompoundTag();
            row.putLong("When",now);
            row.putInt("Probes",cost);
            row.putString("Recipe",site.rule.id);
            costs.put(site.name,row);
            probes+=cost;
            walks++;
            sequence.add(site.name+"（"+cost+" 次）");
        }
        trace.put("WalkHistory",costs);
        trace.putString("InspectionOrder","先核对开关、槽位与电路，模拟试放 "+tests+" 项"
                +(walks==0?"":"，按复测价值和上次探查开销巡线 "+sequence)
                +(walks<pending.size()?"，余 "+(pending.size()-walks)+" 路下轮优先":""));
        evidence.save(trace,now);
        trace.put("Low",low);
        return (excluded.length()>0?root.name+" 可排除"+excluded+"。":"")
                +(accepted>0?"只读试放通过 "+accepted+" 项，合并入槽仍须复核。":"");
    }

    // Never propose a hypothetical purchase as a machine workaround. Keep a
    // second independent, stocked route only if it avoids a specific blocker.
    private static long saturatedAdd(long a,long b) {return Long.MAX_VALUE-a<b?Long.MAX_VALUE:a+b;}

    private void contrast(CompoundTag trace,Route chosen,int left,boolean surveyed) {
        Route backup=null;
        for (var candidate:proposals) {
            if (!surveyed || candidate==chosen || candidate.runs>left || !candidate.grounded()
                    || candidate.stages.get(0).name.equals(chosen.stages.get(0).name)
                    || candidate.faults.keySet().containsAll(chosen.faults.keySet()) && chosen.runs<=left) continue;
            if (backup==null || candidate.score<backup.score) backup=candidate;
        }
        var previous=trace.getCompound("Response");
        var verdict=new CompoundTag();
        verdict.putString("Route",chosen.origin);
        verdict.putLong("Measured",trace.getLong("ReadAt"));
        boolean hold=!surveyed || chosen.runs>left || !chosen.grounded();
        int waits=0;
        for (var id:chosen.faults.keySet()) if (id.startsWith("Busy/")) waits++;
        int fixes=chosen.faults.size()-waits;
        boolean alternate=backup!=null && backup.faults.isEmpty();
        String choice=!surveyed?"停单复核":alternate?"复查备线":hold?"停单补料或复核批次":fixes>0?"检修后复测":"等待复测";
        verdict.putString("Choice",choice);
        verdict.putInt("Checks",fixes);
        verdict.putInt("Waiting",waits);
        verdict.putLong("EU",chosen.eu);
        verdict.putLong("Ticks",chosen.ticks);
        String changed=previous.contains("Choice") && !previous.getString("Choice").equals(choice)
                ?"上次建议"+previous.getString("Choice")+"，现场变化后改为":"";
        String confidence=!surveyed?"仓储或设备未查全":limited?"候选未查全":chosen.verifiedMix?"多原料已分配试算":"仅按本轮清查";
        String summary=changed+choice+"（"+confidence+"）。原线 "+chosen.runs+" 批、基础 "+chosen.ticks+" 刻 / "+chosen.eu
                +" EU。检修需复查 "+fixes+" 项，等候占用 "+waits+" 处"
                +(fixes>0?"，仅等待无法确认排障":"，释放后须重查输入")
                +"。停单不再领料，交期未定。"
                +(backup==null?"未核实可替代线":"备线 "+backup.runs+" 批、基础 "+backup.ticks+" 刻 / "+backup.eu
                    +" EU，另有 "+backup.faults.size()+" 项待查，换线前复查授权、库存与仓口");
        verdict.putString("Summary",shorten(summary,420));
        trace.put("Response",verdict);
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
        trace.remove("Investigation");
        trace.remove("InspectionOrder");
        trace.remove("Prerequisites");
        trace.remove("Checks");
        trace.remove("Findings");
        trace.remove("Cascade");
        trace.remove("CommonStop");
        if (route!=null) {
            // An unread warehouse cannot disprove a measured machine fault
            // or support a negative inventory conclusion.
            if (!unknown.isEmpty()) route.faults.keySet().removeIf(k->k.startsWith("Need/"));
            String checks=check(route,trace,now,unknown.isEmpty());
            if (!trace.getCompound("Low").isEmpty()) {
                trace.put("Outage",trace.getCompound("Low").copy());
                trace.putLong("OutageAt",now);
            }
            if (!checks.isBlank()) trace.putString("Checks",shorten(checks,200));
            trace.putLong("ReadAt",now);
            contrast(trace,route,left,unknown.isEmpty());
            if (unknown.isEmpty() && route.stages.size()>1 && !route.ready.isEmpty()) {
                var leaves=new LinkedHashSet<String>();
                for (var leaf:route.ready) {
                    if (!route.faults.containsKey("Filter/"+leaf.name) && leaf.inlet!=null)
                        leaves.add(leaf.name);
                }
                if (!leaves.isEmpty()) {
                    String action=route.grounded() && route.runs<=left?"优先复核":"只清点，不领料";
                    trace.putString("Prerequisites",shorten("独立前置 "+String.join("、",leaves)
                            +"，"+action+"。逐批实收后再合流，复查 "+route.stages.get(0).name,240));
                }
            }
            if (unknown.isEmpty()) {
                trace.putInt("Compared",proposals.size());
            }
            investigate(trace,route,now);
        } else {
            trace.remove("Low");
            trace.remove("Outage");
            trace.remove("Affected");
            trace.remove("Evidence");
            trace.remove("WalkHistory");
            trace.remove("LastOption");
            trace.remove("Response");
            trace.remove("Measured");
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

    // Separate concurrent failures. A cause disappearing from one site
    // cannot be credited as a repair on another site or a changed recipe.
    private static void investigate(CompoundTag trace,Route route,long now) {
        var stages=new LinkedHashSet<String>();
        var facts=new CompoundTag();
        String first="";
        int best=Integer.MAX_VALUE;
        for (var fault:route.faults.entrySet()) {
            String key=fault.getKey();
            int split=key.indexOf('/');
            String type=key.substring(0,split);
            int priority=switch(type) {
                case "Build","Voltage","Input","Fixed","Filter" -> 1;
                case "Busy","Feed","Output" -> 2;
                case "Switch" -> 3;
                case "Power" -> 4;
                default -> 5;
            };
            if (best>priority) {best=priority;first=fault.getValue();}
            if (facts.size()<16) facts.putString(shorten(key,192),shorten(fault.getValue(),140));
            if (type.equals("Power")) stages.add(key.substring(split+1));
        }
        String reason=trace.getString("InspectionOrder")+"。"+(route.verifiedMix?"已试算各输入的独立份额。":"");
        if (!first.isEmpty()) reason+="先查 "+first+"。";
        if (stages.size()>1) reason+=stages.size()+" 处储能不足，逐台复测入电和实际推进。";
        else if (stages.size()==1) reason+="按输入面、供电线路、电源和燃料顺序检查。";
        if (route.origin!=null) trace.putString("LastOption",route.origin);
        trace.put("Evidence",facts);
        trace.putLong("Measured",now);
        if (!reason.isEmpty()) trace.putString("Investigation",shorten(reason,360));
    }

    private static String shorten(String s,int limit) {
        return s.length()>limit?s.substring(0,limit-1)+"…":s;
    }

    private static CompoundTag existing(CompoundTag job) {
        var trace=job.getCompound("FactoryTrace");
        return job.hasUUID("Id") && trace.hasUUID("Order") && job.getUUID("Id").equals(trace.getUUID("Order"))
                ?trace:new CompoundTag();
    }

    // A recent failed start is a tie breaker among actual, already
    // admissible bids. A sufficient buffer or fresh inflow cancels the
    // penalty. The survey is never converted into a withdrawal or a lot.
    static int outageRisk(CompoundTag job,String key,BlockPos at,String recipe,long now,
                          long stored,long recent,long rate,int ticks) {
        if (recent>0 || rate<=0 || ticks<=0 || stored<0 || stored/rate>=ticks || !job.contains("FactoryTrace")) return 0;
        var trace=existing(job);
        if (trace.contains("Affected")) {
            if (!FactoryRecovery.recent(trace,key+" "+at.toShortString(),recipe,now)) return 0;
        } else if (trace.contains("PowerReceived") || now<trace.getLong("OutageAt")
                || now-trace.getLong("OutageAt")>600 || !recipe.equals(trace.getCompound("Outage")
                .getString(key+" "+at.toShortString()))) return 0;
        var shared=trace.getCompound(trace.contains("CommonStop")?"CommonStop":"Cascade");
        long age=now-shared.getLong("When");
        boolean upstream=(shared.contains("Source") || shared.contains("Stop")) && age>=0 && age<=600
                && (shared.getLong("A")==at.asLong() || shared.getLong("B")==at.asLong());
        int branch=FactoryExperiment.attention(trace,at.asLong(),now);
        return (int)Math.min(300,(branch>=5?210L:branch>=4?160L:branch==3?120L:upstream?80L:20L)+ticks-stored/rate);
    }

    static void resumed(CompoundTag job,CompoundTag lot,long now) {
        job.remove("InboundWait");
        var trace=existing(job);
        if (trace.isEmpty() || !lot.contains("Recipe")) return;
        // An intermediate receipt only verifies its own step. Keep waiting
        // for the affected recipe, possibly at a different authorised port.
        var outage=trace.getCompound("Outage");
        String name=lot.getString("Key")+" "+BlockPos.of(lot.getLong("At")).toShortString();
        if (!trace.contains("PowerReceived") && !trace.hasUUID("PowerTicket")) {
            for (var site:outage.getAllKeys()) {
                if (!outage.getString(site).equals(lot.getString("Recipe"))) continue;
                trace.putString("PowerStep",lot.getString("Recipe"));
                trace.putLong("PowerAt",lot.getLong("At"));
                trace.putString("PowerPlan",outage.contains(name)?name+" 原机复查":site+" → "+name+" 换用已登记机台");
                break;
            }
        }
        if (trace.hasUUID("Ticket")) return;
        trace.putString("Resume",lot.getString("Key")+" "+lot.getString("Recipe"));
        trace.putLong("ResumedAt",now);
        trace.putLong("At",lot.getLong("At"));
        trace.putString("Recipe",lot.getString("Recipe"));
    }

    static void armed(CompoundTag job,CompoundTag lot,UUID ticket) {
        var trace=existing(job);
        FactoryDetour.armed(job,lot,ticket);
        FactoryRecovery.armed(trace,lot,ticket);
        if (trace.contains("PowerStep") && !trace.hasUUID("PowerTicket") && lot.getLong("At")==trace.getLong("PowerAt")
                && lot.getString("Recipe").equals(trace.getString("PowerStep"))) trace.putUUID("PowerTicket",ticket);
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
            int blockers=(enabled?0:1)+(low?1:0)+(waiting.isBlank()?0:1);
            long ticks=Math.max(0,lot.getInt("BaseTime")-progress);
            rec.putString("Response","原机剩余基础约 "+ticks+" 刻 / "+(long)Math.min(Long.MAX_VALUE,(double)ticks*lot.getLong("EU"))
                    +" EU，已等 "+Math.max(0,now-rec.getLong("Since"))+" 刻。"
                    +(enabled?"":"手动停机须由玩家核对。")+(low?"复查供电和储能。":"")
                    +(blockers>1?"仅消除一项还需复核其他条件。":"")
                    +"换线需先取得本票实物，停单保留已投料");
            rec.putString("Issue",issues.toString());
            if (!rec.contains("First")) rec.putString("First",issues.toString());
            rec.putInt("Last",progress);
        } else if (same && !rec.contains("Moved") && enabled && working && progress>rec.getInt("Last")) {
            rec.putLong("Moved",now);
            rec.putInt("Reached",progress);
        } else if (same && !rec.contains("Moved")) {
            rec.putInt("Last",progress);
            rec.putString("Issue",enabled && energy>=0 && !low?"开关已启、启动储能达标，尚未看到进度增加":"尚未看到进度增加");
        }
    }

    static void recheckPower(CompoundTag job,CompoundTag lot,UUID ticket,long now,long stored,
                             java.util.function.Supplier<String> inspect) {
        var rec=job.getCompound("StalledLot");
        if (!same(job,lot,ticket,rec) || rec.contains("Moved") || rec.contains("Finished")) return;
        if (stored<0 || stored>=lot.getLong("EU")) {
            rec.remove("PowerCheck");
            return;
        }
        if (rec.contains("PowerCheck") && now>=rec.getLong("PowerRead") && now-rec.getLong("PowerRead")<60) return;
        rec.putString("PowerCheck",shorten(inspect.get(),320));
        rec.putLong("PowerRead",now);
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
        // A completed chance roll can have no product. Close the stall
        // without crediting a successful receipt or clearing other risks.
        if (actual<=0) return;
        var detour=job.getCompound("Diversion");
        if (lot.getBoolean("Redirected") && same(job,lot,ticket,detour) && !detour.contains("Actual")) {
            detour.putInt("Actual",actual);
            detour.putLong("ReceivedAt",now);
            job.putString("Alternatives",detour.getString("Decision")+"。改道同票实收 "+actual+"，原机仍待复查");
        }
        var trace=existing(job);
        FactoryRecovery.received(trace,lot,ticket,actual);
        if (trace.hasUUID("PowerTicket") && ticket.equals(trace.getUUID("PowerTicket"))
                && lot.getLong("At")==trace.getLong("PowerAt") && lot.getString("Recipe").equals(trace.getString("PowerStep"))
                && !trace.contains("PowerReceived")) {
            trace.putInt("PowerReceived",actual);
            trace.putLong("PowerVerifiedAt",now);
        }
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
            if (!trace.contains("Resume") && job.getBoolean("Active") && trace.contains("Checks"))
                text.add("现场核验 "+trace.getString("Checks"));
            if (!trace.contains("Resume") && job.getBoolean("Active") && trace.contains("Investigation"))
                text.add("逐项复查 "+trace.getString("Investigation"));
            if (!trace.contains("Resume") && job.getBoolean("Active") && !trace.getString("Findings").isBlank())
                text.add("因果核验 "+trace.getString("Findings"));
            if (!trace.contains("Resume") && job.getBoolean("Active") && trace.contains("Response"))
                text.add("处置推演 "+trace.getCompound("Response").getString("Summary"));
            if (!trace.contains("Resume") && job.getBoolean("Active") && trace.contains("Fallback"))
                text.add("备选（未领料） "+trace.getString("Fallback"));
            if (!trace.contains("Resume") && job.getBoolean("Active") && trace.contains("Prerequisites"))
                text.add(trace.getString("Prerequisites"));
            var retest=trace.getCompound("Retest");
            if (trace.contains("Predictions")) {
                String summary=FactoryExperiment.describe(trace);
                if (!summary.isEmpty()) text.add("分支验证 "+summary);
            } else if (retest.contains("Stop")) {
                int seen=(retest.contains("First")?1:0)+(retest.contains("Second")?1:0);
                int receiving=(retest.getBoolean("First")?1:0)+(retest.getBoolean("Second")?1:0);
                text.add("共因复查 "+(retest.contains("Verified")?"同处阻断已解除，两端均见入电，仍须核对各批产物":
                        "原阻断解除证据 "+seen+"/2，已见入电 "+receiving+"/2，未核实两端恢复"));
            }
            if (!trace.getList("Affected",10).isEmpty()) text.add("分工序签收 "+FactoryRecovery.describe(trace));
            else if (trace.contains("PowerPlan")) text.add("缺电工序 "+trace.getString("PowerPlan")
                    +(trace.contains("PowerReceived")?"，同票实收 "+trace.getInt("PowerReceived"):"，待核验实收"));
            if (trace.contains("Resume")) {
                text.add("此前 "+trace.getString("Advice")+"。原单重新选定 "+trace.getString("Resume")
                        +(trace.contains("Verified")?"，"+trace.getString("Received"):"，等待实收"));
            } else {
                text.add((job.getBoolean("Active")?"复查建议 ":"上次排查 ")+trace.getString("Advice"));
            }
        }
        var rec=job.getCompound("StalledLot");
        if (rec.hasUUID("Order") && job.hasUUID("Id") && job.getUUID("Id").equals(rec.getUUID("Order"))) {
            String result=rec.contains("Finished")?(rec.getInt("Actual")>0?"同批完工，实收 "+rec.getInt("Actual"):"同批已结束，未见目标物品"):
                    rec.contains("Moved")?"原批恢复推进至 "+rec.getInt("Reached")+" 刻":
                    rec.getString("Issue")+(rec.contains("PowerCheck")?"，"+rec.getString("PowerCheck"):"")
                            +"，保留原批复查，勿重复投料";
            text.add(BlockPos.of(rec.getLong("At")).toShortString()+" 原批在 "+rec.getInt("Progress")+" 刻中断，"
                    +rec.getString("First")+" → "+result);
            if (!rec.contains("Finished") && !rec.contains("Moved") && rec.contains("Response"))
                text.add("停线推演 "+rec.getString("Response"));
            if (rec.contains("Balance")) text.add("在机核账 "+rec.getString("Balance"));
            if (rec.contains("Onward")) text.add(rec.getString("Onward"));
        }
        return text.toString();
    }
}
