package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.recipe.kind.GTRecipe;
import net.neoforged.neoforge.fluids.crafting.FluidIngredient;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import java.util.*;

import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;

/** Bounded backward search. A quote is never a stack of freight. Replan after every physical cycle. */
final class ProcessPlanner {
    private static final ItemRecipeCapability ITEM=ItemRecipeCapability.CAP;
    private static final FluidRecipeCapability FLUID=FluidRecipeCapability.CAP;
    private final CrewOrder w;
    private final FactoryDispatch dispatch;
    private final List<IndustryPort> ports=new ArrayList<>();
    private final List<IndustryPort> surveyed=new ArrayList<>();
    private String unavailable="";
    private final List<Stock> stock=new ArrayList<>();
    private final FactorySourcing supplies;
    private LessonPlan.Advice lesson=LessonPlan.Advice.NONE;
    private boolean comparing;
    private String retryRecipe="";
    // Only immutable recipe indexes are shared. No position, container or available amount is cached.
    private static final Map<net.minecraft.world.item.crafting.RecipeManager,Map<Object,Map<Object,List<GTRecipe>>>>
            INDEX=new WeakHashMap<>();
    private final Map<Object,Map<Object,List<GTRecipe>>> recipes;

    static void invalidate() { INDEX.clear(); }

    // Single-step inspection shares the same per-reload index as multi-stage planning.
    static List<GTRecipe> candidates(net.minecraft.server.level.ServerLevel level,com.gregtechceu.gtceu.api.recipe.GTRecipeType type,ItemStack output) {
        var manager=level.getRecipeManager();
        return INDEX.computeIfAbsent(manager,key->new HashMap<>())
                .computeIfAbsent(type,key->catalog(manager.getAllRecipesFor(type)))
                .getOrDefault(output.getItem(),List.of());
    }
    static List<GTRecipe> candidates(net.minecraft.server.level.ServerLevel level,com.gregtechceu.gtceu.api.recipe.GTRecipeType type,FluidStack output) {
        var manager=level.getRecipeManager();
        return INDEX.computeIfAbsent(manager,key->new HashMap<>())
                .computeIfAbsent(type,key->catalog(manager.getAllRecipesFor(type)))
                .getOrDefault(output.getFluid(),List.of());
    }
    private final Map<String,Double> bids=new HashMap<>();
    private final Map<String,String> names=new HashMap<>();
    private final Map<String,net.minecraft.core.BlockPos> locations=new HashMap<>();
    private final Set<String> faults=new LinkedHashSet<>();
    private int budget=192;
    private final String unknown;
    private final AdaptiveMethods workshop;
    private SupplyAlternatives supply;
    private boolean exhausted;
    private final FluidStack liquid;
    private record Shortfall(Ingredient input,int amount) {}
    private record Reagent(FluidStack kind,int amount) {}
    private final List<Ingredient> shortages=new ArrayList<>();
    private IndustryPort starved;
    private long supplyThreshold;
    private final FactoryInquiry inquiry=new FactoryInquiry();
    record Stock(String key,ItemStack kind,int amount) {}
    record Option(CompoundTag lot,double cost,String steps,FactoryScenario scenario) {
        Option(CompoundTag lot,double cost,String steps) {this(lot,cost,steps,null);}
    }
    private final int[] available;
    private int left() {return Math.max(0,w.job.getInt("Batches")-w.job.getInt("Cycles"));}
    private String describe(Option o) {
        if (o==null) return "";
        String label=o.steps().substring(0,Math.min(116,o.steps().length()));
        return label+"，单位成本 "+Math.round(o.cost())+(o.scenario()==null?"":"，"+o.scenario().describe(available,left())+o.scenario().materials(supplies));
    }

