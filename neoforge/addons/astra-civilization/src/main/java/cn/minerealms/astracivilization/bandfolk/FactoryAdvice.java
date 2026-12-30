package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import java.util.*;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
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

    private static List<Rule> rules(ServerLevel l,GTRecipeType type,ItemStack target) {
        var result=new ArrayList<Rule>();
        var items=ItemRecipeCapability.CAP;
        int checked=0;
        for (var recipe:FactoryGT.candidates(l,type,target)) {
            if (++checked>32 || result.size()>=16) break;
            if (recipe.inputs.size()!=1 || recipe.outputs.size()!=1 || !recipe.conditions.isEmpty()
                    || !recipe.tickOutputs.isEmpty() || recipe.tickInputs.size()!=1 || recipe.duration<=0
                    || recipe.getInputEUt().getTotalEU()<=0 || !recipe.getTickInputContents(items).isEmpty()) continue;
            var outputs=recipe.getOutputContents(items);
            if (outputs.size()!=1) continue;
            var output=outputs.get(0);
            if (output.chance<=0 || output.chance!=output.maxChance || !(output.content instanceof SizedIngredient product)) continue;
            var values=product.getItems();
            if (values.length!=1 || !FactoryLine.same(values[0],target)) continue;
            var inputs=new ArrayList<Input>();
            var fixed=new ArrayList<Input>();
            boolean valid=true;
            for (var entry:recipe.getInputContents(items)) {
                if (!(entry.content instanceof SizedIngredient in) || entry.chance!=0 && entry.chance!=entry.maxChance) {
                    valid=false;
                    break;
                }
                int n=in.count();
                if (n<=0 || n>64) {valid=false;break;}
                var feed=new Input(n,in.getItems(),in.ingredient()::test);
                (entry.chance==0?fixed:inputs).add(feed);
            }
            if (!valid || inputs.isEmpty() || inputs.size()>7) continue;
            inputs.sort(Comparator.comparingInt(in->in.variants().length));
            result.add(new Rule(recipe.id.toString(),product.count(),recipe.duration,recipe.getInputEUt().voltage(),
                    recipe.getInputEUt().getTotalEU(),inputs,fixed));
        }
        return result;
    }

    static void diagnose(FactoryLine w,List<Stock> stock,int left) {
        var stations=new ArrayList<FactoryGuide.Station<GTRecipeType>>();
        String missing="";
        for (var key:CrewOrders.MACHINES) {
            if (!w.team.workOrder.contains(key)) continue;
            var pos=CrewOrders.site(w.l,w.team,key);
            var m=pos==null || !pos.closerToCenterThan(w.actor.position(),48)?null:FactoryGT.machine(w.l,pos,w.team.commander);
            if (m==null) {missing=key+" 不在可查范围";continue;}
            var issues=new LinkedHashMap<String,String>();
            var side=CrewOrders.face(w.team,key);
            if (!m.getRecipeLogic().isWorkingEnabled()) issues.put("Switch","工作开关已关闭");
            if (!FactoryGT.idle(m) || !FactoryGT.receipt(w.l,pos).isEmpty()) issues.put("Busy","等待原批结清");
            var inlet=FactoryGT.input(w.l,m,side);
            if (inlet==null) issues.put("Input","重新登记可用输入面");
            if (!m.importItems.isEmpty()) issues.put("Feed","核查输入余料");
            if (!m.exportItems.isEmpty() || m.isAutoOutputItems()) issues.put("Output","清空产物并关闭自动输出");
            var circuit=m.getCircuitInventory();
            var setting=circuit==null || circuit.getSlots()==0?ItemStack.EMPTY:circuit.getStackInSlot(0);
            var supply=new FactoryPower(w.l,m,w.team.commander,at->at.closerToCenterThan(w.actor.position(),48));
            stations.add(new FactoryGuide.Station<>(m.getRecipeType(),key+" "+pos.toShortString(),m.getOverclockVoltage(),
                    m.energyContainer.getEnergyStored(),0,setting,issues,supply,item->inlet!=null
                            && net.neoforged.neoforge.items.ItemHandlerHelper.insertItemStacked(inlet,item,true).isEmpty()));
        }
        new FactoryTrace(stock,guide(w.l,stations)).diagnose(w.job,w.goal,w.job.getInt("Target")-w.job.getInt("Count"),
                left,w.l.getGameTime(),missing);
    }
}
