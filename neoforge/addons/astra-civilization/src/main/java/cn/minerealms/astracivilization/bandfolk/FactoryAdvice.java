package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.crafting.FluidIngredient;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import java.util.*;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import static cn.minerealms.astracivilization.bandfolk.FactoryTrace.*;

/** Optional GT adapter. Only deterministic recipes without other resource
 * channels can be explained as complete bills of solid materials. */
final class FactoryAdvice {
    private FactoryAdvice() {}

    // Test a copy from the observed pipe on the generator's actual inlet.
    // Acceptance alone does not prove a valid recipe or a running pump.
    static String probeFuel(IFluidHandler port,FluidStack fluid) {
        return port.fill(fluid.copy(),IFluidHandler.FluidAction.SIMULATE)>0
                ?"试验进液口可收，复查泵送与燃料配方":"试验进液口拒收，核对燃料和过滤";
    }

    // Only already surveyed, spendable specimens. Never ask a container to
    // drain the original stack or imply a right to deliver to this generator.
    static String fuelStock(ServerLevel level,SimpleGeneratorMachine generator,List<Stock> stock) {
        var liquids=new ArrayList<FluidStack>();
        var names=new ArrayList<String>();
        int checked=0;
        for (var row:stock) {
            if (++checked>64) return "，燃料库存仅查部分，待核实";
            if (row.free()<=0 || row.sample().isEmpty()) continue;
            var fluid=FluidUtil.getFluidContained(row.sample().copyWithCount(1)).orElse(FluidStack.EMPTY);
            if (fluid.isEmpty()) continue;
            liquids.add(fluid);
            names.add(row.source()+" "+row.sample().getHoverName().getString());
        }
        checked=0;
        for (var holder:level.getRecipeManager().getAllRecipesFor(generator.getRecipeType())) {
            if (++checked>96) return "，发电配方仅查部分，待核实";
            var recipe=holder.value();
            var inputs=recipe.getInputContents(FluidRecipeCapability.CAP);
            if (inputs.size()!=1 || !recipe.getInputContents(ItemRecipeCapability.CAP).isEmpty()
                    || !(GtPart.fluid(inputs.get(0).content) instanceof GtPart.Fluid need)) continue;
            for (int i=0;i<liquids.size();i++) {
                var fluid=liquids.get(i);
                if (fluid.getAmount()>=need.getAmount() && need.test(fluid))
                    return "，已查可用库存有匹配燃料 "+names.get(i)+"，复核配送、进液面与授权";
            }
        }
        return "，已查可用库存未见满足单次用量的匹配燃料容器，散装和在途待核实";
    }

    static FactoryGuide<GTRecipeType> guide(ServerLevel l,List<FactoryGuide.Station<GTRecipeType>> stations) {
        var types=new LinkedHashMap<GTRecipeType,String>();
        types.put(GTRecipeTypes.COMPRESSOR_RECIPES,"压缩机");
        types.put(GTRecipeTypes.ALLOY_SMELTER_RECIPES,"合金炉");
        types.put(GTRecipeTypes.WIREMILL_RECIPES,"拉丝机");
        types.put(GTRecipeTypes.BENDER_RECIPES,"卷板机");
        types.put(GTRecipeTypes.LATHE_RECIPES,"车床");
        return new FactoryGuide<>(types,stations,(type,target)->rules(l,type,target));
    }

    static String preview(ServerLevel l,ItemStack target,String[] words) {
        return guide(l,List.of()).preview(target,words);
    }

