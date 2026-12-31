package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

/** Bid hand production against machines using the same observations. No live container is read by the search. */
final class AdaptiveMethods {
    private final CrewOrder w;
    private final Map<Item,Integer> local=new HashMap<>(),total=new HashMap<>();
    private final boolean bench,furnace;
    private final Map<Item,CompoundTag> smelting=new HashMap<>();
    private int quotes=12;
    private WorkshopRecipes recipes;

    AdaptiveMethods(CrewOrder w,List<ProcessPlanner.Stock> stock) {
        this.w=w;
        for (var src:stock) {
            if (src.key().startsWith("@") || !WorkshopRecipes.plain(src.kind())) continue;
            total.merge(src.kind().getItem(),src.amount(),Integer::sum);
            if (src.key().equals(Workshop.BOX)) local.merge(src.kind().getItem(),src.amount(),Integer::sum);
        }
        var at=w.site(Workshop.BOX);
        boolean table=false,oven=false;
        if (at!=null && ProductionChain.permitted(w,Workshop.BOX)) {
            for (var dir:Direction.Plane.HORIZONTAL) {
                var p=at.relative(dir);
                if (!w.level.hasChunkAt(p) || !CrewSpace.mayUse(w.level,p,w.band.commander)) continue;
                var state=w.level.getBlockState(p);
                if (state.is(Blocks.CRAFTING_TABLE)) table=true;
                if (state.is(Blocks.FURNACE) && p.equals(w.site(WorkshopFurnace.KEY))
                        && ProductionChain.permitted(w,WorkshopFurnace.KEY)) oven=true;
            }
        }
        bench=table;
        furnace=oven;
    }

    ProcessPlanner.Option bid(ItemStack sample,int need,boolean finalProduct,List<Object> ancestors) {
        if (!WorkshopRecipes.plain(sample) || need<1 || quotes--<=0 || ancestors.contains(sample.getItem())) return null;
        Item kind=sample.getItem();
        int have=total.getOrDefault(kind,0);
        int n=finalProduct?need:need+have;
        if (n>sample.getMaxStackSize()) return null;
        // A parent product must never be disassembled to make one of its own inputs.
        var supply=new HashMap<>(total);
        var staging=new HashMap<>(local);
        for (Object key:ancestors) if (key instanceof Item it) { supply.remove(it);staging.remove(it); }
        String how;
        double cost;
        if (have>=n) {
            cost=1;
            how="协作现货";
        } else {
            if (!bench && !furnace) return null;
            if (recipes==null) recipes=new WorkshopRecipes(w.level,w.hand.mind.lessons);
            var route=recipes.plan(kind,n,staging,supply);
            if (route.missing==null && route.next!=null && bench) {
                how="工作台 "+route.next.getString("Recipe");
                cost=20+Math.max(1,route.cost())*6;
            } else {
                if (!furnace || route.missing==null) return null;
                var step=smelting.computeIfAbsent(kind,k->{
                    var result=WorkshopFurnace.find(w.level,k,total);
                    return result==null?new CompoundTag():result;
                });
                if (step.isEmpty() || supply.getOrDefault(WorkshopRecipes.item(step.getString("Raw")),0)<1) return null;
                how="熔炉 "+step.getString("Recipe");
                cost=230;
                // Replan after each real firing instead of reserving fuel for an entire imaginary stack.
                n=have+1;
            }
        }
        var action=new CompoundTag();
        action.put("BenchItem",sample.copyWithCount(1).save(NeoCivilCompat.REGISTRIES));
        action.putInt("ToStage",n);
        action.putBoolean("ToCustomer",finalProduct);
        return new ProcessPlanner.Option(action,cost,how+" 补 "+sample.getHoverName().getString()+" 至 "+n);
    }

    static void start(CrewOrder w,CompoundTag action,String steps) {
        var item=NeoCivilCompat.item(action.getCompound("BenchItem"));
        boolean end=action.getBoolean("ToCustomer");
        if (!w.bag.isEmpty() || !ProductionChain.permitted(w,Workshop.BOX)
                || !Workshop.begin(w,item,action.getInt("ToStage"),end?"交货":"联产复查")) {
            w.pause("协作条件已变化，核对货袋或协作箱");
            return;
        }
        w.job.remove("Industrial");
        w.job.remove("Blackout");
        w.job.remove("Inspecting");
        w.job.putInt("Bridges",w.job.getInt("Bridges")+1);
        TaskTrace.record(w,"改用",steps);
        w.stage("清点");
    }
}
