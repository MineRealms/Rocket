package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcLifeMap;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.fluids.FluidStack;
import static cn.minerealms.astracivilization.bandfolk.CrewOrders.*;
import static cn.minerealms.astracivilization.bandfolk.FactoryLine.*;

/** Search only the authorised machines and the items actually seen on this
 * round. Commit one executable leaf and re-count after every delivery. */
final class FactoryPlan {
    private record Source(String key,ItemStack kind,int free) {}
    private record Plan(CompoundTag lot,double cost,String steps,FactoryScenario scenario) {}
    private final int[] available;
    private final FactorySourcing supplies;
    private final LessonPlan.Advice lesson;
    private int left() {return w.job.getInt("Limit")-w.job.getInt("Cycles");}

    // As on Forge, only a discretionary automatic start is subject to the
    // office floor. Re-read before arming. A paid ticket must be settled.
    static long floor(FactoryLine w,SimpleTieredMachine machine) {
        if (machine==null || !w.job.hasUUID("BaseRule") || w.job.getInt("Rank")==9) return 0;
        int percent=Math.max(0,Math.min(90,w.team.workOrder.getCompound("Office").getInt("Floor")));
        return (long)Math.ceil(machine.energyContainer.getEnergyCapacity()*(percent/100.0));
    }
    private String describe(Plan plan) {
        if (plan==null) return "";
        return plan.steps.substring(0,Math.min(120,plan.steps.length()))+"，成本 "+Math.round(plan.cost)
                +"，"+plan.scenario.describe(available,left())+plan.scenario.materials(supplies);
    }
    private final List<Source> stock=new ArrayList<>();
    private final Set<String> faults=new LinkedHashSet<>();
    private final FactoryLine w;
    private final FactoryDispatch dispatch;
    private static final Map<net.minecraft.server.MinecraftServer,FactoryOutlook.Window> WINDOWS=new WeakHashMap<>();
    private int probes=192;
    private String retryRecipe="";
    private boolean comparing;
    private FactoryPlan(FactoryLine w,ListTag seen) {
        this.w=w;
        dispatch=FactoryAdvice.dispatch(w,true);
        for (var raw:seen) {
            var row=(CompoundTag)raw;
            if (row.getInt("Free")>0) stock.add(new Source(row.getString("From"),stack(w.l,row,"Item"),row.getInt("Free")));
        }
        supplies=new FactorySourcing(w.actor,w::at);
        stock.sort(Comparator.comparingDouble(s->supplies.cost(s.key,s.kind,s.free)));
        for (var row:stock) supplies.record(row.key,row.kind,row.free);
        available=stock.stream().mapToInt(Source::free).toArray();
        lesson=w.job.hasUUID("BaseRule")?LessonPlan.Advice.NONE:LessonPlan.advise(w.l,w.team,w.actor,w.goal,w.job.getInt("Target")-w.job.getInt("Count"),left(),
                stock.stream().map(s->new FactoryTrace.Stock(s.kind,s.free)).toList());
    }

    static void choose(FactoryLine w,ListTag seen) {
        var server=w.l.getServer();
        if (!WINDOWS.computeIfAbsent(server,k->new FactoryOutlook.Window()).admit(server.getTickCount(),System.nanoTime())) {
            w.job.putLong("NextAction",w.l.getGameTime()+1+Math.floorMod(w.actor.getUUID().hashCode(),8));
            return;
        }
        var planner=new FactoryPlan(w,seen);
        w.job.remove("Alternatives");
        w.job.remove("Plan");
        var choice=planner.find(w.goal,w.job.getInt("Target")-w.job.getInt("Count"),new HashSet<>(),planner.available);
        w.job.remove("Seen");
        if (choice==null) {
            w.stage("清点");
            FactoryAdvice.diagnose(w,planner.stock.stream().map(s->new FactoryTrace.Stock(s.kind,s.free,s.key)).toList(),planner.left());
            String reasons=String.join("；",planner.faults);
            w.why((reasons.isEmpty()?"缺少可核实配方、上游原料或已授权机器":reasons)
                    +(planner.probes<=0?"，已达本轮搜索上限":""));
            w.job.putLong("Retry",w.l.getGameTime()+60);
            return;
        }
        if (awaitMaterial(w,choice.lot)) {
            w.stage("清点");
            w.why("同队搬运工有中间件在途，暂缓新批，等主仓实收后重算");
            w.job.putLong("Retry",w.l.getGameTime()+20);
            return;
        }
        w.job.put("Lot",choice.lot);
        FactoryTrace.resumed(w.job,choice.lot,w.l.getGameTime());
        w.job.putString("Plan",choice.steps+" "+choice.lot.getString("Forecast"));
        w.stage("备料");
    }