    ProcessPlanner(CrewOrder w,ListTag observed) {
        this.w=w;
        dispatch=FactoryAdvice.dispatch(w,true);
        unknown=w.job.getCompound("Industrial").getString("Unknown");
        recipes=INDEX.computeIfAbsent(w.level.getRecipeManager(),key->new HashMap<>());
        liquid=FluidDelivery.target(w);
        for (var row:observed) {
            var n=(CompoundTag)row;
            var kind=NeoCivilCompat.item(n);
            if (kind.isEmpty()) continue;
            // Survey visits can span several ticks. Commit the quote against other lines' current reservations.
            String source=n.getString("From");
            int available=n.getInt("Qty")-FactoryFleet.reserved(w,source,kind);
            if (available>0) stock.add(new Stock(source,kind,available));
        }
        var brain=new CrewBrain(w.job,w.now);
        for (var offer:CrewBrain.offers(w)) {
            var actor=offer.actor();
            if (actor==w.hand || actor instanceof HandEntity h && CrewOrder.assigned(w.level,h) || !w.hand.blockPosition().closerToCenterThan(actor.position(),32)) continue;
            double bid=brain.cost(actor,w.hand.blockPosition(),"联产备料",null);
            if (!Double.isFinite(bid)) continue;
            String key="@"+actor.getUUID();
            bids.put(key,Math.max(0,bid)+10);
            names.put(key,actor.getName().getString());
            locations.put(key,actor.blockPosition());
            int n=offer.stock().getCount()-FactoryFleet.reserved(w,key,offer.stock());
            if (n>0) stock.add(new Stock(key,offer.stock().copyWithCount(1),n));
        }
        supplies=new FactorySourcing(w.hand,key->key.startsWith("@")?locations.get(key):w.site(key));
        stock.sort(Comparator.comparingDouble(s->bids.getOrDefault(s.key(),0.0)+supplies.cost(s.key(),s.kind(),s.amount())));
        for (var row:stock) supplies.record(row.key(),row.kind(),row.amount());
        available=stock.stream().mapToInt(Stock::amount).toArray();
        workshop=w.job.getBoolean("Adaptive") && w.book.contains(Workshop.BOX)
                && !w.job.getCompound("Industrial").getBoolean("BenchUnavailable") ? new AdaptiveMethods(w,stock):null;
        for (var key:FactoryFleet.machines(w.book)) {
            if (!w.book.contains(key)) continue;
            var p=IndustryPort.open(w,key);
            if (p==null) {
                unavailable=key+" 未加载、未授权或设备不支持";
                faults.add(unavailable);
                continue;
            }
            surveyed.add(p);
            var reason=p.blocked();
            FactoryGT.probe(w.job,p,w.now);
            if (!p.error.isEmpty() && p.error.contains("未成型")) {
                var finding=GregTechInspection.inspect(w.level,p.at);
                if (finding!=null) reason+=" "+finding.getString();
            }
            if (!reason.isEmpty()) {
                faults.add(key+" "+reason);
                inquiry.blocked(p,reason);
            }
            else if (FactoryFleet.claimed(w,p) || !CycleReceipt.read(p).isEmpty()) faults.add(key+" 已有订单占用");
            else ports.add(p);
        }
    }

    // A commissioning run must never satisfy the request from stock, substitute a
    // recipe or start an upstream job. The regular quote still checks every feed.
    Option trial(String key,GTRecipe recipe) {
        var p=ports.stream().filter(port->port.key.equals(key)).findFirst().orElse(null);
        if (p!=null && recipe.getType()==p.machine.getRecipeType()) {
            double yield=liquid.isEmpty()?yieldOf(recipe,w.product):fluidYield(recipe,liquid);
            if (yield>0) {
                var option=quote(p,recipe,w.product,yield,new ArrayList<>(List.of(
                        liquid.isEmpty()?w.product.getItem():liquid.getFluid())),liquid,w.job.getInt("Need"),available);
                if (option!=null && option.lot().getInt("Depth")==1 && key.equals(option.lot().getString("Key"))
                        && recipe.id.toString().equals(option.lot().getString("Recipe"))) return option;
            }
        }
        String issue=faults.stream().filter(s->s.startsWith(key+" ") || !s.startsWith("机器"))
                .limit(3).collect(java.util.stream.Collectors.joining("，"));
        w.pause("试车 "+key+" "+w.site(key).toShortString()+" "+(issue.isEmpty()?"仅限单批，请备齐全部启动原料和容器":issue));
        return null;
    }

