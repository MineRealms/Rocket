package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.kind.GTRecipe;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeManager;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.items.IItemHandler;

/** Only reached on a GT installation. No fake recipe execution or direct changes
 * to machine inventory, power, circuit or work switches. */
public final class FactoryGT {
    static final String RECEIPT="BandfolkCycle";
    private static final Map<RecipeManager,Map<GTRecipeType,Map<Item,List<GTRecipe>>>> INDEX=new WeakHashMap<>();
    static void clear() { INDEX.clear(); }
    private FactoryGT() {}

    public record Batch(Ingredient input,int amount,ItemStack output,String id,long voltage,int ticks) {}
    record Formula(List<SizedIngredient> inputs,ItemStack product,String id,long voltage,int ticks,SizedFluidIngredient liquid,
                   List<SizedFluidIngredient> blend,int chance,int maximum,net.minecraft.nbt.ListTag extras,
                   List<SizedFluidIngredient> discharge) {
        boolean uncertain() {return chance<maximum;}
        boolean advanced() {return uncertain() || !blend.isEmpty();}
        double expected() {return product.getCount()*(double)chance/maximum;}
        Batch single() {
            if (inputs.size()!=1 || liquid!=null || advanced()) return null;
            var item=inputs.getFirst();
            return new Batch(item.ingredient(),item.count(),product.copy(),id,voltage,ticks);
        }
    }

    public static SimpleTieredMachine machine(ServerLevel l,BlockPos pos,UUID owner) {
        if (!l.hasChunkAt(pos) || !(MetaMachine.getMachine(l,pos) instanceof SimpleTieredMachine m)) return null;
        return m.getOwnerUUID()==null || owner.equals(m.getOwnerUUID())?m:null;
    }

    public static IItemHandler port(ServerLevel l,BlockPos pos,Direction side) {
        return !l.hasChunkAt(pos) || side==null?null:l.getCapability(Capabilities.ItemHandler.BLOCK,pos,side);
    }

    static IItemHandler input(ServerLevel l,SimpleTieredMachine m,Direction face) {
        return face==m.getOutputFacingItems() && !m.isAllowInputFromOutputSideItems()?null:port(l,m.getPos(),face);
    }

    public static List<Batch> batches(ServerLevel l,SimpleTieredMachine m,ItemStack target) {
        return formulas(l,m,target,null).stream().map(Formula::single).filter(Objects::nonNull).toList();
    }

    private static Map<Item,List<GTRecipe>> index(RecipeManager manager,GTRecipeType type) {
        var recipes=new IdentityHashMap<Item,List<GTRecipe>>();
        for (var holder:manager.getAllRecipesFor(type)) {
            var r=holder.value();
            var outputs=r.getOutputContents(ItemRecipeCapability.CAP);
            if (outputs.isEmpty() || outputs.size()>6 || !r.inputs.containsKey(ItemRecipeCapability.CAP)
                    || r.outputs.keySet().stream().anyMatch(k->k!=ItemRecipeCapability.CAP && k!=FluidRecipeCapability.CAP)
                    || r.inputs.keySet().stream().anyMatch(k->k!=ItemRecipeCapability.CAP && k!=FluidRecipeCapability.CAP)
                    || !r.conditions.isEmpty()
                    || !r.tickOutputs.isEmpty() || r.tickInputs.size()!=1 || r.duration<1
                    || !r.getTickInputContents(ItemRecipeCapability.CAP).isEmpty() || r.getInputEUt().voltage()<=0) continue;
            // A probabilistic target may have distinct guaranteed co-products.
            // Do not advertise recipes with multiple unknown rolls.
            var seen=new HashSet<Item>();
            Item target=null;
            for (var out:outputs) {
                if (out.chance<=0 || out.chance>out.maxChance || !(out.content instanceof SizedIngredient product)) break;
                var values=product.getItems();
                if (values.length!=1 || values[0].isEmpty() || product.count()<1 || product.count()>values[0].getMaxStackSize()) break;
                if (out.chance<out.maxChance || outputs.size()==1) {
                    if (target!=null) break;
                    target=values[0].getItem();
                }
                seen.add(values[0].getItem());
            }
            if (target!=null && seen.size()==outputs.size()) recipes.computeIfAbsent(target,k->new ArrayList<>()).add(r);
        }
        return recipes;
    }

    static List<GTRecipe> candidates(ServerLevel l,GTRecipeType type,ItemStack target) {
        var manager=l.getRecipeManager();
        return INDEX.computeIfAbsent(manager,k->new IdentityHashMap<>())
                .computeIfAbsent(type,key->index(manager,key)).getOrDefault(target.getItem(),List.of());
    }