    static boolean awaitMaterial(FactoryLine w,CompoundTag quote) {
        var kind=stack(w.l,quote,"Output");
        if (kind.isEmpty() || same(kind,w.goal)) return false;
        var at=site(w.l,w.team,"仓库");
        if (at==null) return false;
        int checked=0;
        for (var id:w.team.hands.keySet()) {
            if (++checked>32) break;
            if (w.team.hands.get(id).profession!=BandData.Profession.HAULER
                    || w.team.effectiveOrder(id)!=BandData.Order.WORK || !(w.l.getEntity(id) instanceof HandEntity hand)
                    || hand==w.actor || !w.team.commander.equals(hand.commander())) continue;
            int held=hand.jobs.incoming(hand,w.team,at,kind);
            if (held<=0) continue;
            var box=store(w.l,w.team,at);
            if (box==null || !HandStorage.unlocks(w.l,at,w.actor) || !HandStorage.unlocks(w.l,at,hand)
                    || HandJobs.capacity(box,kind)<held) continue;
            int floor=Math.max(0,keep(w.l,w.team,"仓库",kind)-count(box,kind));
            if (FactoryTransit.consider(w.job,quote,hand,at,kind,held-floor,w.l.getGameTime())) return true;
        }
        return false;
    }

    private void fault(String text) { if (faults.size()<5) faults.add(text); }

    private record Shortfall(ItemStack[] variants,int amount) {}