    Option choose() {
        if (!liquid.isEmpty()) {
            for (var src:stock) {
                if (src.key().startsWith("@")) continue;
                var stored=FluidUtil.getFluidContained(src.kind()).orElse(FluidStack.EMPTY);
                if (!liquid.isFluidEqual(stored)) continue;
                int amount=Math.min(w.job.getInt("Need"),stored.getAmount());
                var cell=FluidUtil.getFluidHandler(src.kind().copy()).orElse(null);
                if (cell==null || cell.drain(liquid.copyWithAmount(amount),IFluidHandler.FluidAction.SIMULATE).getAmount()!=amount) continue;
                var lot=new CompoundTag();
                var rows=new ListTag();
                rows.add(row(src,1));
                lot.put("Rows",rows);
                lot.putBoolean("Direct",true);
                lot.putInt("Carrier",1);
                lot.putInt("CollectedMB",amount);
                return new Option(lot,0,src.key()+" 现货转运 "+amount+" mB");
            }
        }
        w.job.remove("Alternatives");
        if (liquid.isEmpty()) lesson=LessonPlan.advise(w.level,w.band,w.hand,w.product,w.job.getInt("Need"),left(),
                stock.stream().map(s->new FactoryTrace.Stock(s.kind(),s.amount())).toList());
        var result=find(w.product,liquid,new ArrayList<>(),w.job.getInt("Need"),available);
        if (result!=null && liquid.isEmpty() && unknown.isEmpty() && result.lot().getInt("Depth")>1
                && FactoryFleet.awaitMaterial(w,result.lot())) {
            w.pause("同队有已签收的中间件在途，暂缓新批，等主仓实收后重算");
            return null;
        }
        inquiry.conclude(w,result);
        if (result==null) {
            if (liquid.isEmpty()) FactoryAdvice.diagnose(w,stock,surveyed,left(),unknown.isEmpty()?unavailable:unknown);
            if (exhausted) faults.add("本轮规划预算已用完，请缩小范围或直接提供中间件");
            if (starved==null && unknown.isEmpty() && !exhausted) ColonyCycle.request(w,shortages);
            if (starved!=null) { inspect(w,starved.key,supplyThreshold); w.job.putBoolean("Blackout",true); }
            String detail=faults.stream().limit(4).collect(java.util.stream.Collectors.joining("，"));
            String why=!unknown.isEmpty()?unknown+" → 库存未查清，暂停采购和跨星调货":
                    starved!=null?starved.key+" 储能 "+starved.energy+" EU → 查供电和可用互助电池":detail;
            if (starved!=null && starved.machine instanceof SimpleTieredMachine)
                PowerInquiry.inspect(w,starved.at,starved.energy,supplyThreshold);
            else if (!why.isEmpty()) w.job.putString("Reason","生产未开始 → "+why);
            // Rejected recipes describe alternatives, not a combined shopping list.
            // Report the same controller and threshold used by the power investigation.
            String notice=starved!=null ? starved.key+"（"+starved.at.toShortString()+"）缺电 "
                    +starved.energy+"/"+supplyThreshold+" EU，请先检查供电"
                    : !unknown.isEmpty() ? why : detail.isEmpty() ? "未找到匹配规格的可执行配方，检查机器、电路与原料" : detail;
            w.pause("联产等待 "+notice);
        }
        return result;
    }

    static void inspect(CrewOrder w,String key,long minimum) {
        w.job.putString("Mill",key);
        w.job.putString("Inspecting",key);
        w.job.putLong("MinEU",minimum);
    }

    private Option find(ItemStack target,FluidStack wanted,List<Object> path,int quantity,int[] pool) {
        boolean fluid=!wanted.isEmpty();
        Object key=fluid?wanted.getFluid():target.getItem();
        if (path.contains(key)) return null;
        if (path.size()>=FactoryFleet.DEPTH || --budget<0) { exhausted=true;return null; }
        path.add(key);
        Option best=null,second=null;
        int count=0;
        for (var p:ports) {
            var type=p.machine.getRecipeType();
            var index=recipes.computeIfAbsent(type,k->catalog(w.level.getRecipeManager().getAllRecipesFor(type)));
            for (var recipe:index.getOrDefault(key,List.of())) {
                if (path.size()==1 && !retryRecipe.isEmpty() && !retryRecipe.equals(recipe.id.toString())) continue;
                double yield=fluid?fluidYield(recipe,wanted):yieldOf(recipe,target);
                if (yield<=0) continue;
                var option=quote(p,recipe,target,yield,path,wanted,quantity,pool);
                if (option!=null) {
                    count++;
                    if (best==null || FactoryScenario.prefer(option.scenario(),option.cost(),best.scenario(),best.cost(),
                            pool,left()-path.size()+1)) { second=best; best=option; }
                    else if (second==null || option.cost()<second.cost()) second=option;
                }
            }
        }
        if (path.size()==1 && !fluid && workshop!=null && !comparing) {
            var alternative=workshop.bid(target,w.job.getInt("Need"),true,List.of());
            if (alternative!=null) {
                count++;
                if (best==null || alternative.cost()<best.cost()) { second=best; best=alternative; }
                else if (second==null || alternative.cost()<second.cost()) second=alternative;
            }
        }
        if (path.size()==1 && !comparing && !fluid && best!=null && best.scenario()!=null && budget>24) {
            var baseline=best;
            for (var alternate:baseline.scenario().alternatives(supplies,available)) {
                if (budget<=24) break;
                comparing=true;
                if (baseline.lot().getInt("Depth")==1) retryRecipe=baseline.lot().getString("Recipe");
                var other=find(target,wanted,new ArrayList<>(),quantity,alternate);
                retryRecipe="";
                comparing=false;
                if (other!=null && other.scenario()!=null && !other.scenario().repeats(best.scenario())
                        && (second==null || !other.scenario().repeats(second.scenario()))) {
                    count++;
                    if (FactoryScenario.prefer(other.scenario(),other.cost(),best.scenario(),best.cost(),available,left())) {
                        second=best;
                        best=other;
                    } else if (second==null || FactoryScenario.prefer(other.scenario(),other.cost(),
                            second.scenario(),second.cost(),available,left())) second=other;
                }
            }
        }
        if (path.size()==1 && !comparing && best!=null) FactoryReview.compare(w,count,best.steps(),
                FactoryScenario.compare(count,describe(best),describe(second))
                        +FactoryScenario.difference(best.scenario(),second==null?null:second.scenario(),available));
        path.remove(path.size()-1);
        return best;
    }