    static List<Rule> rules(ServerLevel l,GTRecipeType type,ItemStack target) {
        var result=new ArrayList<Rule>();
        var items=ItemRecipeCapability.CAP;
        int checked=0;
        for (var recipe:ProcessPlanner.candidates(l,type,target)) {
            if (++checked>32 || result.size()>=16) break;
            if (recipe.inputs.size()!=1 || recipe.outputs.size()!=1 || !recipe.conditions.isEmpty()
                    || !recipe.tickOutputs.isEmpty() || recipe.tickInputs.size()!=1 || recipe.duration<=0
                    || recipe.getInputEUt().getTotalEU()<=0 || !recipe.getTickInputContents(items).isEmpty()) continue;
            var outputs=recipe.getOutputContents(items);
            if (outputs.size()!=1) continue;
            var output=outputs.get(0);
            if (output.chance<=0 || output.chance!=output.maxChance || !(GtPart.item(output.content) instanceof GtPart.Item product)) continue;
            var values=product.getItems();
            if (values.length!=1 || !CrewOrder.same(values[0],target)) continue;
            var inputs=new ArrayList<Input>();
            var fixed=new ArrayList<Input>();
            boolean valid=true;
            for (var entry:recipe.getInputContents(items)) {
                if (!(GtPart.item(entry.content) instanceof GtPart.Item in) || entry.chance!=0 && entry.chance!=entry.maxChance) {
                    valid=false;
                    break;
                }
                int n=in.getAmount();
                if (n<=0 || n>64) {valid=false;break;}
                var feed=new Input(n,in.getItems(),s->in.test(s.copyWithCount(n)));
                (entry.chance==0?fixed:inputs).add(feed);
            }
            if (!valid || inputs.isEmpty() || inputs.size()>7) continue;
            inputs.sort(Comparator.comparingInt(in->in.variants().length));
            result.add(new Rule(recipe.id.toString(),values[0].getCount(),recipe.duration,recipe.getInputEUt().voltage(),
                    recipe.getInputEUt().getTotalEU(),inputs,fixed));
        }
        return result;
    }

    static FactoryDispatch dispatch(CrewOrder w,boolean review) {
        var grid=new FactoryDispatch(w.level,w.band.commander,at->at.closerToCenterThan(w.hand.position(),48)
                && CrewSpace.mayUse(w.level,at,w.band.commander));
        for (var key:FactoryFleet.machines(w.book)) {
            if (!ProductionChain.permitted(w,key)) continue;
            var at=w.site(key);
            if (at==null || !at.closerToCenterThan(w.hand.position(),48) || !w.level.hasChunkAt(at)
                    || !CrewSpace.mayUse(w.level,at,w.band.commander) || !FactoryGT.allowed(w.level,at,w.band.commander)) continue;
            if (com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(w.level,at) instanceof
                    com.gregtechceu.gtceu.api.machine.SimpleTieredMachine m) {
                grid.register(m);
                if (review) grid.retest(w.job,m);
            } else if (com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(w.level,at) instanceof
                    com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine multi) {
                var port=IndustryPort.open(w,key);
                if (port==null || !port.error.isEmpty()) continue;
                grid.register(multi);
                if (review) grid.retest(w.job,multi);
            }
        }
        return grid;
    }

    static void diagnose(CrewOrder w,List<ProcessPlanner.Stock> stock,List<IndustryPort> ports,int left,String unknown) {
        var stations=new ArrayList<FactoryGuide.Station<GTRecipeType>>();
        for (var p:ports) {
            if (!p.error.isEmpty()) continue;
            var issues=new LinkedHashMap<String,String>();
            if (!p.machine.getRecipeLogic().isWorkingEnabled()) issues.put("Switch","工作开关已关闭");
            if (p.busy() || !CycleReceipt.read(p).isEmpty() || FactoryFleet.claimed(w,p)) issues.put("Busy","等待原批结清");
            if (p.inputs.isEmpty()) issues.put("Input","重新登记可用输入面");
            if (!p.emptyInput()) issues.put("Feed","核查输入余料");
            if (p.outputOccupied() || p.outputs.isEmpty()) issues.put("Output","核查输出面，腾空产物槽");
            var supply=p.machine instanceof com.gregtechceu.gtceu.api.machine.MetaMachine m
                    ?new FactoryPower(w.level,m,w.band.commander,at->at.closerToCenterThan(w.hand.position(),48)
                        && CrewSpace.mayUse(w.level,at,w.band.commander)):null;
            stations.add(new FactoryGuide.Station<>(p.machine.getRecipeType(),p.key+" "+p.at.toShortString(),p.voltage,
                    p.energy,FactoryOffice.minimum(w,p,0),p.circuit,issues,supply,item->p.itemDock(item)!=null));
        }
        var raw=stock.stream().map(s->new Stock(s.kind(),s.amount(),s.key().startsWith("@")?"协作者":s.key())).toList();
        new FactoryTrace(raw,guide(w.level,stations)).diagnose(w.job,w.product,w.job.getInt("Need"),left,w.now,unknown);
    }
}