    private Plan find(ItemStack target,int amount,Set<Item> path,int[] pool) {
        if (path.size()>=8 || !path.add(target.getItem())) return null;
        Plan best=null,second=null;
        int feasible=0;
        for (String key:MACHINES) {
            if (w.mark(key).isEmpty()) continue;
            if (probes--<=0) break;
            var pos=w.at(key);
            if (pos==null || !pos.closerToCenterThan(w.actor.position(),48) || !CrewSpace.mayUse(w.l,pos,w.team.commander)) continue;
            var m=FactoryGT.machine(w.l,pos,w.team.commander);
            var multi=m==null && !w.job.hasUUID("BaseRule")?FactoryMulti.open(w.l,pos,w.team.commander):null;
            if (m==null && multi==null) {
                fault(key+" 设备或多方块未就绪，请检查结构、独占总线、维护和授权");
                continue;
            }
            var f=w.side(key);
            var logic=m==null?multi.machine.getRecipeLogic():m.getRecipeLogic();
            long stored=m==null?multi.energy():m.energyContainer.getEnergyStored();
            var reasons=new LinkedHashSet<String>();
            var options=m==null?multi.recipes(target,reasons):FactoryGT.orders(w.l,m,target,reasons,!w.job.hasUUID("BaseRule"));
            if (!options.isEmpty() || !reasons.isEmpty()) {
                FactoryScenario.inspect(w.job,pos.asLong(),"开关",logic.isWorkingEnabled()?"":"设备已关闭",w.l.getGameTime());
                FactoryScenario.inspect(w.job,pos.asLong(),"电源",stored==0?"储能为零":"",w.l.getGameTime());
                FactoryScenario.inspect(w.job,pos.asLong(),"清仓",(m==null?multi.emptyOutput():m.exportItems.isEmpty())?"":"输出占用",w.l.getGameTime());
            }
            if (options.isEmpty() && !reasons.isEmpty()) {
                if (!logic.isWorkingEnabled()) reasons.add("已停机");
                if (stored==0) reasons.add("无电");
                fault(key+" "+pos.toShortString()+" "+String.join("、",reasons));
            }
            for (var recipe:options) {
                if (path.size()==1 && !retryRecipe.isEmpty() && !retryRecipe.equals(recipe.id())) continue;
                if (--probes<0) break;
                FactoryScenario.inspect(w.job,pos.asLong(),"启动 "+recipe.voltage()+" EU",stored<recipe.voltage()?
                        "储能不足 "+stored+" EU":"",w.l.getGameTime());
                String obstacle=m==null?multi.check(recipe):FactoryGT.check(w.l,m,f,recipe);
                if (!obstacle.isBlank()) {fault(key+" "+pos.toShortString()+" "+obstacle);continue;}
                long reserve=floor(w,m);
                if (stored<reserve) {fault(key+" 低于自动生产保电量 "+reserve+" EU，等待补电");continue;}
                String delay=dispatch.waitFor(m==null?multi.machine:m,recipe.voltage(),recipe.ticks(),reserve);
                FactoryScenario.inspect(w.job,pos.asLong(),"共享负载 "+recipe.id(),delay,w.l.getGameTime());
                if (!delay.isEmpty()) {fault(key+" "+delay);continue;}
                var input=m==null?multi.input:FactoryGT.input(w.l,m,f);
                var rows=new ListTag();
                var free=pool.clone();
                var hatches=multi==null?new ListTag():multi.tanks.quote(recipe);
                if (hatches==null) {
                    fault(key+" 逐仓核对预装介质、流向及回收余量，未投料");
                    continue;
                }
                var blend=multi!=null || recipe.blend().isEmpty()?new ListTag():FactoryLiquid.blend(w.l,m,recipe.blend());
                if (multi==null && blend.size()!=recipe.blend().size()) {
                    fault(key+" 混合介质不足或成分不明，逐罐核对配方、余量和输出隔离");
                    continue;
                }
                var liquid=FluidStack.EMPTY;
                int inject=0,container=-1;
                if (multi==null && recipe.liquid()!=null) {
                    var need=recipe.liquid();
                    liquid=FactoryLiquid.available(m,need);
                    if (liquid.isEmpty()) {
                        for (int i=0;i<free.length;i++) {
                            var src=stock.get(i);
                            if (free[i]<=0) continue;
                            var feed=FactoryLiquid.preview(w.l,m,f,need,src.kind.copyWithCount(1));
                            if (feed.isEmpty()) continue;
                            inject=feed.getAmount();
                            container=i;
                            liquid=feed.copyWithAmount(need.amount());
                            var row=row(w.l,src.key,src.kind.copyWithCount(1));
                            row.putInt("Qty",1);
                            row.putInt("mB",inject);
                            rows.add(row);
                            free[i]--;
                            break;
                        }
                    }
                    if (liquid.isEmpty() || !m.exportFluids.isEmpty()) {
                        String kind=need.getFluids().length==0?"介质":need.getFluids()[0].getHoverName().getString();
                        fault(key+" 需 "+kind+" "+need.amount()+" mB，核对罐内余量、空余容量、注液面或整桶供应");
                        continue;
                    }
                }
                var children=new ArrayList<FactoryScenario>();
                var shortages=new ArrayList<Shortfall>();
                boolean possible=true;
                Plan upstream=null;
                double extra=0;
                int[][] planned=null;
                if (recipe.inputs().size()>1 && free.length<=128) {
                    int[] sizes=recipe.inputs().stream().mapToInt(i->i.count()).toArray();
                    planned=FactoryTrace.Allocation.tryPlan(free,sizes,(role,i)->
                            recipe.inputs().get(role).ingredient().test(stock.get(i).kind)
                            && ItemHandlerHelper.insertItemStacked(input,stock.get(i).kind.copyWithCount(1),true).isEmpty());
                }
                int role=-1;
                for (var ingredient:recipe.inputs()) {
                    role++;
                    int missing=ingredient.count();
                    for (int i=0;i<stock.size() && missing>0;i++) {
                        var src=stock.get(i);
                        if (free[i]<=0 || !ingredient.ingredient().test(src.kind)) continue;
                        int n=Math.min(planned==null?Math.min(free[i],missing):planned[role][i],src.kind.getMaxStackSize());
                        if (n==0) continue;
                        var item=src.kind.copyWithCount(n);
                        if (!ItemHandlerHelper.insertItemStacked(input,item.copy(),true).isEmpty()) {
                            fault(key+" 存在原料但输入面或过滤器拒收");
                            continue;
                        }
                        var row=row(w.l,src.key,item);
                        row.putInt("Qty",n);
                        rows.add(row);
                        free[i]-=n;
                        missing-=n;
                    }
                    if (missing>0) shortages.add(new Shortfall(ingredient.getItems(),missing));
                }
                // Reserve the parent's direct ingredients first, then quote
                // siblings against the remaining survey, never the same stock.
                var branch=shortages.isEmpty()?free:free.clone();
                for (var shortage:shortages) {
                    Plan first=null;
                    var variants=shortage.variants;
                    for (int i=0;i<Math.min(8,variants.length) && probes>0;i++) {
                        var part=find(variants[i],shortage.amount,path,branch);
                        if (part!=null && (first==null || part.cost<first.cost)) first=part;
                    }
                    if (first==null) {
                        if (!comparing && w.job.hasUUID("BaseRule")) DepotIndustry.request(w,variants);
                        if (variants.length>0) fault(key+" 缺 "+variants[0].getHoverName().getString()+" ×"+shortage.amount);
                        possible=false;
                        break;
                    }
                    if (upstream==null || upstream.cost<first.cost) upstream=first;
                    children.add(first.scenario);
                    first.scenario.accountFor(branch);
                    extra+=first.cost;
                }
                if (!possible || rows.size()>7) continue;
                if (upstream==null && !fits(w,input,solids(rows,inject))) {
                    fault(key+" 混合原料竞争同一输入槽，改选工位");
                    continue;
                }
                var estimate=FactoryOutlook.estimate(rows,amount,recipe.expected(),recipe.voltage(),
                        recipe.ticks(),stored);
                double learned=m==null || w.job.hasUUID("BaseRule") || recipe.advanced()?0:FieldTeaching.score(w.actor,w.team,key,recipe);
                if (m!=null && !w.job.hasUUID("BaseRule") && !recipe.advanced()) learned=Math.min(learned,SignedProcess.cost(w,key,m,recipe,rows,liquid));
                learned+=lesson.bonus(key,recipe.id());
                double cost=extra+estimate.effort()+Math.max(1,recipe.ticks()*estimate.runs()+Math.min(60,Math.max(-60,learned)))
                        +Math.sqrt(pos.distToCenterSqr(w.actor.position()))+NpcLifeMap.cost(w.actor,"格雷/"+key);
                var scenario=new FactoryScenario(estimate,pos.asLong(),stored,recipe.ticks(),pool,free);
                if (!liquid.isEmpty()) {
                    int storedFluid=FactoryLiquid.stored(m,liquid);
                    if (inject>0) scenario.singleReagent(liquid.getAmount(),storedFluid,container,inject);
                    else scenario.tank(pos.asLong(),0,false,storedFluid,liquid.getAmount());
                }
                for (int i=0;i<blend.size();i++) {
                    var row=blend.getCompound(i);
                    var kind=FluidStack.parseOptional(w.l.registryAccess(),row.getCompound("Need"));
                    scenario.tank(pos.asLong(),row.getInt("Slot"),false,row.getInt("Before"),kind.getAmount());
                }
                for (var raw:hatches) {
                    var row=(CompoundTag)raw;
                    int before=row.getInt("Before");
                    boolean out=row.getBoolean("Out");
                    scenario.tank(row.getLong("Port"),0,out,out?row.getInt("Capacity")-before:before,row.getInt("Change"));
                }
                int wait=FactoryDelays.risk(w.team.workOrder,w.l.dimension().location().toString(),pos.asLong(),recipe.id(),w.l.getGameTime());
                var destination=w.at(path.size()==1?"交付箱":"仓库");
                double logistics=scenario.transport(key+" "+target.getHoverName().getString(),w.actor.blockPosition(),rows,
                        src->w.at(src),upstream!=null,pos,destination,wait,w.actor);
                // Price the whole repeated run. The real GT cycle may overclock.
                cost+=logistics*estimate.runs()+estimate.eu()/64.0+extra*(estimate.runs()-1);
                children.forEach(scenario::include);
                if (path.size()==1) {
                    String blocked=scenario.blocked(pool,left());
                    if (!blocked.isEmpty()) {fault(key+" "+blocked);continue;}
                    cost+=scenario.penalty(available,left())+scenario.exposure(supplies);
                }
                int outage=FactoryTrace.outageRisk(w.job,key,pos,recipe.id(),w.l.getGameTime(),
                        stored,m==null?0:m.energyContainer.getInputPerSec(),recipe.voltage(),recipe.ticks());
                cost+=outage;
                String name=key+" "+recipe.id()+lesson.reason(key,recipe.id());
                if (outage>0) name+="（近期缺电，未见入电，估计多等 "+outage+" 刻）";
                Plan candidate;
                if (upstream!=null) candidate=new Plan(upstream.lot,cost,upstream.steps+" → "+name,scenario);
                else if (!rows.isEmpty()) {
                    var lot=new CompoundTag();
                    lot.putString("Key",key);
                    lot.putLong("At",pos.asLong());
                    lot.putString("Recipe",recipe.id());
                    lot.putLong("EU",recipe.voltage());
                    lot.putInt("BaseTime",recipe.ticks());
                    lot.putInt("Required",amount);
                    lot.put("Output",recipe.product().save(w.l.registryAccess()));
                    lot.put("Rows",rows);
                    if (multi!=null) {
                        multi.quote(lot);
                        if (!hatches.isEmpty()) lot.put("Hatches",hatches);
                        name+="（多方块专用总线）";
                    }
                    var fixture=m==null?ItemStack.EMPTY:fixture(m);
                    if (!fixture.isEmpty()) lot.put("QuotedFixture",fixture.copyWithCount(1).save(w.l.registryAccess()));
                    FactoryOutlook.plan(lot,estimate);
                    if (!blend.isEmpty()) {
                        lot.put("Blend",blend);
                        name+="（预装 "+blend.size()+" 种介质，逐种验余量）";
                    }
                    if (recipe.uncertain()) {
                        if (!recipe.extras().isEmpty()) lot.put("Extras",recipe.extras().copy());
                        lot.putInt("Roll",recipe.chance());
                        lot.putInt("RollMax",recipe.maximum());
                        name+="（基础概率 "+recipe.chance()+"/"+recipe.maximum()+"，按实收清点）";
                    }
                    if (!liquid.isEmpty()) {
                        lot.put("Reagent",liquid.save(w.l.registryAccess()));
                        lot.putInt("PriorMB",FactoryLiquid.stored(m,liquid));
                        lot.putInt("DemandMB",liquid.getAmount());
                        lot.putInt("Inject",inject);
                    }
                    candidate=new Plan(lot,cost,name,scenario);
                } else continue;
                feasible++;
                if (best==null || FactoryScenario.prefer(scenario,cost,best.scenario,best.cost,pool,left()-path.size()+1)) {
                    second=best;best=candidate;
                }
                else if (second==null || cost<second.cost) second=candidate;
            }
        }
        if (path.size()==1 && best!=null && pool==available && probes>24) {
            var baseline=best;
            for (var alternate:baseline.scenario.alternatives(supplies,available)) {
                if (probes<=24) break;
                comparing=true;
                if (same(stack(w.l,baseline.lot,"Output"),target)) retryRecipe=baseline.lot.getString("Recipe");
                var other=find(target,amount,new HashSet<>(),alternate);
                retryRecipe="";
                comparing=false;
                if (other!=null && !other.scenario.repeats(best.scenario) && (second==null || !other.scenario.repeats(second.scenario))) {
                    feasible++;
                    if (FactoryScenario.prefer(other.scenario,other.cost,best.scenario,best.cost,available,left())) {
                        second=best;
                        best=other;
                    } else if (second==null || FactoryScenario.prefer(other.scenario,other.cost,second.scenario,
                            second.cost,available,left())) second=other;
                }
            }
        }
        if (path.size()==1 && best!=null && pool==available)
            w.job.putString("Alternatives",FactoryScenario.compare(feasible,describe(best),describe(second))
                    +FactoryScenario.difference(best.scenario,second==null?null:second.scenario,available));
        path.remove(target.getItem());
        return best;
    }