    // The server datapack-sync event invalidates the index before the next survey.
    private static Map<Object,List<GTRecipe>> catalog(Collection<? extends net.minecraft.world.item.crafting.RecipeHolder<GTRecipe>> holders) {
        var index=new HashMap<Object,List<GTRecipe>>();
        for (var holder:holders) { var recipe=holder.value(); for (var out:recipe.getOutputContents(FLUID)) {
            if (out.chance<=0 || !(GtPart.fluid(out.content) instanceof GtPart.Fluid f) || f.getStacks().length!=1) continue;
            index.computeIfAbsent(f.getStacks()[0].getFluid(),k->new ArrayList<>()).add(recipe);
        }}
        for (var holder:holders) { var recipe=holder.value(); for (var out:recipe.getOutputContents(ITEM)) {
            if (out.chance<=0 || !(GtPart.item(out.content) instanceof GtPart.Item ingredient)) continue;
            var values=ingredient.getItems();
            if (values.length!=1) continue;
            var list=index.computeIfAbsent(values[0].getItem(),k->new ArrayList<>());
            if (list.isEmpty() || list.get(list.size()-1)!=recipe) list.add(recipe);
        }}
        return index;
    }

    private static int fluidAmount(GtPart.Fluid ingredient) { return ingredient.getAmount(); }

    private double fluidYield(GTRecipe recipe,FluidStack liquid) {
        double n=0;
        for (var out:recipe.getOutputContents(FLUID)) {
            if (out.chance<=0 || out.maxChance<=0 || !(GtPart.fluid(out.content) instanceof GtPart.Fluid f)) continue;
            if (f.getStacks().length==1 && liquid.isFluidEqual(f.getStacks()[0]))
                n+=fluidAmount(f)*(double)out.chance/out.maxChance;
        }
        return n;
    }

    private static double yieldOf(GTRecipe recipe,ItemStack target) {
        double expected=0;
        for (var out:recipe.getOutputContents(ITEM)) {
            if (out.chance<=0 || out.maxChance<=0 || !(GtPart.item(out.content) instanceof GtPart.Item i)) continue;
            var stacks=i.getItems();
            if (stacks.length==1 && CrewOrder.same(stacks[0],target))
                expected+=stacks[0].getCount()*(double)out.chance/out.maxChance;
        }
        return expected;
    }

