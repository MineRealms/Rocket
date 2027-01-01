package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcRehearsal;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/** Compose verified demonstrations by material flow. The preview and the order
 * planner use the same per-cycle quantities. Neither creates a stock entry. */
final class LessonPlan {
    private record Step(ObservedLine.Match match,String key,String recipe,Map<String,Integer> inputs,
                        String product,int units) {
        boolean analogy() {return !recipe.equals(match.example().getString("Recipe"));}
        boolean measured() {return LessonPorts.recorded(match.course(),match.source());}

        CompoundTag debit(ServerLevel l) {
            var out=new CompoundTag();
            inputs.forEach((id,n)->out.putInt(material(l,id),n));
            return out;
        }
    }

    private static String material(ServerLevel l,String id) {
        return WitnessGT.material(l,new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id))));
    }

    private static Step step(ServerLevel l,Band b,ObservedLine.Match match,String key,String recipe,String output) {
        if (match==null || NpcRehearsal.confidence(match.course(),key+"/"+recipe,l.getGameTime())<=0) return null;
        var example=match.example();
        Map<String,Integer> inputs=new TreeMap<>();
        int units;
        if (recipe.equals(example.getString("Recipe"))) {
            inputs.putAll(ObservedLine.debit(example));
            units=example.getInt("Amount");
            if (output==null) output=example.getString("Made");
        } else {
            var live=WitnessGT.pattern(l,b,key,recipe);
            if (live==null) return null;
            for (int i=0;i<live.inputs().size();i++) inputs.merge(live.itemIds().get(i),live.inputs().get(i).count(),Integer::sum);
            units=live.product().count();
            if (output==null) output=WitnessGT.product(l,b,key,recipe);
        }
        if (units<=0) return null;
        if (LessonRecipe.returnsStock(example)) {
            if (!output.equals(example.getString("Made")) || !LessonRecipe.fits(l,b,key,example)) return null;
        } else if (!WitnessGT.matches(l,b,key,recipe,inputs,output,units)) return null;
        return new Step(match,key,recipe,inputs,output,units);
    }

    // The loader has already rechecked every receipt, port, recipe and order.
    // Spend earlier outputs once, before crediting later outputs. Independent
    // courses must have the same teacher, worker and still-authorized team.
    static double continuation(ServerLevel l,Band b,HandEntity h,String key,String recipe,ListTag history,
                               CompoundTag planned,boolean includeBase) {
        if (history.isEmpty() || history.size()>SignedHistory.CAP || !h.getPersistentData().contains(ObservedLine.KEY)) return 0;
        var courses=ObservedLine.verified(l,h,b);
        var next=step(l,b,ObservedLine.find(l,b,courses,key,recipe,true,null),key,recipe,null);
        if (next==null || !planned.getCompound("Debit").equals(next.debit(l))) return 0;
        var left=new HashMap<String,Long>();
        var need=planned.getCompound("Debit");
        var tickets=new HashSet<UUID>();
        long end=0;
        for (int i=0;i<history.size();i++) {
            var prior=history.getCompound(i);
            if (!prior.hasUUID("Ticket") || !tickets.add(prior.getUUID("Ticket"))
                    || !prior.contains("Start") || prior.getLong("Start")<end
                    || prior.getLong("End")<prior.getLong("Start") || prior.getLong("End")>l.getGameTime()
                    || prior.getInt("Actual")<=0 || prior.getInt("Amount")!=prior.getInt("Actual")) return 0;
            end=prior.getLong("End");
            var debit=prior.getCompound("Debit");
            for (var part:debit.getAllKeys()) {
                int used=debit.getInt(part);
                if (used<=0) return 0;
                left.computeIfPresent(part,(id,n)->Math.max(0L,n-used));
            }
            var made=prior.getString("Made");
            if (!need.contains(made)) continue;
            String source=prior.getString("Key"),method=prior.getString("Recipe");
            var match=ObservedLine.find(l,b,courses,source,method,false,next.match.teacher());
            var previous=step(l,b,match,source,method,null);
            if (previous==null
                    || previous.units!=prior.getInt("Actual") || !made.equals(material(l,previous.product))
                    || !previous.debit(l).equals(debit)) continue;
            left.merge(made,(long)previous.units,Long::sum);
        }
        int links=0;
        for (var id:need.getAllKeys()) if (left.getOrDefault(id,0L)>=need.getInt(id)) links++;
        if (links==0) return 0;
        double base=includeBase?next.match.score()*NpcRehearsal.confidence(next.match.course(),key+"/"+recipe,l.getGameTime()):0;
        return base-Math.min(6,2+links*2);
    }

    private final ServerLevel level;
    private final Band band;
    private final HandEntity worker;
    private final List<String> sites=new ArrayList<>();
    private final List<CompoundTag> courses;
    private final Map<String,List<Step>> methods=new HashMap<>();
    private final Map<Step,Long> capacities=new IdentityHashMap<>();
    private final Set<UUID> teachers=new LinkedHashSet<>();
    private final Map<String,Integer> stock=new HashMap<>();
    private final Map<ObservedLine.Form,List<String>> stockedForms=new HashMap<>();
    private final Set<String> blocked=new LinkedHashSet<>();
    private int lookups=128,branches=384,compared;
    private boolean limited;

    private LessonPlan(ServerLevel level,Band band,HandEntity hand) {
        this.level=level;
        this.band=band;
        this.worker=hand;
        courses=ObservedLine.verified(level,hand,band);
        for (var course:courses) teachers.add(course.getUUID("Teacher"));
        if (courses.isEmpty()) return;
        for (var key:WitnessGT.machines(band)) {
            var mill=WitnessGT.machine(level,band,key);
            if (mill==null) continue;
            if (WitnessGT.idle(level,band,key,mill)) sites.add(key);
            else if (WitnessGT.ready(level,band,key,mill) && blocked.size()<4)
                blocked.add(key+" 输出占用，请核对归属后取净");
        }
    }

    // One set of verified examples per survey. Compare all teachers
    // separately, so a stronger unrelated lesson cannot hide a usable parent.
    private List<Step> choices(String output) {
        if (methods.containsKey(output)) return methods.get(output);
        var options=new ArrayList<Step>();
        methods.put(output,options);
        var machines=WitnessGT.machines(band);
        for (var course:courses) {
            var tried=new HashSet<String>();
            for (var raw:LessonVariant.methods(course)) {
                var op=(CompoundTag)raw;
                String key=op.getString("Key"),recipe=op.getString("Recipe");
                if (!LessonPorts.recorded(course,key) || !output.equals(op.getString("Made"))
                        || !tried.add(key+"/"+recipe+"/"+op.getCompound("Debit"))) continue;
                var w=new CrewOrder(level,worker,band);
                for (var dest:machines) {
                    if (--lookups<0) {limited=true;return options;}
                    if (courses.stream().anyMatch(c->NpcRehearsal.confidence(c,dest+"/"+recipe,w.now)==0)) continue;
                    var match=ObservedLine.portMatch(w,course,op,dest,true);
                    if (match==null) {
                        if (key.equals(dest) && blocked.size()<4) {
                            var fault=LessonPorts.unavailable(w,key,op,LessonPorts.evidence(course,op));
                            if (!fault.isEmpty()) blocked.add(key+" "+fault);
                        }
                        continue;
                    }
                    var step=new Step(match,dest,recipe,ObservedLine.debit(op),output,op.getInt("Amount"));
                    capacities.put(step,LessonPorts.capacity(w,dest,LessonPorts.evidence(course,op)));
                    options.add(step);
                }
            }
        }
        for (var key:sites) for (var recipe:WitnessGT.producing(level,band,key,output)) {
            for (var teacher:teachers) {
                if (--lookups<0) {limited=true;return options;}
                var match=ObservedLine.find(level,band,courses,key,recipe,true,teacher);
                var option=step(level,band,match,key,recipe,output);
                if (option!=null) alternatives(option,options);
                if (limited) return options;
            }
        }
        options.sort(Comparator.comparingDouble(this::score));
        // Dry alternatives share stock. Distinct measured cells each bring
        // their own finite supply, even when the solid conversion is identical.
        record Conversion(UUID teacher,Map<String,Integer> inputs,int units,CompoundTag tools,CompoundTag side,String cell) {}
        var seen=new HashSet<Conversion>();
        options.removeIf(option->!seen.add(new Conversion(option.match.teacher(),option.inputs,option.units,
                option.match.example().getCompound("Retained"),option.match.example().getCompound("Byproducts"),
                option.measured()?site(option)+"/"+option.recipe:"")));
        return options;
    }

    private static ObservedLine.Form form(String item) {
        return WitnessGT.form(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(item))),1);
    }

    // GT may list another mod's nugget first. A shared material and form
    // only nominate a substitute. The installed recipe must accept that
    // exact allocation (including all other inputs) and the inlet must fit.
    private void alternatives(Step original,List<Step> options) {
        if (LessonRecipe.returnsStock(original.match.example())) {
            options.add(original);
            return;
        }
        var substitutions=new ArrayList<Map<String,Integer>>();
        substitutions.add(original.inputs);
        for (var part:original.inputs.entrySet()) {
            var type=form(part.getKey());
            if (type==null) continue;
            int size=substitutions.size();
            for (var id:stockedForms.getOrDefault(type,List.of())) {
                if (original.inputs.containsKey(id)) continue;
                for (int i=0;i<size;i++) {
                    if (--lookups<0) {limited=true;return;}
                    var inputs=new TreeMap<>(substitutions.get(i));
                    if (inputs.containsKey(id)) continue;
                    inputs.put(id,inputs.remove(part.getKey()));
                    if (WitnessGT.matches(level,band,original.key,original.recipe,inputs,original.product,original.units))
                        substitutions.add(inputs);
                }
            }
        }
        for (var inputs:substitutions) {
            if (!WitnessGT.accepts(level,band,original.key,inputs)) continue;
            options.add(new Step(original.match,original.key,original.recipe,inputs,original.product,original.units));
        }
    }

    private double score(Step step) {
        return step.match.score()*NpcRehearsal.confidence(step.match.course(),step.key+"/"+step.recipe,level.getGameTime());
    }

    private interface Task {}
    private record Need(String id,int amount,List<String> path) implements Task {}
    private record Batch(Step step,int runs,int extra) implements Task {
        String describe() {
            var actions=step.match.course().getCompound("Preparation").getCompound(step.match.source());
            return (step.match.course().contains(LessonVariant.KEY)?"换型 ":step.analogy()?"类推 ":"")
                    +(step.match.source().equals(step.key)?"":"换机 ")
                    +step.key+" "+runs+" 批 "+step.product+" ×"+(runs*step.units)+(extra>0?"，余 "+extra:"")
                    +(LessonRecipe.returnsStock(step.match.example())?"，按票核对退库":"")
                    +LessonPorts.describe(LessonPorts.evidence(step.match.course(),step.match.example()),runs)
                    +(actions.getBoolean("Cleared")?"，输出已空，跳过清理":"")
                    +(actions.getBoolean("Circuit")?"，电路已符，跳过调机":"");
        }
    }

    private static final class Route {
        final Deque<Task> pending=new ArrayDeque<>();
        final List<Batch> batches=new ArrayList<>();
        final Map<String,Integer> used=new TreeMap<>(),surplus=new HashMap<>(),missing=new TreeMap<>();
        final Map<String,Integer> fixtures=new TreeMap<>(),side=new TreeMap<>();
        final Map<Long,Integer> cycles=new HashMap<>();
        final Map<Long,String> media=new HashMap<>();
        UUID teacher;
        int total,unfilled;
        boolean split,distributed;
        double score;

        Route(String item,int n) {pending.push(new Need(item,n,List.of()));}
        Route(Route from) {
            pending.addAll(from.pending);
            batches.addAll(from.batches);
            used.putAll(from.used);
            fixtures.putAll(from.fixtures);
            cycles.putAll(from.cycles);
            media.putAll(from.media);
            side.putAll(from.side);
            surplus.putAll(from.surplus);
            missing.putAll(from.missing);
            teacher=from.teacher;
            split=from.split;
            distributed=from.distributed;
            total=from.total;
            score=from.score;
            unfilled=from.unfilled;
        }

        int reserve(String item,int quantity,int inventory) {
            int extra=Math.min(quantity,surplus.getOrDefault(item,0));
            if (extra>0) surplus.merge(item,-extra,Integer::sum);
            int free=inventory-used.getOrDefault(item,0)-fixtures.getOrDefault(item,0);
            int take=Math.min(quantity-extra,Math.max(0,free));
            if (take>0) used.merge(item,take,Integer::sum);
            return quantity-extra-take;
        }

        boolean betterThan(Route prior) {
            if (prior==null || unfilled!=prior.unfilled) return prior==null || unfilled<prior.unfilled;
            if (total!=prior.total) return total<prior.total;
            if (distributed!=prior.distributed) return !distributed;
            return split!=prior.split?!split:score<prior.score;
        }

        // Only diagnose an isolated raw-material deficit. If two steps
        // share a feeder, their combined shortage is not a per-step bill.
        private String refill(Batch batch) {
            var step=batch.step;
            var course=step.match.course();
            var taught=course.getCompound("Preparation").getCompound(step.match.source()).getCompound("Refilled");
            if (!taught.getBoolean(step.recipe) || course.contains(LessonVariant.KEY)) return "";
            int possible=batch.runs;
            for (var part:step.inputs.entrySet()) {
                String id=part.getKey();
                if (fixtures.containsKey(id) || batches.stream().anyMatch(other->other.step.product.equals(id)
                        || other!=batch && other.step.inputs.containsKey(id))) return "";
                possible=Math.min(possible,used.getOrDefault(id,0)/part.getValue());
            }
            if (possible==batch.runs) return "，原料齐，跳过补料";
            var gap=new TreeMap<String,Integer>();
            for (var part:step.inputs.entrySet()) {
                int needed=(possible+1)*part.getValue()-used.getOrDefault(part.getKey(),0);
                if (needed>0) gap.put(part.getKey(),needed);
            }
            return "，现有料够 "+possible+" 整批，接下一批只需补 "+gap;
        }

        String explain() {
            var sources=Collections.newSetFromMap(new IdentityHashMap<CompoundTag,Boolean>());
            var saved=new TreeMap<String,Integer>();
            var steps=new StringJoiner(" → ");
            for (var batch:batches) {
                var course=batch.step.match.course();
                steps.add(batch.describe()+refill(batch));
                if (sources.add(course)) for (var raw:LessonVariant.methods(course)) {
                    String made=((CompoundTag)raw).getString("Made");
                    if (used.containsKey(made)) saved.put(made,used.get(made));
                }
            }
            return "依据 "+sources.size()+" 次示范，合计 "+total+" 批。"
                    +(split?"按库存分批换料，每批沿用完整配方。":"")
                    +(distributed?"按预装介质和回收余量分到等效工位。":"")
                    +(used.isEmpty()?"":"可用 "+used+"。")
                    +(fixtures.isEmpty()?"":"全程复用，备齐后原数退库 "+fixtures+"。")
                    +(side.isEmpty()?"":"另收副产物退库 "+side+"。")
                    +(saved.isEmpty()?"":"已有中间件，跳过对应加工 "+saved+"。")
                    +(missing.isEmpty()?"":"待补或另行加工 "+missing+"。")+steps;
        }
    }

    private long site(Step step) {return band.workOrder.getCompound(step.key).getLong("At");}

    private long room(Route route,Step step) {
        long at=site(step);
        return route.media.getOrDefault(at,step.recipe).equals(step.recipe)
                ?capacities.getOrDefault(step,0L)-route.cycles.getOrDefault(at,0):0;
    }

    private boolean schedule(Route route,Step step,int runs,int extra,List<String> path,int limit) {
        if (runs<1 || runs>limit-route.total || step.inputs.values().stream().anyMatch(n->(long)n*runs>1_000_000)) return false;
        var example=step.match.example();
        if (step.measured()) {
            // An isolated cell can only repeat within its current measured
            // supply. Do not promise one tank to two different wet recipes.
            long free=room(route,step);
            if (runs>free) {
                if (blocked.size()<4) blocked.add(step.key+" 预装介质或回收空间仅够 "+free+" 批");
                return false;
            }
            route.media.put(site(step),step.recipe);
            route.cycles.merge(site(step),runs,Integer::sum);
        }
        for (var part:NpcRehearsal.items(example,"Retained").entrySet()) {
            String id=part.getKey();
            int prior=route.fixtures.getOrDefault(id,0);
            if (part.getValue()<=prior) continue;
            int free=stock.getOrDefault(id,0)-route.used.getOrDefault(id,0);
            int missing=part.getValue()-Math.max(prior,free);
            if (missing>0) {
                route.unfilled+=missing;
                route.missing.merge(id,missing,Integer::sum);
            }
            route.fixtures.put(id,part.getValue());
        }
        NpcRehearsal.items(example,"Byproducts").forEach((id,n)->route.side.merge(id,n*runs,Integer::sum));
        route.teacher=step.match.teacher();
        route.total+=runs;
        route.score+=score(step)*runs;
        route.pending.push(new Batch(step,runs,extra));
        for (var input:step.inputs.entrySet()) route.pending.push(new Need(input.getKey(),input.getValue()*runs,path));
        return true;
    }

    // If the demonstrated machine cannot finish a lot, divide whole cycles
    // among compatible cells. No fluid moves between them. Deduplication
    // above and route accounting both use the physical controller position.
    private void shareCells(Deque<Route> stack,Route route,List<Step> options,int amount,List<String> path,int limit) {
        record Bill(UUID teacher,String recipe,Map<String,Integer> inputs,int units) {}
        var groups=new LinkedHashMap<Bill,List<Step>>();
        for (var step:options) if (step.measured() && step.units<amount
                && (route.teacher==null || route.teacher.equals(step.match.teacher()))) {
            var bill=new Bill(step.match.teacher(),step.recipe,step.inputs,step.units);
            groups.computeIfAbsent(bill,k->new ArrayList<>()).add(step);
        }
        for (var group:groups.entrySet()) {
            int units=group.getKey().units;
            int runs=(amount-1)/units+1;
            var cells=group.getValue();
            if (cells.size()<2 || runs>limit-route.total || cells.stream().anyMatch(s->room(route,s)>=runs)) continue;
            int left=runs;
            var parts=new ArrayDeque<Batch>();
            for (var cell:cells) {
                int take=(int)Math.min(left,room(route,cell));
                if (take<=0) continue;
                left-=take;
                parts.push(new Batch(cell,take,left==0?runs*units-amount:0));
                if (left==0) break;
            }
            if (left>0) continue;
            var next=new Route(route);
            next.distributed=true;
            if (!parts.stream().allMatch(b->schedule(next,b.step,b.runs,b.extra,path,limit))) continue;
            if (--branches<0) {limited=true;return;}
            stack.push(next);
        }
    }

    // The teacher may have shown two different ways to make the same lot.
    // Try changing recipe BETWEEN cycles where the available ingredient
    // would run out. Avoid a branch per requested item on large orders.
    private void splitLots(Deque<Route> stack,Route route,List<Step> options,int amount,List<String> path,int limit) {
        int slots=24;
        for (int i=0;i<options.size();i++) {
            var a=options.get(i);
            int runs=(amount-1)/a.units+1;
            if (runs<2 || runs>limit) continue;
            for (int j=i+1;j<options.size();j++) {
                var b=options.get(j);
                if (a.units!=b.units || !a.match.teacher().equals(b.match.teacher())) continue;
                var parts=new TreeSet<>(a.inputs.keySet());
                parts.addAll(b.inputs.keySet());
                var splits=new TreeSet<Integer>();
                for (var id:parts) {
                    int first=a.inputs.getOrDefault(id,0),second=b.inputs.getOrDefault(id,0);
                    if (first==second) continue;
                    long free=stock.getOrDefault(id,0);
                    long extra=free-(long)Math.min(first,second)*runs;
                    int available=(int)(extra/Math.abs(first-second));
                    if (available>0 && available<runs) splits.add(first>second?available:runs-available);
                }
                for (int first:splits) {
                    if (slots--<=0) return;
                    var next=new Route(route);
                    next.split=true;
                    if (!schedule(next,b,runs-first,runs*a.units-amount,path,limit)
                            || !schedule(next,a,first,0,path,limit)) continue;
                    if (--branches<0) {limited=true;return;}
                    stack.push(next);
                }
            }
        }
    }

    // Branch on each conversion, including the siblings still waiting after it.
    // A completed batch credits only its surplus. A route that spends a scarce
    // ingredient a second time loses to one that can finish the whole order.
    private Route search(String item,int quantity,int limit) {
        for (String id:new TreeSet<>(stock.keySet())) if (stock.get(id)>0) {
            var type=form(id);
            if (type!=null) stockedForms.computeIfAbsent(type,ignored->new ArrayList<>()).add(id);
        }
        Route best=null;
        var stack=new ArrayDeque<Route>();
        stack.push(new Route(item,quantity));
        while (!stack.isEmpty() && !limited) {
            var route=stack.pop();
            while (!route.pending.isEmpty()) {
                var task=route.pending.pop();
                if (task instanceof Batch done) {
                    if (done.extra>0) route.surplus.merge(done.step.product,done.extra,Integer::sum);
                    route.batches.add(done);
                    continue;
                }
                var need=(Need)task;
                boolean root=need.path.isEmpty();
                if (need.path.contains(need.id)) {route=null;break;}
                int amount=root?need.amount:route.reserve(need.id,need.amount,stock.getOrDefault(need.id,0));
                if (amount==0) continue;
                if (need.path.size()>=FactoryFleet.DEPTH) {route=null;break;}
                var options=choices(need.id);
                var path=new ArrayList<>(need.path);
                path.add(need.id);
                if (options.size()>1 && !capacities.isEmpty()) shareCells(stack,route,options,amount,path,limit);
                if (root && options.size()>1) splitLots(stack,route,options,amount,path,limit);
                boolean hasMethod=false;
                for (int i=options.size()-1;i>=0;i--) {
                    var step=options.get(i);
                    if (route.teacher!=null && !route.teacher.equals(step.match.teacher())) continue;
                    hasMethod=true;
                    int runs=(amount-1)/step.units+1;
                    var next=new Route(route);
                    if (!schedule(next,step,runs,runs*step.units-amount,path,limit)) continue;
                    if (--branches<0) {limited=true;break;}
                    stack.push(next);
                }
                if (hasMethod || root) {route=null;break;}
                route.unfilled+=amount;
                route.missing.merge(need.id,amount,Integer::sum);
            }
            if (route!=null) {
                compared++;
                if (route.betterThan(best)) best=route;
            }
        }
        return limited?null:best;
    }

    // Advice never contains physical stacks or a ticket. The two executors
    // still check actual ports, reservations, capacity and costs on each cycle.
    record Advice(Set<String> methods,int runs) {
        static final Advice NONE=new Advice(Set.of(),0);
        double bonus(String key,String recipe) {return runs>0 && methods.contains(key+"/"+recipe)?-6:0;}
        String reason(String key,String recipe) {return bonus(key,recipe)<0?"（示范可接续，共 "+runs+" 批）":"";}
    }

    static Advice advise(ServerLevel l,Band b,HandEntity h,ItemStack goal,int need,int remaining,List<FactoryTrace.Stock> survey) {
        if (!h.getPersistentData().contains(ObservedLine.KEY) || need<1 || need>4096 || remaining<1
                || !WitnessGT.plain(goal) || !h.isAlive() || h.level()!=l || survey.size()>128) return Advice.NONE;
        var plan=new LessonPlan(l,b,h);
        if (plan.courses.isEmpty()) return Advice.NONE;
        for (var entry:survey) if (entry.free()>0 && WitnessGT.plain(entry.sample()))
            plan.stock.merge(BuiltInRegistries.ITEM.getKey(entry.sample().getItem()).toString(),Math.min(1_000_000,entry.free()),Integer::sum);
        var result=plan.search(BuiltInRegistries.ITEM.getKey(goal.getItem()).toString(),need,Math.min(4096,remaining));
        if (result==null || result.unfilled>0) return Advice.NONE;
        var methods=new HashSet<String>();
        for (var batch:result.batches) methods.add(batch.step.key+"/"+batch.step.recipe);
        return new Advice(Set.copyOf(methods),result.total);
    }

    static String preview(ServerPlayer p,Band b,HandEntity h,String[] args) {
        int quantity=1;
        try {if (args.length==3) quantity=Integer.parseInt(args[2]);}
        catch (NumberFormatException ex) {quantity=0;}
        if (args.length>3 || quantity<1 || quantity>4096 || !WitnessGT.plain(p.getMainHandItem()))
            return "手持目标样品，教学 推演 [1 至 4096 件]";
        var l=p.serverLevel();
        if (!b.canManage(p.getUUID()) || !b.commander.equals(h.commander()) || !b.hands.containsKey(h.getUUID())
                || !h.isAlive() || p.isSpectator() || !p.isAlive() || !h.getPersistentData().contains(ObservedLine.KEY))
            return "需要指挥权、在场主办及已确认的实操示范";
        var warehouse=WitnessGT.warehouse(l,b);
        if (warehouse==null || !WitnessGT.authorized(l,b,"交付箱")
                || !l.mayInteract(p,BlockPos.of(b.workOrder.getCompound("仓库").getLong("At")))) return "请核对仓库和交付箱授权";
        var plan=new LessonPlan(l,b,h);
        for (int i=0;i<warehouse.getContainerSize();i++) {
            var item=warehouse.getItem(i);
            if (WitnessGT.plain(item)) plan.stock.merge(BuiltInRegistries.ITEM.getKey(item.getItem()).toString(),item.getCount(),Integer::sum);
        }
        plan.stock.replaceAll((id,n)->Math.max(0,n-WitnessGT.reserve(l,b,new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id))))));
        var goal=BuiltInRegistries.ITEM.getKey(p.getMainHandItem().getItem()).toString();
        var route=plan.search(goal,quantity,4096);
        if (plan.limited) return "本轮推演已达搜索上限，请减少备选机台或提供中间件";
        if (route==null) return "无法推演，请核对实操记录、配方、机器授权、电路、空闲状态和电量，或减少数量。"+String.join("，",plan.blocked);
        return "推演 "+goal+" ×"+quantity+"，"+route.explain()
                +(plan.compared>1?"。比较 "+plan.compared+" 条路线，先补足缺口，再减少批次":"")
                +"。每批等实际出料再接下一步，本次不派工";
    }
}