    private static ListTag solids(ListTag rows,int inject) {
        if (inject<=0) return rows;
        var entries=rows.copy();
        entries.remove(0);
        return entries;
    }

    private static ItemStack fixture(SimpleTieredMachine mill) {
        var slots=mill.getCircuitInventory();
        return slots==null || slots.getSlots()==0?ItemStack.EMPTY:slots.getStackInSlot(0);
    }

    // An uncommitted bill may travel once. A paid batch stays on its own receipt.
    private static boolean redirect(FactoryLine w,CompoundTag lot,SimpleTieredMachine old,ItemStack goal,String reason) {
        if (old==null || old.getPos().asLong()!=lot.getLong("At") || goal.isEmpty() || !w.consistent()
                || !FactoryDetour.movable(w.job,lot) || lot.getBoolean("Relieved")) return false;
        var expected=lot.contains("QuotedFixture")?stack(w.l,lot,"QuotedFixture"):ItemStack.EMPTY;
        if (lot.contains("QuotedFixture") && expected.isEmpty()) return false;
        var bids=new ArrayList<FactoryDetour.Station>();
        for (String key:MACHINES) {
            var at=w.at(key);
            if (at==null || at.equals(old.getPos()) || !at.closerToCenterThan(w.actor.position(),48)
                    || !CrewSpace.mayUse(w.l,at,w.team.commander)) continue;
            var m=FactoryGT.machine(w.l,at,w.team.commander);
            if (m==null || m.getRecipeType()!=old.getRecipeType() || m.getOverclockVoltage()!=old.getOverclockVoltage()) continue;
            var actual=fixture(m);
            if (!(actual.isEmpty() && expected.isEmpty() || same(actual,expected))) continue;
            var recipe=FactoryGT.production(w.l,m,goal,null).stream()
                    .filter(f->f.id().equals(lot.getString("Recipe")) && f.product().getCount()==goal.getCount()
                            && f.liquid()==null && f.voltage()==lot.getLong("EU") && f.ticks()==lot.getInt("BaseTime"))
                    .findFirst().orElse(null);
            var side=w.side(key);
            if (recipe==null || !FactoryGT.check(w.l,m,side,recipe).isBlank() || !matches(w,lot,recipe)
                    || !fits(w,FactoryGT.input(w.l,m,side),w.cargo())) continue;
            bids.add(new FactoryDetour.Station(key,at,m.energyContainer.getEnergyStored(),m.energyContainer.getInputPerSec()));
        }
        return FactoryDetour.select(w.team.workOrder,w.job,lot,w.actor,w.at(same(goal,w.goal)?"交付箱":"仓库"),
                bids,reason,goal.getCount())!=null;
    }