    private Option quote(IndustryPort p,GTRecipe r,ItemStack target,double expected,List<Object> path,FluidStack liquid,int quantity,int[] pool) {
        boolean fluid=!liquid.isEmpty();
        long eu=r.getInputEUt().getTotalEU();
        if (eu<=0 || r.getInputEUt().voltage()>p.voltage || !r.conditions.isEmpty() || r.tickInputs.size()!=1 || !r.tickOutputs.isEmpty()
                || r.inputs.keySet().stream().anyMatch(k->k!=ITEM && k!=FLUID)
                || r.outputs.keySet().stream().anyMatch(k->k!=ITEM && k!=FLUID)) return null;
        long minimum=FactoryOffice.minimum(w,p,eu);
        FactoryScenario.inspect(w.job,p.at.asLong(),"启动 "+minimum+" EU",p.energy<minimum?"储能不足 "+p.energy+" EU":"",w.now);
        boolean room=r.getOutputContents(ITEM).size()<=p.itemOutputs() && drainReady(p,r);
        FactoryScenario.inspect(w.job,p.at.asLong(),"输出 "+r.id,room?"":"输出槽或流体输出空间不足",w.now);
        if (!room) {
            faults.add(p.key+" 输出槽或流体输出空间不足"); return null;
        }
        var taught=!fluid && (r.getOutputContents(ITEM).size()>1
                || r.getInputContents(ITEM).stream().anyMatch(entry->entry.chance==0))
                ?LessonReturns.example(w,p,r.id.toString(),target):null;
        var ingredients=new ArrayList<GtPart.Item>();
        for (var entry:r.getInputContents(ITEM)) {
            var ingredient=GtPart.item(entry.content);
            if (ingredient==null) return null;
            if (entry.chance==0) {
                if (p.circuit.isEmpty() || !ingredient.test(p.circuit)) {
                    if (taught!=null && taught.contains("Retained")) continue;
                    if (!comparing) inquiry.fixed(p,r,ingredient.ingredient(),FactoryOffice.minimum(w,p,eu),stock);
                    if (faults.size()<16) {
                        var choices=ingredient.getItems();
                        if (!fluid && p.machine instanceof SimpleTieredMachine && choices.length==1 && WitnessGT.plain(choices[0]))
                            faults.add(p.key+" 需要 "+choices[0].getHoverName().getString()+"。能否从原仓借用？请先核对机台，结束订单后用 教学 观察 示范借还");
                        else faults.add(p.key+" "+r.id+" 的电路或固定催化剂不匹配");
                    }
                    return null;
                }
            } else if (entry.chance!=entry.maxChance || p.inputs.isEmpty()) return null;
            else ingredients.add(ingredient);
        }
        long threshold=FactoryOffice.minimum(w,p,eu);
        if (p.energy<threshold) {
            if (!comparing) inquiry.low(p,r,threshold,stock);
            starved=p;
            supplyThreshold=threshold;
            faults.add(p.key+" 缺电 "+p.energy+"/"+threshold+" EU");
            return null;
        }
        if (p.machine instanceof SimpleTieredMachine m) {
            if (!fluid && !w.job.contains("Trial") && m.isAutoOutputItems()) {
                faults.add(p.key+" 需先关闭自动输出才能按票核验");
                return null;
            }
        }
        String delay=dispatch.waitFor(p.machine,eu,r.duration,FactoryOffice.minimum(w,p,0));
        FactoryScenario.inspect(w.job,p.at.asLong(),"共享负载 "+r.id,delay,w.now);
        if (!delay.isEmpty()) {faults.add(p.key+" "+delay);return null;}
        // Constrained inputs first so that a broad tag doesn't take a unique material.
        ingredients.sort(Comparator.comparingInt(i->i.getItems().length));
        var free=pool.clone();
        var rows=new ListTag();
        var reagents=new ArrayList<Reagent>();
        if (!liquids(p,r,rows,free,reagents)) return null;
        Map<Integer,Integer> loans=taught==null?Map.of():LessonReturns.borrow(taught,stock,free,rows);
        if (loans==null) {
            if (faults.size()<16) faults.add(p.key+" 请在登记仓库备齐示范模具 "+taught.getCompound("Retained")+"，保留库存不外借");
            return null;
        }
        var missing=new ArrayList<Shortfall>();
        double scarcity=0;
        int[][] planned=null;
        if (ingredients.size()>1 && ingredients.size()<=7 && free.length<=128) {
            var sizes=ingredients.stream().mapToInt(i->i.getAmount()).toArray();
            planned=FactoryTrace.Allocation.tryPlan(free,sizes,(role,i)->{
                var item=stock.get(i).kind();
                return ingredients.get(role).test(item.copyWithCount(sizes[role])) && p.itemDock(item.copyWithCount(1))!=null;
            });
        }
        int role=-1;
        for (var ingredient:ingredients) {
            role++;
            int need=ingredient.getAmount();
            if (need<=0 || need>64) return null;
            int remaining=need;
            for (int i=0;i<free.length && remaining>0;i++) {
                var src=stock.get(i);
                if (free[i]<=0 || !ingredient.test(src.kind().copyWithCount(need))) continue;
                int n=planned==null?Math.min(free[i],remaining):planned[role][i];
                if (n==0) continue;
                if (p.itemDock(src.kind().copyWithCount(n))==null) {
                    faults.add(p.key+" 有实物但输入仓拒收 "+src.kind().getHoverName().getString());
                    continue;
                }
                scarcity+=40.0*n/free[i]+bids.getOrDefault(src.key(),0.0);
                free[i]-=n;
                remaining-=n;
                rows.add(row(src,n));
            }
            if (remaining>0) {
                missing.add(new Shortfall(ingredient.ingredient(),remaining));
                if (!comparing) inquiry.shortage(p,r,ingredient.ingredient(),remaining);
            }
        }
        double base=eu*(double)r.duration;
        double risk=FactoryReview.risk(w.band.workOrder,w.level.dimension().location().toString(),p.at.asLong(),r.id.toString(),w.now,r.duration);
        double learned=MethodTrial.preference(w,p,r.id.toString());
        if (learned==0) learned=ShopWitness.preference(w,p,r.id.toString());
        if (learned<0 && missing.isEmpty() && reagents.isEmpty() && w.job.contains("LastLesson"))
            learned+=MethodTrial.sequence(w,p,r.id.toString(),rows);
        learned+=lesson.bonus(p.key,r.id.toString());
        learned+=SignedProcess.continuation(w,p,r.id.toString(),rows);
        String layout=p.machine.getRecipeType()+"/"+p.voltage+"/"+eu+"/"+p.inputs.size()+"/"+p.outputs.size()+"/"+p.sources.size()+"/"+p.drains.size()
                +"/"+r.getInputContents(ITEM).size()+"/"+r.getInputContents(FLUID).size()+"/"+fluid+"/"+p.circuit.getDamageValue()
                +"/"+(NeoCivilCompat.hasData(p.circuit)?NeoCivilCompat.data(p.circuit).hashCode():0);
        int overhead=FactoryReview.overhead(w.band.workOrder,w.level.dimension().location().toString(),p.at.asLong(),
                r.id.toString(),layout,w.now,r.duration);
        // Compare useful yield, including the partly used final batch. The executor
        // still orders just one real cycle and replans on the measured output.
        double useful=FactoryReview.usefulYield(expected,quantity);
        double cost=(r.duration+overhead+risk+learned+FactoryOffice.delay(w,p,r.duration)+base/64+Math.max(0,base-p.energy)/8+scarcity+rows.size()*12
                +CrewBrain.route(w.hand,p.at))/useful;
        var estimate=FactoryOutlook.estimate(rows,quantity,expected,eu,r.duration,p.energy);
        cost+=estimate.effort();
        int outage=p.machine instanceof SimpleTieredMachine mill
                ?FactoryTrace.outageRisk(w.job,p.key,p.at,r.id.toString(),w.now,p.energy,
                        mill.energyContainer.getInputPerSec(),eu,r.duration):0;
        cost+=outage/useful;
        var scenario=new FactoryScenario(estimate,p.at.asLong(),p.energy,r.duration,pool,free);
        loans.forEach(scenario::loan);
        if (r.getInputContents(FLUID).size()==1 && reagents.isEmpty() && !rows.isEmpty()
                && rows.getCompound(0).contains("mB") && (rows.size()==1 || !rows.getCompound(1).contains("mB"))
                && GtPart.fluid(r.getInputContents(FLUID).get(0).content) instanceof GtPart.Fluid feed) {
            var first=rows.getCompound(0);
            var sample=NeoCivilCompat.item(first);
            var kind=FluidUtil.getFluidContained(sample).orElse(FluidStack.EMPTY);
            long initial=0;
            for (var tanks:p.tanks(true)) for (int i=0;i<tanks.getTanks();i++) {
                var value=tanks.getFluidInTank(i);
                if (kind.isFluidEqual(value)) initial+=value.getAmount();
            }
            for (int i=0;i<stock.size();i++) {
                var src=stock.get(i);
                if (src.key().equals(first.getString("From")) && CrewOrder.same(src.kind(),sample)) {
                    scenario.singleReagent(feed.getAmount(),initial,i,first.getInt("mB"));
                    break;
                }
            }
        }
        if (reagents.isEmpty() && rows.stream().noneMatch(row->((CompoundTag)row).contains("mB")))
            FactoryLiquid.budget(p,r,scenario);
        var destination=path.size()>1?w.site("仓库"):w.site(fluid?w.job.getString("Tank"):"交付箱");
        int wait=FactoryDelays.risk(w.band.workOrder,w.level.dimension().location().toString(),p.at.asLong(),r.id.toString(),w.now);
        String title=fluid?liquid.getDisplayName().getString():target.getHoverName().getString();
        cost+=scenario.transport(p.key+" "+title,w.hand.blockPosition(),rows,
                key->key.startsWith("@")?locations.get(key):w.site(key),!missing.isEmpty() || !reagents.isEmpty(),p.at,destination,wait,w.hand)/useful;
        StringJoiner partners=new StringJoiner("、");
        for (var raw:rows) {
            var row=(CompoundTag)raw;
            String from=row.getString("From");
            if (names.containsKey(from)) partners.add(names.get(from)+"供"+row.getInt("Qty")+"×"+NeoCivilCompat.item(row).getHoverName().getString());
        }
        var name=(partners.length()==0?"":partners+" → ")+p.key+" "+r.id;
        name+=lesson.reason(p.key,r.id.toString());
        if (outage>0) name+="（近期缺电，未见入电，估计多等 "+outage+" 刻）";
        if (!missing.isEmpty() || !reagents.isEmpty()) {
            Option next=null;
            for (var part:missing) {
                if (w.job.contains("Depot") && shortages.size()<32) shortages.add(part.input());
                var variants=part.input().getItems();
                if (variants.length==0) return null;
                if (path.size()==1) faults.add("缺 "+variants[0].getHoverName().getString()+" 或输入面拒收");
                Option leaf=null;
                for (int i=0;i<Math.min(8,variants.length) && budget>0;i++) {
                    var alternative=workshop==null || comparing?null:workshop.bid(variants[i],part.amount(),false,path);
                    var plan=find(variants[i],FluidStack.EMPTY,path,part.amount(),free);
                    if (alternative!=null && (plan==null || alternative.cost()<plan.cost())) plan=alternative;
                    var buy=!comparing && unknown.isEmpty()?FactoryOffice.purchase(w,variants[i],part.amount()):null;
                    if (buy!=null && (plan==null || buy.cost()<plan.cost())) plan=buy;
                    if (!comparing && unknown.isEmpty() && w.job.contains("Depot") && w.job.hasUUID("Rule")) {
                        if (supply==null) supply=new SupplyAlternatives(w);
                        plan=supply.quote(variants[i],part.amount(),plan);
                    }
                    if (plan!=null && (leaf==null || leaf.cost()>plan.cost())) leaf=plan;
                }
                if (leaf==null) {
                    if (faults.size()<16) faults.add(p.key+" "+target.getHoverName().getString()+" ← "
                            +variants[0].getHoverName().getString()+" 缺 "+part.amount()+"，没有可用上游");
                    return null;
                }
                scenario.include(leaf.scenario());
                if (leaf.scenario()!=null) leaf.scenario().accountFor(free);
                next=FactoryInquiry.first(next,leaf);
                cost+=(leaf.cost()*part.amount()+100)/useful;
            }
            for (var reagent:reagents) {
                var upstream=find(ItemStack.EMPTY,reagent.kind(),path,reagent.amount(),free);
                if (upstream==null) return null;
                scenario.include(upstream.scenario());
                if (upstream.scenario()!=null) upstream.scenario().accountFor(free);
                next=FactoryInquiry.first(next,upstream);
                cost+=(upstream.cost()*reagent.amount()+100)/useful;
            }
            next.lot().putInt("Depth",Math.max(path.size()+1,next.lot().getInt("Depth")));
            if (path.size()==1) {
                String blocked=scenario.blocked(pool,left());
                if (!blocked.isEmpty()) {faults.add(p.key+" "+blocked);return null;}
                cost+=(scenario.penalty(available,left())+scenario.exposure(supplies))/useful;
            }
            return new Option(next.lot(),cost,next.steps()+" → "+name,scenario);
        }
        if (rows.isEmpty() || rows.size()>7) return null;
        var lot=new CompoundTag();
        if (taught!=null) {
            if (!LessonReturns.matches(taught,rows)) return null;
            lot.put("Taught",taught);
            if (taught.contains("Retained")) name+="，模具按票借还 "+taught.getCompound("Retained");
            if (taught.contains("Byproducts")) name+="，逐件收回副产物 "+taught.getCompound("Byproducts");
        }
        if (fluid) {
            if (rows.size()>=7) return null;
            int max=0;
            for (var out:r.getOutputContents(FLUID)) if (GtPart.fluid(out.content) instanceof GtPart.Fluid f
                    && f.getStacks().length==1 && liquid.isFluidEqual(f.getStacks()[0])) {
                max+=fluidAmount(f);
                if (out.chance==out.maxChance) lot.putBoolean("Guaranteed",true);
            }
            int carry=path.size()==1?Math.min(max,w.job.getInt("Need")):max;
            lot.putInt("CarryMB",carry);
            if (path.size()>1) lot.put("Reagent",NeoCivilCompat.save(liquid));
            for (int i=0;i<free.length;i++) {
                var src=stock.get(i);
                if (free[i]<=0 || src.key().startsWith("@") || !FluidDelivery.canCarry(src.kind(),liquid,carry)) continue;
                var carrier=row(src,1);
                carrier.putBoolean("Carrier",true);
                rows.add(carrier);
                lot.putInt("Carrier",rows.size());
                break;
            }
            if (!lot.contains("Carrier")) { faults.add("缺能装 "+carry+" mB 的空桶或储液单元"); return null; }
        }
        FactoryOutlook.plan(lot,estimate);
        if (!r.getInputContents(FLUID).isEmpty()) {
            lot.put("TankRead",FactoryLiquid.snapshot(p));
            var needs=new ListTag();
            for (var entry:r.getInputContents(FLUID)) {
                var input=GtPart.fluid(entry.content);
                var variants=input.getStacks();
                if (variants.length!=1 || variants[0].isEmpty()) break;
                needs.add(NeoCivilCompat.save(variants[0].copyWithAmount(input.getAmount())));
            }
            if (needs.size()==r.getInputContents(FLUID).size()) lot.put("LiquidNeeds",needs);
        }
        if (!fluid && !(p.machine instanceof SimpleTieredMachine)
                && rows.stream().noneMatch(row->((CompoundTag)row).contains("mB"))) {
            var hatches=FactoryLiquid.hatches(p,r);
            if (hatches!=null && !hatches.isEmpty()) lot.put("Hatches",hatches);
        }
        lot.putLongArray("Locks",p.locks.stream().mapToLong(Long::longValue).toArray());
        lot.putInt("Depth",path.size());
        lot.putString("Key",p.key);
        lot.putLong("At",p.at.asLong());
        lot.putString("World",w.level.dimension().location().toString());
        lot.putString("Ports",p.fingerprint());
        if (!p.circuit.isEmpty() && p.machine instanceof SimpleTieredMachine)
            lot.put("QuotedFixture",NeoCivilCompat.save(p.circuit.copyWithCount(1)));
        lot.putString("Recipe",r.id.toString());
        lot.putString("Layout",layout);
        lot.putInt("BaseTime",r.duration);
        lot.putInt("Required",quantity);
        if (!fluid && expected>=1 && expected==Math.floor(expected)) {
            lot.putInt("YieldEach",(int)expected);
            var output=r.getOutputContents(ITEM);
            if (output.size()==1 && output.get(0).chance==output.get(0).maxChance && r.outputs.size()==1)
                lot.putBoolean("ExactOutput",true);
        }
        if (!fluid) for (var out:r.getOutputContents(ITEM)) {
            if (out.chance<=0 || out.chance>=out.maxChance || !(GtPart.item(out.content) instanceof GtPart.Item product)
                    || product.getItems().length!=1 || !CrewOrder.same(product.getItems()[0],target)) continue;
            lot.putInt("Roll",out.chance);
            lot.putInt("RollMax",out.maxChance);
            name+="（基础概率 "+out.chance+"/"+out.maxChance+"，按实收清点）";
            break;
        }
        if (overhead>0) name+="（同线类似工序预计多等 "+overhead+" 刻）";
        lot.putLong("EU",eu);
        if (p.machine instanceof SimpleTieredMachine mill) {
            // A volunteer can walk away between offers. A long cycle needs time to call them back
            // before GT loses progress. Leave a little headroom for a real network packet.
            long capacity=mill.energyContainer.getEnergyCapacity();
            long low=Math.min(capacity*4/5,eu*Math.min(100L,Math.max(20,r.duration)));
            lot.putLong("ReserveEU",low);
            lot.putLong("StopEU",Math.min(capacity,Math.max(1024L,low*2)));
        }
        lot.put("Goal",NeoCivilCompat.save(target.copyWithCount(1)));
        lot.put("Rows",rows);
        if (path.size()==1) cost+=(scenario.penalty(available,left())+scenario.exposure(supplies))/useful;
        return new Option(lot,cost,name+" 预计每批 "+String.format(Locale.ROOT,"%.2f",expected)
                +(fluid?" mB，基础 ":" 件，基础 ")+eu+" EU/t，储能 "+p.energy+" EU",scenario);
    }

