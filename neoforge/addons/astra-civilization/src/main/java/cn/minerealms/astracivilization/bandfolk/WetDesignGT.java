package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.recipe.kind.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.OverclockingLogic;
import net.neoforged.neoforge.fluids.crafting.FluidIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import com.gregtechceu.gtceu.common.block.CableBlock;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;

/** Isolated production cells. No unattended feeds, voiding or creative fluid sources. */
final class WetDesignGT {
    private static final ItemRecipeCapability ITEM=ItemRecipeCapability.CAP;
    private static final FluidRecipeCapability FLUID=FluidRecipeCapability.CAP;
    private static final List<MachineDefinition[]> UNITS=List.of(GTMachines.CHEMICAL_REACTOR,GTMachines.MIXER,
            GTMachines.CHEMICAL_BATH,GTMachines.ORE_WASHER,GTMachines.ELECTROLYZER,GTMachines.CENTRIFUGE,
            GTMachines.EXTRACTOR,GTMachines.DISTILLERY,GTMachines.FERMENTER,GTMachines.THERMAL_CENTRIFUGE,
            GTMachines.WIREMILL,GTMachines.ALLOY_SMELTER,GTMachines.MACERATOR);
    private WetDesignGT() {}

    record Sheet(GTRecipe recipe,List<ItemStack> solids,List<FluidStack> feeds,List<ItemStack> products,
                 List<FluidStack> drains,int circuit,List<String> outputs) {
        String notes() {
            var need=new StringJoiner("、");
            for (var item:solids) need.add(item.getHoverName().getString()+" ×"+item.getCount());
            for (var f:feeds) need.add(label(f));
            if (circuit>=0) need.add("电路 "+circuit);
            var returns=new StringJoiner("、");
            for (var out:drains) if (feeds.stream().anyMatch(f->f.isFluidEqual(out))) returns.add(label(out));
            return recipe.id+" 每批启动 "+need+" → "+String.join("、",outputs)
                    +(returns.length()==0?"":"。可回流上限 "+returns+"，确认回收后才可抵扣");
        }
    }

    record Design(Sheet sheet,LinePlan plan,String problem,long load,int loss,long headroom,int ticks) {
        void describe(ServerPlayer p) {
            p.sendSystemMessage(Component.literal(sheet.notes()));
            if (plan==null) return;
            p.sendSystemMessage(Component.literal("预计 "+load+" EU/t × "+ticks+"t。单格进线每安损耗 "+loss
                    +" EU，按一安进线估算余量 "+headroom+" EU/t。概率产物按最大值留空，按实收结算。"));
            p.sendSystemMessage(Component.literal("站在机器正面，左侧原料箱与输入罐，右侧交付箱与输出罐，后方副产物桶。"
                    +"罐按清单分开，不直连。请核对介质与罐材质，用装液容器备料，登记仓库、成品仓、交付箱或流体交付罐及机器。"));
            p.sendSystemMessage(Component.literal("持目标样品 /ia crew 试车 机器 "+sheet.recipe.id+"，流体目标再加 空格 流体"));
        }
    }

    static GTRecipe byId(ServerLevel level,String key) {
        var id=ResourceLocation.tryParse(key);
        if (id==null || !(level.getRecipeManager().byKey(id).map(net.minecraft.world.item.crafting.RecipeHolder::value).orElse(null) instanceof GTRecipe r))
            throw new IllegalArgumentException("未找到本服格雷配方 "+key+"，请确认配方 ID");
        return r;
    }