    static void process(FactoryLine w) {
        var lot=w.job.getCompound("Lot");
        var key=lot.getString("Key");
        if (lot.getBoolean("Multi")) {
            FactoryMulti.process(w,lot);
            return;
        }
        var at=w.approach(key);
        if (at==null) {
            if (w.blockedRoute && FactoryDetour.movable(w.job,lot)) {
                int count=lot.getInt("NoPath")+1;
                lot.putInt("NoPath",count);
                var old=w.at(key);
                if (count%3==0 && old!=null && old.closerToCenterThan(w.actor.position(),48))
                    redirect(w,lot,FactoryGT.machine(w.l,old,w.team.commander),stack(w.l,lot,"Output"),"原输入面通路受阻");
            }
            return;
        }
        lot.remove("NoPath");
        var m=FactoryGT.machine(w.l,at,w.team.commander);
        if (m==null || at.asLong()!=lot.getLong("At") || !CrewSpace.mayUse(w.l,at,w.team.commander)) {
            w.why("机器权限或位置改变，保留原单");return;
        }
        var goal=stack(w.l,lot,"Output");
        if (goal.isEmpty()) {w.why("产品规格无法核实");return;}
        if (w.job.hasUUID("Ticket")) {collect(w,lot,m,goal);return;}
        var recipe=FactoryGT.orders(w.l,m,goal,null,!w.job.hasUUID("BaseRule")).stream().filter(f->f.id().equals(lot.getString("Recipe"))
                && f.product().getCount()==goal.getCount()).findFirst().orElse(null);
        var side=w.side(key);
        String why=recipe==null?"电路、配方或电压已变":FactoryGT.check(w.l,m,side,recipe);
        var input=FactoryGT.input(w.l,m,side);
        if (!why.isBlank() || !matches(w,lot,recipe)) {
            if (!why.isBlank() && (recipe==null?lot.contains("QuotedFixture"):matches(w,lot,recipe))
                    && redirect(w,lot,m,goal,why)) return;
            w.stage("退库");
            w.why(why.isBlank()?"货物与批次不符，重新清点":why+"，原料退库改选");
            return;
        }
        var rows=w.cargo();
        if (!FactoryLiquid.validate(w,m,recipe,lot,side) || !recipe.extras().equals(lot.getList("Extras",10))
                || !fits(w,input,solids(rows,lot.getInt("Inject")))) {
            if (redirect(w,lot,m,goal,"输入面容量或过滤变动")) return;
            w.stage("退库");
            w.why("介质余量、工位过滤或容量已变，退库重新选择");
            return;
        }
        long reserve=floor(w,m);
        if (m.energyContainer.getEnergyStored()<reserve) {w.why("投料前储能低于保电量 "+reserve+" EU，等待补电");return;}
        String delay=FactoryAdvice.dispatch(w,false).waitFor(m,recipe.voltage(),recipe.ticks(),reserve);
        if (!delay.isEmpty()) {w.why(delay);return;}
        submit(w,lot,at,recipe,goal,m.energyContainer.getEnergyStored(),input,m);
    }

