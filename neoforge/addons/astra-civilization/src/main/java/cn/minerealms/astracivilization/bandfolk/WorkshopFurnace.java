package cn.minerealms.astracivilization.bandfolk;

import static cn.minerealms.astracivilization.bandfolk.WorkshopRecipes.*;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import static cn.minerealms.astracivilization.bandfolk.WorkshopRecipes.*;

/** An explicitly registered vanilla furnace, sharing the work surface with the staging box. */
final class WorkshopFurnace {
    static final String KEY="熔炉";
    static final String RUNNING="等待熔炉出料";
    static final List<Item> FUEL=List.of(Items.COAL,Items.CHARCOAL);

    private WorkshopFurnace() {}

    static CompoundTag find(ServerLevel level,Item product,Map<Item,Integer> available) {
        for (var holder:level.getRecipeManager().getAllRecipesFor(RecipeType.SMELTING)) {
            var recipe=holder.value();
            var out=recipe.getResultItem(level.registryAccess());
            if (!out.is(product) || !plain(out) || recipe.getIngredients().size()!=1) continue;
            for (var stack:recipe.getIngredients().get(0).getItems()) {
                if (!plain(stack) || stack.is(product) || available.getOrDefault(stack.getItem(),0)<=0) continue;
                var probe=new SingleRecipeInput(stack.copyWithCount(1));
                var actualHolder=level.getRecipeManager().getRecipeFor(RecipeType.SMELTING,probe,level).orElse(null);
                var actual=actualHolder == null ? null : actualHolder.value();
                if (actual==null || !actualHolder.id().equals(holder.id())
                        || !ItemStack.matches(out,actual.assemble(probe,level.registryAccess()))) continue;
                var step=new CompoundTag();
                step.putString("Recipe",holder.id().toString());
                step.putString("Raw",id(stack.getItem()));
                step.putString("Output",id(product));
                step.putInt("Yield",out.getCount());
                return step;
            }
        }
        return null;
    }

    private static int slot(CrewOrder w,Container box,Item kind) {
        var sample=new ItemStack(kind);
        if (CrewOrder.count(box,sample)<=w.reserve(Workshop.BOX,sample)) return -1;
        for(int i=0;i<box.getContainerSize();i++) if (CrewOrder.same(box.getItem(i),sample)) return i;
        return -1;
    }

    static String run(CrewOrder w,Container box,CompoundTag step,CompoundTag request) {
        var at=w.site(KEY);
        if (at==null || !w.level.hasChunkAt(at) || !w.level.getBlockState(at).is(Blocks.FURNACE)
                || !CrewSpace.mayUse(w.level,at,w.band.commander) || HandStorage.locked(w.level,at)
                || !(w.level.getBlockEntity(at) instanceof FurnaceBlockEntity furnace)) return "熔炉未授权、被锁或已移除";
        var out=furnace.getItem(2);
        var input=furnace.getItem(0);
        var raw=item(step.getString("Raw"));
        if (!request.contains("Firing")) {
            if (!out.isEmpty() || !input.isEmpty()) return "熔炉有其他批次，请先清空";
            var probe=new SingleRecipeInput(new ItemStack(raw));
            var actualHolder=w.level.getRecipeManager().getRecipeFor(RecipeType.SMELTING,probe,w.level).orElse(null);
            var actual=actualHolder == null ? null : actualHolder.value();
            if (actual==null || !actualHolder.id().toString().equals(step.getString("Recipe"))
                    || !ItemStack.matches(actual.assemble(probe,w.level.registryAccess()),
                        new ItemStack(item(step.getString("Output")),step.getInt("Yield")))) return "熔炼配方已变";
            int source=slot(w,box,raw);
            if (source<0 || !furnace.canPlaceItem(0,box.getItem(source))) return "熔炼原料不足或被拒收";
            if (furnace.getItem(1).isEmpty() && !furnace.getBlockState().getValue(AbstractFurnaceBlock.LIT)) {
                String problem=refuel(w,box,furnace,raw);
                if (problem!=null) return problem;
            }
            furnace.setItem(0,box.removeItem(source,1));
            furnace.setChanged();
            box.setChanged();
            request.put("Firing",step.copy());
            return RUNNING;
        }
        if (out.isEmpty()) {
            if (!WorkshopRecipes.plain(input) || !input.is(raw) || input.getCount()!=1) return "炉内批次被改动，请核对，暂停重复投料";
            if (!furnace.getBlockState().getValue(AbstractFurnaceBlock.LIT) && furnace.getItem(1).isEmpty()) {
                String problem=refuel(w,box,furnace,Items.AIR);
                if (problem!=null) return problem;
            }
            return RUNNING;
        }
        if (!input.isEmpty() || !plain(out) || !out.is(item(step.getString("Output"))) || out.getCount()!=step.getInt("Yield"))
            return "熔炉输出与订单不符，请核对";
        if (HandJobs.capacity(box,out)<out.getCount()) return "协作箱已满，产物留在熔炉";
        var result=furnace.removeItem(2,out.getCount());
        HandJobs.insert(box,result);
        if (!result.isEmpty()) { furnace.setItem(2,result); return "熔炉出料未完成"; }
        furnace.setChanged();
        request.remove("Firing");
        return null;
    }

    private static String refuel(CrewOrder w,Container box,FurnaceBlockEntity furnace,Item reserved) {
        for (Item item:FUEL) {
            int index=slot(w,box,item);
            if (item==reserved || index<0 || !furnace.canPlaceItem(1,box.getItem(index))) continue;
            furnace.setItem(1,box.removeItem(index,1));
            furnace.setChanged();
            box.setChanged();
            w.job.putInt("Fuel",w.job.getInt("Fuel")+1);
            return null;
        }
        return "熔炉缺燃料，请补煤炭或木炭";
    }
}