    static List<Formula> formulas(ServerLevel l,SimpleTieredMachine m,ItemStack target,Set<String> reasons) {
        return production(l,m,target,reasons).stream().filter(f->f.liquid()==null).toList();
    }

    // Solid-only teaching must not infer a wet method from the visible item slots.
    static List<Formula> production(ServerLevel l,SimpleTieredMachine m,ItemStack target,Set<String> reasons) {
        return orders(l,m,target,reasons,false);
    }

    static List<Formula> orders(ServerLevel l,SimpleTieredMachine m,ItemStack target,Set<String> reasons,boolean advanced) {
        var circuit=m.getCircuitInventory();
        var setting=circuit==null || circuit.getSlots()==0?ItemStack.EMPTY:circuit.getStackInSlot(0);
        return orders(l,m.getRecipeType(),m.getOverclockVoltage(),m.exportItems.getSlots(),setting,target,reasons,advanced,false);
    }

    static List<Formula> orders(ServerLevel l,GTRecipeType type,long limit,int slots,ItemStack setting,
                                ItemStack target,Set<String> reasons,boolean advanced,boolean multi) {
        var recipes=candidates(l,type,target);
        var result=new ArrayList<Formula>();
        for (var recipe:recipes) {
            if (result.size()==24) break;
            var outputs=recipe.getOutputContents(ItemRecipeCapability.CAP);
            if (outputs.size()>slots || !multi && recipe.outputs.size()!=1) continue;
            var discharge=new ArrayList<SizedFluidIngredient>();
            var liquidOutputs=recipe.getOutputContents(FluidRecipeCapability.CAP);
            if (liquidOutputs.size()>4) continue;
            for (var entry:liquidOutputs) {
                if (entry.chance<=0 || entry.chance!=entry.maxChance || !(entry.content instanceof SizedFluidIngredient f)
                        || f.amount()<=0) break;
                discharge.add(f);
            }
            if (liquidOutputs.size()!=discharge.size()) continue;
            var roll=outputs.stream().filter(out->outputs.size()==1 || out.chance<out.maxChance).findFirst().orElseThrow();
            if (!advanced && roll.chance!=roll.maxChance) continue;
            var out=(SizedIngredient)roll.content;
            var product=out.getItems()[0].copyWithCount(out.count());
            if (!ItemStack.isSameItemSameComponents(product,target)) continue;
            var fluids=recipe.getInputContents(FluidRecipeCapability.CAP);
            SizedFluidIngredient liquid=null;
            if (fluids.size()>4 || !advanced && fluids.size()>1) continue;
            var blend=new ArrayList<SizedFluidIngredient>();
            for (var entry:fluids) {
                if (entry.chance<=0 || entry.chance!=entry.maxChance
                        || !(entry.content instanceof SizedFluidIngredient f) || f.amount()<=0) break;
                blend.add(f);
            }
            if (blend.size()!=fluids.size()) continue;
            if (blend.size()==1) liquid=blend.removeFirst();
            long voltage=recipe.getInputEUt().voltage();
            long eu=recipe.getInputEUt().getTotalEU();
            if (eu<=0) continue;
            var raw=new ArrayList<SizedIngredient>();
            boolean bad=voltage>limit;
            if (bad && reasons!=null) reasons.add("电压不足 "+voltage+" EU/t");
            for (var entry:recipe.getInputContents(ItemRecipeCapability.CAP)) {
                if (!(entry.content instanceof SizedIngredient ingredient)) {bad=true;break;}
                if (entry.chance==0) {
                    if (setting.isEmpty() || !ingredient.ingredient().test(setting)) {
                        if (reasons!=null) reasons.add("核对电路或固定催化剂");
                        bad=true;
                    }
                } else if (entry.chance!=entry.maxChance || ingredient.count()<1 || ingredient.count()>64) bad=true;
                else raw.add(ingredient);
            }
            if (!bad && !raw.isEmpty() && raw.size()<=7) {
                raw.sort(Comparator.comparingInt(i->i.getItems().length));
                var extras=new net.minecraft.nbt.ListTag();
                for (var entry:outputs) if (entry!=roll) {
                    var other=(SizedIngredient)entry.content;
                    extras.add(other.getItems()[0].copyWithCount(other.count()).save(l.registryAccess()));
                }
                result.add(new Formula(List.copyOf(raw),product,recipe.id.toString(),eu,recipe.duration,liquid,
                        List.copyOf(blend),roll.chance,roll.maxChance,extras,List.copyOf(discharge)));
            }
        }
        return result;
    }

    static boolean idle(SimpleTieredMachine m) {
        var logic=m.getRecipeLogic();
        return !logic.isWorking() && !logic.isWaiting() && logic.getProgress()==0;
    }

