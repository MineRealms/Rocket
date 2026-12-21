package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import java.util.*;

import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;

/** Bounded backward search. A quote is never a stack of freight. Replan after every physical cycle. */
final class ProcessPlanner {
    private static final ItemRecipeCapability ITEM=ItemRecipeCapability.CAP;
    private static final FluidRecipeCapability FLUID=FluidRecipeCapability.CAP;
    private final CrewOrder w;
    private final List<IndustryPort> ports=new ArrayList<>();
    private final List<Stock> stock=new ArrayList<>();
    private final Map<Object,Map<Item,List<GTRecipe>>> recipes=new HashMap<>();
    private final Map<String,Double> bids=new HashMap<>();
    private final Map<String,String> names=new HashMap<>();
    private final Set<String> faults=new LinkedHashSet<>();
    private int budget=64;
    private IndustryPort starved;
    record Stock(String key,ItemStack kind,int amount) {}
    record Option(CompoundTag lot,double cost,String steps) {}

    ProcessPlanner(CrewOrder w,ListTag observed) {
        this.w=w;
        for (var row:observed) {
            var n=(CompoundTag)row;
            var kind=ItemStack.of(n);
            if (!kind.isEmpty()) stock.add(new Stock(n.getString("From"),kind,n.getInt("Qty")));
        }
        var brain=new CrewBrain(w.job,w.now);
        for (var offer:CrewBrain.offers(w)) {
            var actor=offer.actor();
            if (actor==w.hand || !w.hand.blockPosition().closerToCenterThan(actor.position(),32)) continue;
            double bid=brain.cost(actor,w.hand.blockPosition(),"联产备料",null);
            if (!Double.isFinite(bid)) continue;
            String key="@"+actor.getUUID();
            bids.put(key,Math.max(0,bid)+10);
            names.put(key,actor.getName().getString());
            stock.add(new Stock(key,offer.stock().copyWithCount(1),offer.stock().getCount()));
        }
        stock.sort(Comparator.comparingDouble(s->bids.getOrDefault(s.key(),0.0)));
        for (var key:ProductionChain.MILLS) {
            if (!w.book.contains(key)) continue;
            var p=IndustryPort.open(w,key);
            if (p==null) { faults.add(key+" 未加载、未授权或设备不支持"); continue; }
            var reason=p.blocked();
            if (!reason.isEmpty()) faults.add(key+" "+reason);
            else if (!CycleReceipt.read(p).isEmpty()) faults.add(key+" 已有订单占用");
            else ports.add(p);
        }
    }

    Option choose() {
        var result=find(w.product,new ArrayList<>());
        if (result==null) {
            if (starved!=null) inspect(w,starved.key,128);
            String detail=faults.stream().limit(4).collect(java.util.stream.Collectors.joining("，"));
            w.pause("联产等待 "+(detail.isEmpty()?"未找到匹配规格的可执行配方，检查机器、电路与原料":detail));
        }
        return result;
    }

    static void inspect(CrewOrder w,String key,long minimum) {
        w.job.putString("Mill",key);
        w.job.putString("Inspecting",key);
        w.job.putLong("MinEU",minimum);
    }

    private Option find(ItemStack target,List<ItemStack> path) {
        if (path.size()>=3 || path.stream().anyMatch(a->CrewOrder.same(a,target)) || --budget<0) return null;
        path.add(target);
        Option best=null;
        for (var p:ports) {
            var type=p.machine.getRecipeType();
            var index=recipes.computeIfAbsent(type,k->catalog(w.level.getRecipeManager().getAllRecipesFor(type)));
            for (var recipe:index.getOrDefault(target.getItem(),List.of())) {
                double yield=yieldOf(recipe,target);
                if (yield<=0) continue;
                var option=quote(p,recipe,target,yield,path);
                if (option!=null && (best==null || option.cost()<best.cost())) best=option;
            }
        }
        path.remove(path.size()-1);
        return best;
    }

    // Only index once per machine family per survey. No recipe object survives a datapack reload.
    private static Map<Item,List<GTRecipe>> catalog(List<GTRecipe> recipes) {
        var index=new HashMap<Item,List<GTRecipe>>();
        for (var recipe:recipes) for (var out:recipe.getOutputContents(ITEM)) {
            if (out.chance<=0 || !(out.content instanceof Ingredient ingredient)) continue;
            var values=ingredient.getItems();
            if (values.length!=1) continue;
            var list=index.computeIfAbsent(values[0].getItem(),k->new ArrayList<>());
            if (list.isEmpty() || list.get(list.size()-1)!=recipe) list.add(recipe);
        }
        return index;
    }