    static void submit(FactoryLine w,CompoundTag lot,BlockPos at,FactoryGT.Formula recipe,ItemStack goal,long energy,
                       net.neoforged.neoforge.items.IItemHandler input,SimpleTieredMachine m) {
        var rows=w.cargo();
        var receipt=new CompoundTag();
        if (m==null) receipt.putUUID("Team",w.team.commander);
        var ticket=UUID.randomUUID();
        receipt.putUUID("Ticket",ticket);
        receipt.putUUID("Id",w.job.getUUID("Id"));
        receipt.putString("Recipe",recipe.id());
        receipt.put("Output",goal.save(w.l.registryAccess()));
        FactoryLiquid.sign(lot,receipt);
        FactoryReconcile.sign(lot,receipt);
        FactoryGT.mark(w.l,at,receipt);
        w.job.putUUID("Ticket",ticket);
        lot.putLong("StartEU",energy);
        FactoryTrace.armed(w.job,lot,ticket);
        lot.putLong("Start",w.l.getGameTime());
        if (m!=null && !recipe.advanced()) SignedProcess.begin(w,lot,m,recipe);
        w.stage("验收");
        if (m!=null && !FactoryLiquid.submit(w,m,w.side(lot.getString("Key")),lot,rows)) {
            receipt.putBoolean("Mismatch",true);
            FactoryGT.mark(w.l,at,receipt);
            w.why("实注量未通过复核，请检查罐和容器，禁止重复注液");
            return;
        }
        while (!rows.isEmpty() && !rows.getCompound(0).getBoolean("Shell")) {
            var row=rows.getCompound(0);
            var item=stack(w.l,row,"Item");
            int before=item.getCount();
            var left=ItemHandlerHelper.insertItemStacked(input,item,false);
            FactoryOutlook.debit(lot,before-left.getCount());
            if (!left.isEmpty()) {
                row.put("Item",left.save(w.l.registryAccess()));
                w.pack(rows);
                receipt.putBoolean("Mismatch",true);
                FactoryGT.mark(w.l,at,receipt);
                w.why("仓口只接收了部分原料，保留余货和凭据，禁止二次投料");
                return;
            }
            rows.remove(0);
        }
        w.pack(rows);
    }

    // Simulate the aggregate load on this face. Individual insertions can
    // otherwise all claim the same first empty filtered slot. Never write a probe.
    static boolean fits(FactoryLine w,net.neoforged.neoforge.items.IItemHandler input,ListTag rows) {
        if (input==null || input.getSlots()<=0 || input.getSlots()>256 || rows.isEmpty()) return false;
        var reserved=new ItemStack[input.getSlots()];
        for (var raw:rows) {
            var item=stack(w.l,(CompoundTag)raw,"Item");
            if (item.isEmpty()) return false;
            int left=item.getCount();
            for (int pass=0;pass<2 && left>0;pass++) {
                for (int i=0;i<reserved.length && left>0;i++) {
                    var existing=reserved[i];
                    if ((existing==null)!=(pass==1) || existing!=null && !same(existing,item)) continue;
                    // FactoryGT.check already requires empty machine inputs.
                    if (!input.getStackInSlot(i).isEmpty()) continue;
                    int used=existing==null?0:existing.getCount();
                    int limit=Math.min(input.getSlotLimit(i),item.getMaxStackSize());
                    int offered=Math.min(limit,used+left);
                    if (offered<=used) continue;
                    int accepted=offered-input.insertItem(i,item.copyWithCount(offered),true).getCount();
                    if (accepted<=used || accepted>offered) continue;
                    reserved[i]=item.copyWithCount(accepted);
                    left-=accepted-used;
                }
            }
            if (left!=0) return false;
        }
        return true;
    }

    static boolean matches(FactoryLine w,CompoundTag lot,FactoryGT.Formula recipe) {
        var planned=lot.getList("Rows",10);
        var held=w.cargo();
        if (recipe==null || planned.size()!=held.size() || planned.isEmpty()) return false;
        int index=lot.getInt("Inject")>0?1:0;
        if (index>0 && (planned.getCompound(0).getInt("mB")!=lot.getInt("Inject") || held.size()<2)) return false;
        for (var in:recipe.inputs()) {
            int left=in.count();
            while (left>0 && index<held.size()) {
                var row=planned.getCompound(index);
                var stack=stack(w.l,held.getCompound(index),"Item");
                if (!same(stack,stack(w.l,row,"Item")) || stack.getCount()!=row.getInt("Qty")
                        || !in.ingredient().test(stack) || !row.getString("From").equals(held.getCompound(index).getString("From"))
                        || w.at(row.getString("From"))==null) return false;
                left-=stack.getCount();
                index++;
            }
            if (left!=0) return false;
        }
        return index==held.size();
    }

