package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcRehearsal;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/** Solid, deterministic GT cycles only. The same checks apply during capture,
 * draft replay, migration, and planning. No input is ever simulated as output. */
final class LessonRecipe {
    record Part(Ingredient ingredient,int count) {
        boolean accepts(String id,int available) {
            var key=ResourceLocation.tryParse(id);
            return key!=null && count<=available && ingredient.test(new ItemStack(BuiltInRegistries.ITEM.get(key),count));
        }
    }

    private final List<Part> inputs=new ArrayList<>(),tools=new ArrayList<>();
    private final Map<String,Integer> outputs=new LinkedHashMap<>();
    private boolean circuit;

    static LessonRecipe read(ServerLevel l,SimpleTieredMachine mill,String id) {
        var recipe=WitnessGT.recipe(l,mill,id);
        if (recipe==null) return null;
        var check=new LessonRecipe();
        var cap=ItemRecipeCapability.CAP;
        var slots=mill.getCircuitInventory();
        var circuit=slots==null || slots.getSlots()==0?ItemStack.EMPTY:slots.getStackInSlot(0);
        for (var raw:recipe.getInputContents(cap)) {
            var part=WitnessGT.part(raw.content);
            if (part==null || part.count<1 || part.count>64) return null;
            if (raw.chance==0) {
                if (!circuit.isEmpty() && part.ingredient.test(circuit)) {
                    if (part.count!=1 || check.circuit) return null;
                    check.circuit=true;
                } else check.tools.add(part);
            } else {
                if (raw.chance<1 || raw.chance!=raw.maxChance) return null;
                check.inputs.add(part);
            }
            if (check.inputs.size()+check.tools.size()>7) return null;
        }
        for (var raw:recipe.getOutputContents(cap)) {
            if (raw.chance<=0 || raw.chance!=raw.maxChance) return null;
            var part=WitnessGT.part(raw.content);
            if (part==null || part.ingredient.getItems().length!=1) return null;
            var stack=part.ingredient.getItems()[0];
            if (!WitnessGT.plain(stack) || part.count<1 || part.count>stack.getMaxStackSize()) return null;
            String name=BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            if (check.outputs.putIfAbsent(name,part.count)!=null || check.outputs.size()>7) return null;
        }
        return check.inputs.isEmpty() || check.outputs.isEmpty()?null:check;
    }

    // An ambiguous tag may match more than one distinct ingredient. Consume
    // each observed unit once and reject unresolved assignments at the bound.
    static boolean fit(List<Part> parts,int index,Map<String,Integer> available,int[] budget) {
        if (--budget[0]<0) return false;
        if (index==parts.size()) return available.isEmpty() || available.values().stream().allMatch(value->value==0);
        var need=parts.get(index);
        for (var item:available.entrySet()) {
            int n=item.getValue();
            if (!need.accepts(item.getKey(),n)) continue;
            item.setValue(n-need.count);
            if (fit(parts,index+1,available,budget)) return true;
            item.setValue(n);
        }
        return false;
    }

    boolean matches(Map<String,Integer> debit,String product,int units,Map<String,Integer> retained,
                    Map<String,Integer> side) {
        if (debit.isEmpty() || debit.size()>7 || retained.size()>7 || units<=0
                || outputs.getOrDefault(product,0)!=units || side.size()!=outputs.size()-1 || side.containsKey(product)
                || !outputs.entrySet().containsAll(side.entrySet()) || !Collections.disjoint(debit.keySet(),retained.keySet())
                || !Collections.disjoint(outputs.keySet(),retained.keySet())) return false;
        return fit(inputs,0,new HashMap<>(debit),new int[]{128})
                && fit(tools,0,new HashMap<>(retained),new int[]{128});
    }

    boolean matches(CompoundTag step) {
        return matches(ObservedLine.debit(step),step.getString("Made"),step.getInt("Amount"),
                NpcRehearsal.items(step,"Retained"),NpcRehearsal.items(step,"Byproducts"));
    }

    static boolean verify(ServerLevel l,SimpleTieredMachine mill,CompoundTag step) {
        return verify(l,mill,step,false);
    }

    static boolean verify(ServerLevel l,SimpleTieredMachine mill,CompoundTag step,boolean requireCircuit) {
        var recipe=read(l,mill,step.getString("Recipe"));
        return recipe!=null && (!requireCircuit || recipe.circuit) && recipe.matches(step);
    }

    static boolean returnsStock(CompoundTag step) {
        return step.contains("Retained") || step.contains("Byproducts");
    }

    record Witness(String product,int count,Map<String,Integer> retained,Map<String,Integer> side,boolean circuit) {}

    Witness observe(String target,Map<String,Integer> debit,Map<String,Integer> before,Map<String,Integer> after,
                    Map<String,Integer> added) {
        if (before==null || after==null || !outputs.equals(added)) return null;
        var retained=new TreeMap<String,Integer>();
        for (var tool:tools) {
            String only=null;
            for (var item:before.entrySet()) {
                String id=item.getKey();
                if (!tool.accepts(id,Math.min(item.getValue(),after.getOrDefault(id,0))-retained.getOrDefault(id,0))) continue;
                if (only!=null) return null;
                only=id;
            }
            if (only==null) return null;
            retained.merge(only,tool.count,Integer::sum);
        }
        // The held goal wins even when GT lists it second. Until that point,
        // only the primary output may continue down the demonstrated line.
        var product=added.containsKey(target)?target:outputs.keySet().iterator().next();
        var side=new TreeMap<>(added);
        int n=side.remove(product);
        return matches(debit,product,n,retained,side)?new Witness(product,n,retained,side,circuit):null;
    }

    // Reserve distinct empty inlet slots in the simulation, so a catalyst
    // and a consumed item cannot both be promised the last available slot.
    static boolean fits(ServerLevel l,Band b,String key,CompoundTag step) {
        var mill=WitnessGT.machine(l,b,key);
        var recipe=read(l,mill,step.getString("Recipe"));
        if (recipe==null || !recipe.matches(step) || mill.exportItems.getSlots()<recipe.outputs.size()
                || step.getCompound("Retained").size()+recipe.outputs.size()>8) return false;
        // Returning a tool requires the witnessed on-site action. Do not
        // bypass a cover that controls access to this machine.
        if (step.contains("Retained")) for (var face:net.minecraft.core.Direction.values())
            if (mill.getCoverContainer().hasCover(face)) return false;
        var inputs=ObservedLine.debit(step);
        inputs.putAll(NpcRehearsal.items(step,"Retained"));
        return WitnessGT.accepts(l,b,key,inputs);
    }
}