    private static double yieldOf(GTRecipe recipe,ItemStack target) {
        double expected=0;
        for (var out:recipe.getOutputContents(ITEM)) {
            if (out.chance<=0 || out.maxChance<=0 || !(out.content instanceof Ingredient i)) continue;
            var stacks=i.getItems();
            if (stacks.length==1 && CrewOrder.same(stacks[0],target))
                expected+=stacks[0].getCount()*(double)out.chance/out.maxChance;
        }
        return expected;
    }

    private Option quote(IndustryPort p,GTRecipe r,ItemStack target,double expected,List<ItemStack> path) {
        long eu=r.getInputEUt().getTotalEU();
        if (eu<=0 || r.getInputEUt().voltage()>p.voltage || !r.conditions.isEmpty() || r.tickInputs.size()!=1 || !r.tickOutputs.isEmpty()
                || r.inputs.keySet().stream().anyMatch(k->k!=ITEM && k!=FLUID)
                || r.outputs.keySet().stream().anyMatch(k->k!=ITEM && k!=FLUID)) return null;
        if (p.energy<eu) { starved=p; faults.add(p.key+" 缺电 "+p.energy+"/"+eu+" EU"); return null; }
        if (r.getOutputContents(ITEM).size()>p.itemOutputs() || !drainReady(p,r)) {
            faults.add(p.key+" 输出槽或流体输出空间不足"); return null;
        }
        var ingredients=new ArrayList<Ingredient>();
        for (var entry:r.getInputContents(ITEM)) {
            if (!(entry.content instanceof Ingredient ingredient)) return null;
            if (entry.chance==0) {
                if (p.circuit.isEmpty() || !ingredient.test(p.circuit)) return null;
            } else if (entry.chance!=entry.maxChance || p.items==null) return null;
            else ingredients.add(ingredient);
        }
        // Constrained inputs first so that a broad tag doesn't take a unique material.
        ingredients.sort(Comparator.comparingInt(i->i.getItems().length));
        var free=stock.stream().mapToInt(Stock::amount).toArray();
        var rows=new ListTag();
        if (!liquids(p,r,rows,free)) return null;
        var missing=new ArrayList<Ingredient>();
        double scarcity=0;
        for (var ingredient:ingredients) {
            int need=ingredient instanceof SizedIngredient s?s.getAmount():1;
            if (need<=0 || need>64) return null;
            int remaining=need;
            for (int i=0;i<free.length && remaining>0;i++) {
                var src=stock.get(i);
                if (free[i]<=0 || !ingredient.test(src.kind().copyWithCount(need))) continue;
                int n=Math.min(free[i],remaining);
                if (!ItemHandlerHelper.insertItemStacked(p.items,src.kind().copyWithCount(n),true).isEmpty()) continue;
                scarcity+=40.0*n/free[i]+bids.getOrDefault(src.key(),0.0);
                free[i]-=n;
                remaining-=n;
                rows.add(row(src,n));
            }
            if (remaining>0) missing.add(ingredient);
        }
        double base=eu*(double)r.duration;
        double cost=(r.duration+base/64+Math.max(0,base-p.energy)/8+scarcity+rows.size()*12
                +CrewBrain.route(w.hand,p.at))/expected;
        StringJoiner partners=new StringJoiner("、");
        for (var raw:rows) {
            var row=(CompoundTag)raw;
            String from=row.getString("From");
            if (names.containsKey(from)) partners.add(names.get(from)+"供"+row.getInt("Qty")+"×"+ItemStack.of(row).getHoverName().getString());
        }
        var name=(partners.length()==0?"":partners+" → ")+p.key+" "+r.id;
        if (!missing.isEmpty()) {
            Option next=null;
            for (var ingredient:missing) {
                var variants=ingredient.getItems();
                if (variants.length==0) return null;
                if (path.size()==1) faults.add("缺 "+variants[0].getHoverName().getString()+" 或输入面拒收");
                Option leaf=null;
                for (int i=0;i<Math.min(8,variants.length) && budget>0;i++) {
                    var plan=find(variants[i],path);
                    if (plan!=null && (leaf==null || leaf.cost()>plan.cost())) leaf=plan;
                }
                if (leaf==null) return null;
                if (next==null) next=leaf;
                cost+=leaf.cost()+100;
            }
            return new Option(next.lot(),cost,next.steps()+" → "+name);
        }
        if (rows.isEmpty() || rows.size()>7) return null;
        var lot=new CompoundTag();
        lot.putString("Key",p.key);
        lot.putLong("At",p.at.asLong());
        lot.putString("World",w.level.dimension().location().toString());
        lot.putString("Ports",p.fingerprint());
        lot.putString("Recipe",r.id.toString());
        lot.putLong("EU",eu);
        if (p.machine instanceof SimpleTieredMachine mill) {
            // A volunteer can walk away between offers. A long cycle needs time to call them back
            // before GT loses progress. Leave a little headroom for a real network packet.
            long capacity=mill.energyContainer.getEnergyCapacity();
            long low=Math.min(capacity*4/5,eu*Math.min(100L,Math.max(20,r.duration)));
            lot.putLong("ReserveEU",low);
            lot.putLong("StopEU",Math.min(capacity,Math.max(1024L,low*2)));
        }
        lot.put("Goal",target.copyWithCount(1).save(new CompoundTag()));
        lot.put("Rows",rows);
        return new Option(lot,cost,name+" 预计每批 "+String.format(Locale.ROOT,"%.2f",expected)
                +" 件，基础 "+eu+" EU/t，储能 "+p.energy+" EU");
    }

