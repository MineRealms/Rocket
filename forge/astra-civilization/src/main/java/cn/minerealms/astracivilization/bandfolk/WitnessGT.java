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

    static boolean plain(ItemStack stack) { return WorkshopRecipes.plain(stack); }
    static int reserve(ServerLevel l,Band b,ItemStack stack) {
        return CrewOrder.reserve(b.workOrder,"仓库",stack);
    }

    static List<String> machines(Band b) {
        return FactoryFleet.machines(b.workOrder);
    }

    static net.minecraft.world.Container warehouse(ServerLevel l,Band b) {
        return authorized(l,b,"仓库")?HandStorage.forOrder(l,b,pos(b,"仓库")):null;
    }

    static String material(ServerLevel l,ItemStack sample) {
        return MethodTrial.material(sample);
    }

    private static BlockPos pos(Band b,String key) { return BlockPos.of(b.workOrder.getCompound(key).getLong("At")); }

    static boolean authorized(ServerLevel l,Band b,String key) {
        var at=pos(b,key);
        var mark=b.workOrder.getCompound(key);
        if (!CrewOrders.samePlace(mark,l,at) || !mark.contains("At") || !l.hasChunkAt(at)
                || mark.hasUUID("Issuer") && !b.canManage(mark.getUUID("Issuer")) || !CrewSpace.mayUse(l,at,b.commander)) return false;
        if (key.equals("仓库") || key.equals("交付箱")) return !HandStorage.locked(l,at) && !HandStorage.streetBin(l,at)
                && HandStorage.forOrder(l,b,at)!=null;
        return FactoryFleet.machine(key) && FactoryGT.allowed(l,at,b.commander);
    }

    static SimpleTieredMachine machine(ServerLevel l,Band b,String key) {
        if (!authorized(l,b,key)) return null;
        return com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(l,pos(b,key)) instanceof SimpleTieredMachine m?m:null;
    }

    static String station(ServerLevel l,Band b,SimpleTieredMachine mill) {
        String found="";
        for (String key:FactoryFleet.machines(b.workOrder)) {
            if (!b.workOrder.contains(key) || !mill.getPos().equals(pos(b,key)) || machine(l,b,key)!=mill) continue;
            if (!found.isEmpty()) return "";
            found=key;
        }
        return found;
    }

    static String setup(ServerLevel l,Band b,String key) {
        return layout(l,machine(l,b,key),b.workOrder.getCompound(key).getInt("Face"));
    }

    private static String layout(ServerLevel l,SimpleTieredMachine m,int face) {
        if (m==null || face<0 || face>5 || m.isAutoOutputItems() || m.isAutoOutputFluids()) return "";
        var side=Direction.from3DDataValue(face);
        if (side==m.getOutputFacingItems() && !m.isAllowInputFromOutputSideItems()
                || FactoryGT.port(l,m.getPos(),side)==null || FactoryGT.port(l,m.getPos(),m.getOutputFacingItems())==null) return "";
        return MethodTrial.setup(m,face);
    }

    static boolean origin(ServerLevel l,Band b,String key,net.minecraft.nbt.CompoundTag mark,String setup) {
        var at=BlockPos.of(mark.getLong("At"));
        if (!mark.contains("At") || !mark.hasUUID("Issuer") || !b.canManage(mark.getUUID("Issuer"))
                || !l.hasChunkAt(at) || !l.dimension().location().toString().equals(mark.getString("World"))
                || !CrewSpace.mayUse(l,at,b.commander)) return false;
        if (key.equals("仓库") || key.equals("交付箱"))
            return !HandStorage.locked(l,at) && !HandStorage.streetBin(l,at) && HandStorage.forOrder(l,b,at)!=null;
        if (setup.isEmpty() || !mark.contains("Face")) return false;
        return FactoryGT.allowed(l,at,b.commander)
                && com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(l,at) instanceof SimpleTieredMachine m
                && setup.equals(layout(l,m,mark.getInt("Face")));
    }

    static boolean habitable(ServerLevel l,Band b,BlockPos at) {
        return l.hasChunkAt(at) && Response.safe(l,at,null);
    }

    static boolean sameCircuit(ItemStack from,ItemStack to) {
        return from.isEmpty()?to.isEmpty():!to.isEmpty() && ItemStack.isSameItemSameTags(from,to);
    }

    static boolean empty(SimpleTieredMachine mill) {
        for (var slots:List.of(mill.importItems,mill.exportItems))
            for (int i=0;i<slots.getSlots();i++) if (!slots.getStackInSlot(i).isEmpty()) return false;
        return true;
    }

    static boolean unclaimed(ServerLevel l,BlockPos at) {
        var be=l.hasChunkAt(at)?l.getBlockEntity(at):null;
        return be!=null && !be.getPersistentData().contains("BandfolkLot");
    }

    static boolean idle(ServerLevel l,Band b,String key,SimpleTieredMachine mill) {
        return empty(mill) && ready(l,b,key,mill);
    }

    // Only a separate, witnessed extraction of old output can begin here.
    // Teaching, quoting and issuing a batch all require idle(), including an empty output.
    static boolean ready(ServerLevel l,Band b,String key,SimpleTieredMachine mill) {
        for (int i=0;i<mill.importItems.getSlots();i++) if (!mill.importItems.getStackInSlot(i).isEmpty()) return false;
        var logic=mill.getRecipeLogic();
        return unclaimed(l,pos(b,key)) && !setup(l,b,key).isEmpty()
                && logic.isWorkingEnabled() && !logic.isWorking() && !logic.isWaiting() && logic.getProgress()==0
                && mill.energyContainer.getEnergyStored()>0;
    }

    private record Part(Ingredient ingredient,int count) {}

    static boolean accepts(ServerLevel l,Band b,String key,Map<String,Integer> debit) {
        var face=Direction.from3DDataValue(b.workOrder.getCompound(key).getInt("Face"));
        var input=FactoryGT.port(l,pos(b,key),face);
        if (input==null) return false;
        for (var part:debit.entrySet()) {
            var item=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(part.getKey())),part.getValue());
            if (!net.minecraftforge.items.ItemHandlerHelper.insertItemStacked(input,item,true).isEmpty()) return false;
        }
        return true;
    }

    static ObservedLine.Form form(ItemStack stack,int count) {
        if (count<1 || count>64 || !plain(stack)) return null;
        var entry=com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper.getMaterialEntry(stack.getItem());
        if (entry==null || entry.isEmpty() || entry.material()==null || entry.tagPrefix()==null) return null;
        return new ObservedLine.Form(entry.tagPrefix(),entry.material(),count);
    }

    private static com.gregtechceu.gtceu.api.recipe.GTRecipe recipe(ServerLevel l,SimpleTieredMachine machine,String id) {
        var name=ResourceLocation.tryParse(id);
        if (machine==null || name==null) return null;
        var holder=l.getRecipeManager().byKey(name).orElse(null);
        if (holder==null || !(holder instanceof com.gregtechceu.gtceu.api.recipe.GTRecipe r)
                || r.getType()!=machine.getRecipeType() || r.getInputEUt().voltage()>machine.getOverclockVoltage()
                || r.getInputEUt().voltage()<=0 || r.getInputEUt().getTotalEU()<=0 || r.duration<1
                || r.inputs.size()!=1 || r.outputs.size()!=1 || !r.conditions.isEmpty()
                || !r.tickOutputs.isEmpty() || r.tickInputs.size()!=1
                || !r.getTickInputContents(com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP).isEmpty()) return null;
        return r;
    }

    static boolean powered(ServerLevel l,SimpleTieredMachine machine,String id) {
        var live=recipe(l,machine,id);
        return live!=null && machine.getRecipeLogic().isWorkingEnabled()
                && machine.energyContainer.getEnergyStored()>=live.getInputEUt().getTotalEU();
    }

    static List<String> producing(ServerLevel l,Band b,String key,String output) {
        var m=machine(l,b,key);
        var id=ResourceLocation.tryParse(output);
        if (m==null || id==null) return List.of();
        var target=new ItemStack(BuiltInRegistries.ITEM.get(id));
        if (!plain(target)) return List.of();
        return ProcessPlanner.candidates(l,m.getRecipeType(),target).stream().limit(8).map(r->r.id.toString()).toList();
    }

    static String product(ServerLevel l,Band b,String key,String id) {
        var r=recipe(l,machine(l,b,key),id);
        if (r==null) return "";
        var out=r.getOutputContents(com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP);
        if (out.size()!=1 || !(out.get(0).content instanceof Ingredient result)
                || result.getItems().length!=1) return "";
        return BuiltInRegistries.ITEM.getKey(result.getItems()[0].getItem()).toString();
    }

    // Recheck the live candidate independently. Never equate recipes by name.
    static ObservedLine.Pattern pattern(ServerLevel l,Band b,String key,String id) {
        var r=recipe(l,machine(l,b,key),id);
        if (r==null) return null;
        var cap=com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP;
        var out=r.getOutputContents(cap);
        if (out.size()!=1 || !(out.get(0).content instanceof Ingredient output)
                || output.getItems().length!=1) return null;
        var result=output.getItems()[0];
        int units=result.getCount();
        var target=form(result,units);
        if (target==null) return null;
        var inputs=new HashMap<String,Integer>();
        var source=new ArrayList<ObservedLine.Form>();
        var keys=new ArrayList<String>();
        for (var raw:r.getInputContents(cap)) {
            if (raw.chance==0) continue;
            if (!(raw.content instanceof Ingredient part) || source.size()>=7) return null;
            int n=part instanceof com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient s?s.getAmount():1;
            var items=part.getItems();
            if (items.length==0 || items.length>16) return null;
            var first=form(items[0],n);
            if (first==null) return null;
            for (int i=1;i<items.length;i++) if (!first.equals(form(items[i],n))) return null;
            var itemId=BuiltInRegistries.ITEM.getKey(items[0].getItem()).toString();
            keys.add(itemId);
            inputs.merge(itemId,n,Integer::sum);
            source.add(first);
        }
        if (source.isEmpty() || !matches(l,b,key,id,inputs,BuiltInRegistries.ITEM.getKey(result.getItem()).toString(),units)) return null;
        return new ObservedLine.Pattern(source,target,keys);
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
        var r=recipe(l,machine,id);
        if (r==null) return false;
        var cap=com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP;
        var products=r.getOutputContents(cap);
        if (products.size()!=1 || products.get(0).chance<=0 || products.get(0).chance!=products.get(0).maxChance
                || !(products.get(0).content instanceof Ingredient out) || out.getItems().length!=1
                || !CrewOrder.same(product,out.getItems()[0]) || n!=out.getItems()[0].getCount()) return false;
        var circuit=machine.getCircuitInventory();
        for (var raw:r.getInputContents(cap)) {
            if (!(raw.content instanceof Ingredient part)) return false;
            if (raw.chance==0) {
                if (circuit==null || circuit.getSlots()==0 || !part.test(circuit.getStackInSlot(0))) return false;
                continue;
            }
            if (raw.chance!=raw.maxChance || parts.size()>=7) return false;
            parts.add(new Part(part,part instanceof com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient s?s.getAmount():1));
        }
        return fit(parts,0,new HashMap<>(debit),new int[]{128});
    }
}