    static Design design(ServerLevel level,ItemStack held,String[] words) {
        if (words.length<2 || words.length>4)
            throw new IllegalArgumentException("工艺 <配方ID|物品ID|手持> [LV|MV|HV] [供电上限EU/t]");
        String tier=words.length>=3?words[2].toLowerCase(Locale.ROOT):"lv";
        LinePlan.cableMetal(tier);
        int index=switch (tier) {case "lv"->GTValues.LV;case "mv"->GTValues.MV;default->GTValues.HV;};
        long budget=words.length>=4?LineDesignGT.number(words[3],0):GTValues.V[index];
        var id=ResourceLocation.tryParse(words[1]);
        if (id!=null && level.getRecipeManager().byKey(id).map(net.minecraft.world.item.crafting.RecipeHolder::value).orElse(null) instanceof GTRecipe r)
            return draw(r,tier,index,budget);
        var item=LineDesignGT.product(words[1],held);
        var liquid=words[1].equals("手持")?FluidUtil.getFluidContained(item).orElse(FluidStack.EMPTY):FluidStack.EMPTY;
        // Search by output in the existing per-datapack index. No new scan per worker or tick.
        Design best=null;
        int checked=0;
        search:
        for (var units:UNITS) {
            if (units[index]==null) continue;
            for (var type:units[index].getRecipeTypes()) for (var candidate:liquid.isEmpty()
                    ?ProcessPlanner.candidates(level,type,item):ProcessPlanner.candidates(level,type,liquid)) {
                if (++checked>96) break search;
                try {
                    var next=draw(candidate,tier,index,budget);
                    if (liquid.isEmpty()?next.sheet.products.stream().noneMatch(it->CrewOrder.same(it,item))
                            :next.sheet.drains.stream().noneMatch(liquid::isFluidEqual)) continue;
                    if (best==null || cost(next)<cost(best) || cost(next)==cost(best)
                            && next.sheet.recipe.id.compareTo(best.sheet.recipe.id)<0) best=next;
                } catch (IllegalArgumentException unsupported) { /* A different recipe can still fit. */ }
            }
        }
        if (best==null) throw new IllegalArgumentException("本档没有支持的候选，请指定配方 ID 核对电压、催化剂和设备要求");
        return best;
    }

    private static long cost(Design d) {
        return (d.problem.isEmpty()?0:1L<<50)+d.load*d.ticks+40L*(d.sheet.feeds.size()+d.sheet.solids.size());
    }

    private static String label(FluidStack fluid) { return fluid.getDisplayName().getString()+" "+fluid.getAmount()+" mB"; }

    static Sheet describe(GTRecipe r) {
        if (r.getInputEUt().getTotalEU()<=0 || !r.conditions.isEmpty() || r.tickInputs.size()!=1 || !r.tickOutputs.isEmpty()
                || r.inputs.keySet().stream().anyMatch(k->k!=ITEM && k!=FLUID)
                || r.outputs.keySet().stream().anyMatch(k->k!=ITEM && k!=FLUID))
            throw new IllegalArgumentException("有额外工艺条件或动态耗材，请人工核对 "+r.id);
        var solids=new ArrayList<ItemStack>();
        var products=new ArrayList<ItemStack>();
        var feeds=new ArrayList<FluidStack>();
        var drains=new ArrayList<FluidStack>();
        var labels=new ArrayList<String>();
        int circuit=-1;
        for (boolean output:new boolean[]{false,true}) {
            for (var e:output?r.getOutputContents(ITEM):r.getInputContents(ITEM)) {
                if (!(e.content instanceof Ingredient i) || i.getItems().length==0)
                    throw new IllegalArgumentException("无法读取原料 "+r.id);
                if (!output && e.chance==0) {
                    int match=-1;
                    for (int v=0;v<=32;v++) if (i.test(IntCircuitIngredient.circuit(v).getItems()[0])) { match=v;break; }
                    if (match<0 || circuit>=0) throw new IllegalArgumentException("固定催化剂需人工安排");
                    circuit=match;
                    continue;
                }
                var stack=i.getItems()[0].copy();
                stack.setCount(1);
                if (stack.isEmpty() || stack.getCount()>stack.getMaxStackSize() || output && i.getItems().length!=1
                        || e.chance<=0 || !output && e.chance!=e.maxChance)
                    throw new IllegalArgumentException("不支持此物品规格 "+r.id);
                (output?products:solids).add(stack);
                if (output) labels.add(stack.getHoverName().getString()+" ×"+stack.getCount()+odds(e.chance,e.maxChance));
            }
            for (var e:output?r.getOutputContents(FLUID):r.getInputContents(FLUID)) {
                if (!(e.content instanceof FluidIngredient f) || f.getStacks().length!=1 || f.getStacks()[0].getAmount()<=0
                        || e.chance<=0 || !output && e.chance!=e.maxChance)
                    throw new IllegalArgumentException("流体配方需确认具体介质和定量输入");
                var fluid=f.getStacks()[0].copy();
                (output?drains:feeds).add(fluid);
                if (output) labels.add(label(fluid)+odds(e.chance,e.maxChance));
            }
        }
        if (solids.size()+feeds.size()>7 || labels.isEmpty() || solids.isEmpty() && feeds.isEmpty())
            throw new IllegalArgumentException("超过单批货袋容量或无有效产物");
        return new Sheet(r,solids,feeds,products,drains,circuit,labels);
    }