    static CompoundTag row(Stock src,int amount) {
        var n=NeoCivilCompat.save(src.kind());
        n.putString("From",src.key());
        n.putInt("Qty",amount);
        return n;
    }

    private boolean liquids(IndustryPort p,GTRecipe r,ListTag rows,int[] free,List<Reagent> missing) {
        if (r.getInputContents(FLUID).isEmpty()) return true;
        if (p.sources.isEmpty()) { faults.add(p.key+" 无流体输入面"); return false; }
        var contents=new ArrayList<FluidStack>();
        for (var tank:p.tanks(true)) for (int i=0;i<tank.getTanks();i++) contents.add(tank.getFluidInTank(i).copy());
        for (var entry:r.getInputContents(FLUID)) {
            if (entry.chance<=0 || entry.chance!=entry.maxChance || !(GtPart.fluid(entry.content) instanceof GtPart.Fluid fluid)) return false;
            int need=fluidAmount(fluid);
            for (var stack:contents) {
                if (stack.isEmpty() || !fluid.test(stack)) continue;
                int n=Math.min(need,stack.getAmount());
                stack.shrink(n);
                need-=n;
            }
            for (int i=0;i<free.length && need>0;i++) {
                var src=stock.get(i);
                if (free[i]<=0) continue;
                var liquid=FluidUtil.getFluidContained(src.kind()).orElse(FluidStack.EMPTY);
                if (liquid.isEmpty() || !fluid.test(liquid) || p.fluidDock(src.kind(),liquid.getAmount())==null) continue;
                while (free[i]>0 && need>0 && rows.size()<7) {
                    var n=row(src,1);
                    n.putInt("mB",liquid.getAmount());
                    rows.add(n);
                    free[i]--;
                    need-=liquid.getAmount();
                }
            }
            if (need>0) {
                var kinds=fluid.getStacks();
                faults.add("缺 "+(kinds.length==0?"流体":kinds[0].getDisplayName().getString())+" "+need+" mB 或容器不匹配");
                if (kinds.length!=1 || kinds[0].isEmpty()) return false;
                missing.add(new Reagent(kinds[0],need));
            }
        }
        return true;
    }

    private static boolean drainReady(IndustryPort p,GTRecipe r) {
        if (r.getOutputContents(FLUID).isEmpty()) return true;
        if (p.drains.isEmpty()) return false;
        var assigned=new BitSet();
        for (var entry:r.getOutputContents(FLUID)) {
            if (!(GtPart.fluid(entry.content) instanceof GtPart.Fluid f) || f.getStacks().length==0) return false;
            int slot=0;
            boolean found=false;
            scan: for (var tank:p.tanks(false)) for (int i=0;i<tank.getTanks();i++,slot++) {
                var here=tank.getFluidInTank(i);
                if (!assigned.get(slot) && (here.isEmpty() || here.isFluidEqual(f.getStacks()[0]))
                        && tank.getTankCapacity(i)-here.getAmount()>=fluidAmount(f)) {
                    assigned.set(slot);
                    found=true;
                    break scan;
                }
            }
            if (!found) return false;
        }
        return true;
    }
}
