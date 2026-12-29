package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/** Validate against the actual loader's installed GT recipes and registered sites. */
final class WitnessGT {
    private WitnessGT() {}

    static boolean plain(ItemStack stack) { return ProductionLesson.plain(stack); }
    static int reserve(ServerLevel l,Band b,ItemStack stack) {
        return CrewOrders.keep(l,b,"仓库",stack);
    }

    private static BlockPos pos(Band b,String key) { return BlockPos.of(b.workOrder.getCompound(key).getLong("At")); }

    static boolean authorized(ServerLevel l,Band b,String key) {
        var at=pos(b,key);
        if (!at.equals(CrewOrders.site(l,b,key))) return false;
        if (key.equals("仓库") || key.equals("交付箱")) return CrewOrders.store(l,b,at)!=null;
        return CrewOrders.MACHINES.contains(key) && FactoryGT.machine(l,at,b.commander)!=null;
    }

    static SimpleTieredMachine machine(ServerLevel l,Band b,String key) {
        if (!authorized(l,b,key)) return null;
        return FactoryGT.machine(l,pos(b,key),b.commander);
    }

    static String station(ServerLevel l,Band b,SimpleTieredMachine mill) {
        String found="";
        for (String key:CrewOrders.MACHINES) {
            if (!b.workOrder.contains(key) || !mill.getPos().equals(pos(b,key)) || machine(l,b,key)!=mill) continue;
            if (!found.isEmpty()) return "";
            found=key;
        }
        return found;
    }

    static String setup(ServerLevel l,Band b,String key) {
        var m=machine(l,b,key);
        int face=b.workOrder.getCompound(key).getInt("Face");
        if (m==null || face<0 || face>5 || m.isAutoOutputItems() || m.isAutoOutputFluids()) return "";
        var side=Direction.from3DDataValue(face);
        if (side==m.getOutputFacingItems() && !m.isAllowInputFromOutputSideItems()
                || FactoryGT.port(l,pos(b,key),side)==null || FactoryGT.port(l,pos(b,key),m.getOutputFacingItems())==null) return "";
        return ProductionLesson.setup(m,face);
    }

    static boolean sameCircuit(ItemStack from,ItemStack to) {
        return from.isEmpty()?to.isEmpty():!to.isEmpty() && ItemStack.isSameItemSameComponents(from,to);
    }

    static boolean empty(SimpleTieredMachine mill) {
        for (var slots:List.of(mill.importItems,mill.exportItems))
            for (int i=0;i<slots.getSlots();i++) if (!slots.getStackInSlot(i).isEmpty()) return false;
        return true;
    }

    static boolean unclaimed(ServerLevel l,BlockPos at) {
        var be=l.hasChunkAt(at)?l.getBlockEntity(at):null;
        return be!=null && !be.getPersistentData().contains(FactoryGT.RECEIPT);
    }

    static boolean idle(ServerLevel l,Band b,String key,SimpleTieredMachine mill) {
        var logic=mill.getRecipeLogic();
        return unclaimed(l,pos(b,key)) && !setup(l,b,key).isEmpty() && empty(mill)
                && logic.isWorkingEnabled() && !logic.isWorking() && !logic.isWaiting() && logic.getProgress()==0
                && mill.energyContainer.getEnergyStored()>0;
    }

    private record Part(Ingredient ingredient,int count) {}

    static ObservedLine.Form form(ItemStack stack,int count) {
        if (count<1 || count>64 || !plain(stack)) return null;
        var entry=com.gregtechceu.gtceu.api.material.ChemicalHelper.getMaterialEntry(stack.getItem());
        if (entry==null || entry.isEmpty() || entry.material()==null || entry.tagPrefix()==null) return null;
        return new ObservedLine.Form(entry.tagPrefix(),entry.material(),count);
    }

    // Recheck the live candidate independently. Never equate recipes by name.
    static ObservedLine.Pattern pattern(ServerLevel l,Band b,String key,String id) {
        var name=ResourceLocation.tryParse(id);
        if (name==null) return null;
        var holder=l.getRecipeManager().byKey(name).orElse(null);
        if (holder==null || !(holder.value() instanceof com.gregtechceu.gtceu.api.recipe.kind.GTRecipe r)) return null;
        var cap=com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP;
        var out=r.getOutputContents(cap);
        if (out.size()!=1 || !(out.get(0).content instanceof net.neoforged.neoforge.common.crafting.SizedIngredient output)
                || output.getItems().length!=1) return null;
        var result=output.getItems()[0];
        int units=output.count();
        var target=form(result,units);
        if (target==null) return null;
        var inputs=new HashMap<String,Integer>();
        var source=new ArrayList<ObservedLine.Form>();
        for (var raw:r.getInputContents(cap)) {
            if (raw.chance==0) continue;
            if (!(raw.content instanceof net.neoforged.neoforge.common.crafting.SizedIngredient part) || source.size()>=7) return null;
            int n=part.count();
            var items=part.getItems();
            if (items.length==0 || items.length>16) return null;
            var first=form(items[0],n);
            if (first==null) return null;
            for (int i=1;i<items.length;i++) if (!first.equals(form(items[i],n))) return null;
            inputs.merge(BuiltInRegistries.ITEM.getKey(items[0].getItem()).toString(),n,Integer::sum);
            source.add(first);
        }
        if (source.isEmpty() || !matches(l,b,key,id,inputs,BuiltInRegistries.ITEM.getKey(result.getItem()).toString(),units)) return null;
        return new ObservedLine.Pattern(source,target);
    }

    // Ambiguous overlapping tags are matched by bounded search; no input unit
    // can satisfy two ingredients and an unmatched amount invalidates the event.
    private static boolean fit(List<Part> parts,int index,Map<String,Integer> available,int[] budget) {
        if (--budget[0]<0) return false;
        if (index==parts.size()) return available.values().stream().allMatch(value->value==0);
        var need=parts.get(index);
        if (need.count<1 || need.count>64) return false;
        for (var item:available.entrySet()) {
            int n=item.getValue();
            var name=ResourceLocation.tryParse(item.getKey());
            if (name==null || n<need.count || !need.ingredient.test(new ItemStack(BuiltInRegistries.ITEM.get(name),need.count))) continue;
            item.setValue(n-need.count);
            if (fit(parts,index+1,available,budget)) return true;
            item.setValue(n);
        }
        return false;
    }

    static boolean matches(ServerLevel l,Band b,String key,String id,Map<String,Integer> debit,String output,int n) {
        var machine=machine(l,b,key);
        var name=ResourceLocation.tryParse(output);
        if (machine==null || name==null || n<=0 || debit.isEmpty() || debit.size()>7) return false;
        var product=new ItemStack(BuiltInRegistries.ITEM.get(name));
        if (product.isEmpty()) return false;
        var parts=new ArrayList<Part>();
        for (var recipe:FactoryGT.formulas(l,machine,product,null)) {
            if (!recipe.id().equals(id) || recipe.product().getCount()!=n) continue;
            for (var input:recipe.inputs()) parts.add(new Part(input.ingredient(),input.count()));
            return fit(parts,0,new HashMap<>(debit),new int[]{128});
        }
        return false;
    }
}