    private static CompoundTag row(Stock src,int amount) {
        var n=src.kind().save(new CompoundTag());
        n.putString("From",src.key());
        n.putInt("Qty",amount);
        return n;
    }

    private boolean liquids(IndustryPort p,GTRecipe r,ListTag rows,int[] free) {
        if (r.getInputContents(FLUID).isEmpty()) return true;
        if (p.fluids==null) { faults.add(p.key+" 无流体输入面"); return false; }
        IFluidHandler tank=p.machine instanceof SimpleTieredMachine m?m.importFluids:p.fluids;
        var used=new int[tank.getTanks()];
        for (var entry:r.getInputContents(FLUID)) {
            if (entry.chance<=0 || entry.chance!=entry.maxChance || !(entry.content instanceof FluidIngredient fluid)) return false;
            int need=fluid.getAmount();
            for (int i=0;i<used.length && need>0;i++) {
                var stack=tank.getFluidInTank(i);
                if (stack.isEmpty() || !fluid.test(stack)) continue;
                int n=Math.min(need,stack.getAmount()-used[i]);
                used[i]+=n;
                need-=n;
            }
            for (int i=0;i<free.length && need>0;i++) {
                var src=stock.get(i);
                if (free[i]<=0) continue;
                var liquid=FluidUtil.getFluidContained(src.kind()).orElse(FluidStack.EMPTY);
                if (liquid.isEmpty() || !fluid.test(liquid) || !canEmpty(src.kind(),p,liquid.getAmount())) continue;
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
                return false;
            }
        }
        return true;
    }

    static boolean canEmpty(ItemStack held,IndustryPort p,int amount) {
        if (p.fluids==null || amount<=0 || held.getCount()!=1) return false;
        var liquid=FluidUtil.getFluidContained(held).orElse(FluidStack.EMPTY);
        return liquid.getAmount()==amount
                && p.fluids.fill(liquid,IFluidHandler.FluidAction.SIMULATE)==amount
                && FluidUtil.tryEmptyContainer(held,p.fluids,amount,null,false).isSuccess();
    }

    private static boolean drainReady(IndustryPort p,GTRecipe r) {
        if (r.getOutputContents(FLUID).isEmpty()) return true;
        if (p.effluent==null) return false;
        IFluidHandler out=p.machine instanceof SimpleTieredMachine m?m.exportFluids:p.effluent;
        // Reserve enough room for all outputs, including the maximum possible random roll.
        var slots=new boolean[out.getTanks()];
        for (var entry:r.getOutputContents(FLUID)) {
            if (!(entry.content instanceof FluidIngredient f) || f.getStacks().length==0) return false;
            int i=0;
            for (;i<slots.length;i++) {
                var here=out.getFluidInTank(i);
                if (!slots[i] && (here.isEmpty() || here.isFluidEqual(f.getStacks()[0]))
                        && out.getTankCapacity(i)-here.getAmount()>=f.getAmount()) break;
            }
            if (i==slots.length) return false;
            slots[i]=true;
        }
        return true;
    }
}