    // Choose only a complete next step, supplied by this one physical stack.
    // A rejected bid leaves the normal warehouse return path intact.
    private static void onward(FactoryLine w,CompoundTag prior,ItemStack held,CompoundTag shipment) {
        if (w.at("交付箱")==null || w.at("仓库")==null || w.job.getInt("Count")>=w.job.getInt("Target")) return;
        for (var key:MACHINES) {
            var at=w.at(key);
            if (at==null || at.asLong()==prior.getLong("At") || !at.closerToCenterThan(w.actor.position(),48)
                    || !CrewSpace.mayUse(w.l,at,w.team.commander)) continue;
            var m=FactoryGT.machine(w.l,at,w.team.commander);
            if (m==null) continue;
            var side=w.side(key);
            for (var recipe:FactoryGT.formulas(w.l,m,w.goal,null)) {
                var single=recipe.single();
                if (single==null || single.amount()!=held.getCount() || !single.input().test(held)
                        || !FactoryGT.check(w.l,m,side,recipe).isEmpty()
                        || !fits(w,FactoryGT.input(w.l,m,side),w.cargo())) continue;
                var row=shipment.copy();
                row.putInt("Qty",held.getCount());
                var rows=new ListTag();
                rows.add(row);
                var next=new CompoundTag();
                next.put("Rows",rows);
                next.putString("Key",key);
                next.putLong("At",at.asLong());
                next.putString("Recipe",recipe.id());
                next.putLong("EU",recipe.voltage());
                next.putInt("BaseTime",recipe.ticks());
                next.putInt("Required",w.job.getInt("Target")-w.job.getInt("Count"));
                next.put("Output",recipe.product().save(w.l.registryAccess()));
                var circuit=fixture(m);
                if (!circuit.isEmpty()) next.put("QuotedFixture",circuit.copyWithCount(1).save(w.l.registryAccess()));
                FactoryOutlook.plan(next,FactoryOutlook.estimate(rows,next.getInt("Required"),recipe.product().getCount(),
                        recipe.voltage(),recipe.ticks(),m.energyContainer.getEnergyStored()));
                w.job.put("Lot",next);
                FactoryReconcile.onward(w.job,prior,next,held);
                w.stage("投料");
                return;
            }
        }
    }