    private static String odds(int chance,int max) {
        if (chance==max) return "";
        if (max<=0 || chance>max) throw new IllegalArgumentException("概率信息不明确");
        return String.format(Locale.ROOT,"（基础 %.2f%%）",chance*100.0/max);
    }

    static Design draw(GTRecipe r,String tier,int index,long budget) {
        var sheet=describe(r);
        MachineDefinition machine=null;
        for (var units:UNITS) if (units[index]!=null && Arrays.asList(units[index].getRecipeTypes()).contains(r.getType())) {
            machine=units[index]; break;
        }
        if (machine==null) return new Design(sheet,null,"该工艺需既有设备，登记成型控制器后用 /ia crew 联检 机器 "+r.id
                +"。本批基础 "+r.getInputEUt().getTotalEU()+" EU/t，需物品输出 "+sheet.products.size()+" 格、液体输出 "+sheet.drains.size()+" 路",0,0,0,0);
        long voltage=GTValues.V[index];
        if (r.getInputEUt().amperage()!=1 || r.getInputEUt().voltage()>voltage)
            throw new IllegalArgumentException("设备电压不足或需多安供电，配方基础 "+r.getInputEUt().getTotalEU()+" EU/t");
        var adjusted=OverclockingLogic.NON_PERFECT_OVERCLOCK.getModifier(null,r,voltage,false).apply(r.copy());
        if (adjusted==null || adjusted.duration<1) throw new IllegalArgumentException("不能核算超频工况");
        long load=adjusted.getInputEUt().getTotalEU();
        var wire=LinePlan.resolve("gtceu:"+LinePlan.cableMetal(tier)+"_double_cable");
        if (!(wire instanceof CableBlock cable)) throw new IllegalArgumentException("无法验证进线");
        var props=cable.createProperties(wire.defaultBlockState(),new ItemStack(wire));
        int loss=props.getLossPerBlock();
        long spare=Math.min(voltage,budget)-loss-load;
        String issue=spare<0 || voltage>props.getVoltage() || props.getAmperage()<1
                ?"供电或扣除线损后的余量不足，缺 "+Math.max(-spare,0)+" EU/t":"";
        var cells=new ArrayList<LinePlan.Cell>();
        cells.add(new LinePlan.Cell(BlockPos.ZERO,machine.getBlock(),Direction.SOUTH,Direction.EAST,false,sheet.circuit,0));
        cells.add(new LinePlan.Cell(BlockPos.ZERO.north(),wire,Direction.UP,Direction.UP,false,-1,LinePlan.bit(Direction.SOUTH)));
        for (int sign:new int[]{-1,1}) {
            cells.add(storage(new BlockPos(sign*2,0,0),Blocks.BARREL));
            var liquids=sign<0?sheet.feeds:sheet.drains;
            for (int i=0;i<liquids.size();i++) {
                var fluid=liquids.get(i);
                if (fluid.getAmount()>32000) issue="单路超过 32000 mB，请另行选罐";
                cells.add(storage(new BlockPos(sign*2,0,-i-1),GTMachines.STAINLESS_STEEL_DRUM.getBlock()));
            }
        }
        cells.add(storage(new BlockPos(1,0,-2),Blocks.BARREL));
        return new Design(sheet,new LinePlan(tier.toUpperCase(Locale.ROOT)+" 试车工位",List.copyOf(cells)),issue,load,loss,spare,adjusted.duration);
    }

    private static LinePlan.Cell storage(BlockPos at,net.minecraft.world.level.block.Block block) {
        var front=Direction.UP;
        var state=block.defaultBlockState();
        for (var property:state.getProperties()) if (property instanceof net.minecraft.world.level.block.state.properties.DirectionProperty facing
                && property.getName().equals("facing") && !facing.getPossibleValues().contains(front)) front=state.getValue(facing);
        return new LinePlan.Cell(at,block,front,Direction.UP,false,-1,0);
    }
}