    static String check(ServerLevel l,SimpleTieredMachine m,Direction side,Formula f) {
        var errors=new StringJoiner("、");
        if (!m.getRecipeLogic().isWorkingEnabled()) errors.add("手动停机");
        if (!idle(m)) errors.add("正在加工或等待");
        if (m.isAutoOutputItems() || (f.liquid()!=null || !f.blend().isEmpty()) && m.isAutoOutputFluids()) errors.add("关闭自动输出再接单");
        if (f.uncertain() && m.getVoidingMode()!=com.gregtechceu.gtceu.api.machine.feature.IVoidable.VoidingMode.VOID_NONE)
            errors.add("概率批次需关闭销毁模式");
        if (input(l,m,side)==null || port(l,m.getPos(),m.getOutputFacingItems())==null) errors.add("检查登记面和输出面");
        if (m.energyContainer.getEnergyStored()<f.voltage) errors.add("储能不足 "+m.energyContainer.getEnergyStored()+"/"+f.voltage+" EU");
        for (int i=0;i<m.importItems.getSlots();i++) if (!m.importItems.getStackInSlot(i).isEmpty()) {errors.add("输入口仍有其他原料");break;}
        for (int i=0;i<m.exportItems.getSlots();i++) if (!m.exportItems.getStackInSlot(i).isEmpty()) {errors.add("输出未清空");break;}
        if (!receipt(l,m.getPos()).isEmpty()) errors.add("设备已有批次");
        return errors.toString();
    }

    static CompoundTag receipt(ServerLevel l,BlockPos at) {
        var be=l.getBlockEntity(at);
        return be==null?new CompoundTag():be.getPersistentData().getCompound(RECEIPT);
    }

    static void mark(ServerLevel l,BlockPos at,CompoundTag tag) {
        var be=Objects.requireNonNull(l.getBlockEntity(at));
        if (tag.isEmpty()) be.getPersistentData().remove(RECEIPT);
        else be.getPersistentData().put(RECEIPT,tag);
        be.setChanged();
    }

    /** The isolated machine must be empty before GT publishes the batch. After
     * publication every output slot must agree with the exact planned product. */
    static boolean exact(SimpleTieredMachine m,ItemStack expected) {
        if (m.isAutoOutputItems()) return false;
        for (int i=0;i<m.importItems.getSlots();i++) if (!m.importItems.getStackInSlot(i).isEmpty()) return false;
        int amount=0;
        for (int i=0;i<m.exportItems.getSlots();i++) {
            var stack=m.exportItems.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            if (!FactoryLine.same(stack,expected)) return false;
            amount+=stack.getCount();
        }
        return amount==expected.getCount();
    }

    /** Observe both edges of the real GT completion callback. The expected
     * quantity must still be extracted via the authorised output side. */
    public static void cycle(Object logic,boolean done) {
        FieldTeaching.cycle(logic,done);
        if (logic instanceof RecipeLogic watch) {
            MachineWatch.observe(watch,done);
            if (watch.machine instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine multi)
                FactoryMulti.cycle(watch,multi,done);
        }
        if (!(logic instanceof RecipeLogic running) || !(running.machine instanceof SimpleTieredMachine m)
                || !(m.getLevel() instanceof ServerLevel l)) return;
        var tag=receipt(l,m.getPos());
        if (!tag.hasUUID("Ticket")) return;
        if (!FactoryLiquid.verified(l,m,tag)) tag.putBoolean("Mismatch",true);
        // onRecipeFinish may clear or advance the recipe before RETURN.
        // Identify the completed job at HEAD and only acknowledge that same callback at RETURN.
        if (done) {
            var expected=CrewOrders.stack(l,tag,"Output");
            boolean miss=tag.contains("Roll") && FactoryYield.matches(l,m,tag,ItemStack.EMPTY);
            if (!tag.getBoolean("Started") || tag.getBoolean("Mismatch") || tag.getBoolean("Done")
                    || expected.isEmpty() || !miss && !FactoryYield.matches(l,m,tag,expected)) tag.putBoolean("Mismatch",true);
            else {
                tag.putInt("Observed",miss?0:expected.getCount());
                tag.putBoolean("Done",true);
            }
        } else {
            var recipe=running.getLastOriginRecipe();
            if (recipe==null) recipe=running.getLastRecipe();
            if (!exact(m,ItemStack.EMPTY)) tag.putBoolean("Mismatch",true);
            if (recipe!=null && recipe.id!=null && !tag.getString("Recipe").equals(recipe.id.toString()))
                tag.putBoolean("DifferentRecipe",true);
            if (recipe==null || recipe.id==null || tag.getBoolean("DifferentRecipe")
                    || tag.getBoolean("Done") || tag.getBoolean("Started")) tag.putBoolean("Mismatch",true);
            else tag.putBoolean("Started",true);
        }
        mark(l,m.getPos(),tag);
    }
}