    private static void collect(FactoryLine w,CompoundTag lot,SimpleTieredMachine m,ItemStack output) {
        var tag=FactoryGT.receipt(w.l,m.getPos());
        if (!tag.hasUUID("Ticket") || !tag.getUUID("Ticket").equals(w.job.getUUID("Ticket"))
                || !tag.getCompound("Reagent").equals(lot.getCompound("Reagent"))
                || !tag.hasUUID("Id") || !tag.getUUID("Id").equals(w.job.getUUID("Id"))
                || tag.getBoolean("Mismatch") || !tag.getString("Recipe").equals(lot.getString("Recipe"))) {
            if (tag.getBoolean("DifferentRecipe") && tag.hasUUID("Ticket")
                    && tag.getUUID("Ticket").equals(w.job.getUUID("Ticket")) && !lot.getBoolean("Reported")
                    && !lot.getBoolean("Relieved")) {
                NpcLifeMap.learn(w.actor,"格雷/"+lot.getString("Key"),false,1);
                FieldTeaching.result(w.actor,w.team,lot.getString("Key"),lot.getString("Recipe"),ItemStack.EMPTY,false);
                lot.putBoolean("Reported",true);
            }
            w.why("本机批次或实际配方不符，禁止重复投料");
            return;
        }
        var logic=m.getRecipeLogic();
        if (!tag.getBoolean("Done")) {
            FactoryTrace.running(w.job,lot,w.job.getUUID("Ticket"),w.l.getGameTime(),m.energyContainer.getEnergyStored(),
                    logic.isWorkingEnabled(),logic.isWorking(),logic.getProgress(),
                    logic.isWaiting() && logic.getWaitingReason()!=null?logic.getWaitingReason().getString():"");
            if (w.job.contains("StalledLot"))
                FactoryTrace.recheckPower(w.job,lot,w.job.getUUID("Ticket"),w.l.getGameTime(),m.energyContainer.getEnergyStored(),
                        ()->new FactoryPower(w.l,m,w.team.commander,at->at.closerToCenterThan(w.actor.position(),48)
                                && CrewSpace.mayUse(w.l,at,w.team.commander)).apply(0));
            FactoryScenario.inspect(w.job,m.getPos().asLong(),"开关",logic.isWorkingEnabled()?"":"设备已关闭",w.l.getGameTime());
            FactoryScenario.inspect(w.job,m.getPos().asLong(),"电源",m.energyContainer.getEnergyStored()==0?"储能为零":"",w.l.getGameTime());
        }
        FactoryOutlook.observe(lot,m.energyContainer.getEnergyStored(),logic.getProgress(),logic.isWorkingEnabled(),
                logic.isWorking(),w.l.getGameTime());
        boolean started=FactoryReconcile.started(m,tag);
        boolean fluids=started?FactoryLiquid.verified(w.l,m,tag):
                !tag.contains("Blend") || FactoryLiquid.balance(w.l,m,tag.getList("Blend",10),false);
        if (!FactoryReconcile.inspect(w.job,lot,tag,m,started,fluids)
                || !FactoryReconcile.paid(lot,tag) || !fluids
                || !started && tag.getBoolean("Sealed") && !FactoryYield.waitingInputs(w.l,tag,m.importItems)) {
            lot.putBoolean("BalanceConflict",true);
            w.why("投料、产物或流体余量与原票不符，锁定原批");
            return;
        }
        if (!tag.getBoolean("Done") || !FactoryGT.idle(m)) {
            w.why("原料已投，等候实际完工。"+lot.getString("Flow"));
            return;
        }
        var expected=stack(w.l,tag,"Output");
        if (tag.contains("Extras") && !FactoryYield.collect(w,m,tag,lot,expected,output)) return;
        if (tag.contains("Roll") && tag.contains("Observed") && tag.getInt("Observed")==0
                && same(expected,output) && expected.getCount()==output.getCount() && FactoryGT.exact(m,ItemStack.EMPTY)
                && !lot.getBoolean("OutputChanged") && m.getVoidingMode()==com.gregtechceu.gtceu.api.machine.feature.IVoidable.VoidingMode.VOID_NONE) {
            // Only a zero observed inside the matching completion callback counts as a miss.
            // Consume the real cycle allowance and survey the warehouse before another draw.
            FactoryGT.mark(w.l,m.getPos(),new CompoundTag());
            var ticket=w.job.getUUID("Ticket");
            FactoryTrace.received(w.job,lot,ticket,0,w.l.getGameTime());
            FactoryDelays.finish(w.team.workOrder,w.l.dimension().location().toString(),lot,ticket,w.l.getGameTime());
            w.job.remove("Ticket");
            w.job.putInt("Cycles",w.job.getInt("Cycles")+1);
            w.job.putInt("Misses",w.job.getInt("Misses")+1);
            FactoryOutlook.close(w.job,lot,0);
            w.stage("归库");
            return;
        }
        if (tag.contains("Roll") && (!tag.contains("Observed") || tag.getInt("Observed")!=expected.getCount()
                || lot.getBoolean("OutputChanged")) || !same(expected,output)
                || expected.getCount()!=output.getCount() || !FactoryGT.exact(m,expected)
                || !FactoryLiquid.verified(w.l,m,tag)) {
            lot.putBoolean("OutputChanged",true);
            w.why("完工后输入或输出发生变化，暂停签收，请核实机器槽位和自动输出");
            return;
        }
        var port=FactoryGT.port(w.l,m.getPos(),m.getOutputFacingItems());
        if (port!=null) for (int slot=0;slot<port.getSlots();slot++) {
            var preview=port.extractItem(slot,output.getCount(),true);
            if (!same(preview,output) || preview.getCount()!=output.getCount()) continue;
            var actual=port.extractItem(slot,output.getCount(),false);
            if (actual.isEmpty()) break;
            var bag=w.cargo();
            var shipment=row(w.l,"仓库",actual);
            shipment.putLong("Taken",w.l.getGameTime());
            bag.add(shipment);
            w.pack(bag);
            if (!same(actual,output) || actual.getCount()!=output.getCount()) {
                tag.putBoolean("Mismatch",true);
                FactoryGT.mark(w.l,m.getPos(),tag);
                w.why("实际取出数量或规格不同，已保留实物等待核实");
                return;
            }
            FactoryGT.mark(w.l,m.getPos(),new CompoundTag());
            FactoryTrace.received(w.job,lot,w.job.getUUID("Ticket"),actual.getCount(),w.l.getGameTime());
            SignedProcess.collected(w,lot,m,tag,actual);
            FactoryDelays.finish(w.team.workOrder,w.l.dimension().location().toString(),lot,w.job.getUUID("Ticket"),w.l.getGameTime());
            w.job.remove("Ticket");
            w.job.putInt("Cycles",w.job.getInt("Cycles")+1);
            FactoryOutlook.close(w.job,lot,actual.getCount());
            w.stage(same(w.goal,actual)?"交货":"归库");
            var key=lot.getString("Key");
            if (!lot.contains("Reagent") && !lot.contains("Blend") && !lot.contains("Roll")
                    && !lot.getBoolean("Relieved") && !lot.getBoolean("OutputChanged") && !w.job.getBoolean("Cancel")) {
                NpcLifeMap.learn(w.actor,"格雷/"+key,true,(int)Math.max(1,Math.min(24000,w.l.getGameTime()-lot.getLong("Start"))));
                if (!w.job.hasUUID("BaseRule")) FieldTeaching.result(w.actor,w.team,key,lot.getString("Recipe"),actual.copy(),true);
            }
            if (!same(w.goal,actual) && bag.size()==1 && FactoryReconcile.canContinue(w.job,lot,tag.getUUID("Ticket"),
                    actual,w.job.getInt("Limit")-w.job.getInt("Cycles"))) onward(w,lot,actual,shipment);
            return;
        }
        w.why("本批已完成，输出面没有足量成品，请核对抽取面与外部运输");
    }
}
