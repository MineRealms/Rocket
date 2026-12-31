package cn.minerealms.ImmersiveAstra.compat.tacz;

import cn.minerealms.ImmersiveAstra.Astra;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.IRecipeCapabilityHolder;
import com.gregtechceu.gtceu.api.capability.recipe.IRecipeHandler;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeHandlerList;
import com.gregtechceu.gtceu.api.recipe.ActionResult;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.kind.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import com.gregtechceu.gtceu.data.tag.CustomTags;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.fml.ModList;

import java.util.List;
import java.util.Map;

import static com.gregtechceu.gtceu.api.tag.TagPrefix.plate;
import static com.gregtechceu.gtceu.api.tag.TagPrefix.ring;

public final class TaczRetrofit {
    private static final ResourceLocation RECIPE = ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "tacz/space_retrofit");
    private static final ResourceLocation ASSEMBLER_RECIPE = RECIPE.withPrefix("assembler/");
    private static final String MARKER = "immersiveastra:tacz_space_retrofit";
    private static final int VERSION = 1;
    private static final int CIRCUIT = 31;
    private static final ResourceLocation SEAL = ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "tacz/vacuum_seal");
    private static final ResourceLocation ASSEMBLER_SEAL = SEAL.withPrefix("assembler/");
    private static final int SEAL_CIRCUIT = 30;

    private TaczRetrofit() {}

    public static void register(IEventBus bus) {
        ExactStackIngredient.register(bus);
    }

    public static void init() {
        if (ModList.get().isLoaded("tacz")) {
            GTRecipeTypes.ASSEMBLER_RECIPES.addCustomRecipeLogic(TaczRetrofit::createRecipe);
        }
    }

    public static boolean isRetrofitted(ItemStack stack) {
        var data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || !data.contains(MARKER)) return false;
        var tag = data.copyTag();
        return tag.contains(MARKER, Tag.TAG_INT) && tag.getInt(MARKER) >= VERSION;
    }

    public static boolean isRetrofitRecipe(GTRecipe recipe) {
        return recipe != null && (ASSEMBLER_RECIPE.equals(recipe.id) || ASSEMBLER_SEAL.equals(recipe.id));
    }

    public static boolean canStart(GTRecipe recipe, IRecipeCapabilityHolder holder) {
        boolean seal = ASSEMBLER_SEAL.equals(recipe.id);
        if (!enabled(seal) || recipe.getTotalRuns() != 1) return false;
        ItemStack gun = findGun(holder, seal);
        var inputs = recipe.getInputContents(ItemRecipeCapability.CAP);
        var outputs = recipe.getOutputContents(ItemRecipeCapability.CAP);
        return !gun.isEmpty() && inputs.size() == (seal ? 5 : 6) && outputs.size() == 1
                && inputs.get(0).content instanceof SizedIngredient input && input.count() == 1
                && input.ingredient().getCustomIngredient() instanceof ExactStackIngredient exact && exact.test(gun)
                && outputs.get(0).content instanceof SizedIngredient result && result.count() == 1
                && result.ingredient().getCustomIngredient() instanceof ExactStackIngredient;
    }

    public static ActionResult handleOutput(GTRecipe recipe, IRecipeCapabilityHolder holder, boolean simulate) {
        return RecipeHelper.handleRecipe(new NonVoidingHolder(holder), recipe, IO.OUT, recipe.outputs,
                Map.of(), false, simulate);
    }

    private static GTRecipe createRecipe(IRecipeCapabilityHolder holder) {
        if (!(holder instanceof IRecipeLogicMachine machine)
                || !(machine.self().getLevel() instanceof ServerLevel)) return null;
        ItemStack gun = enabled(true) ? findGun(holder, true) : ItemStack.EMPTY;
        if (!gun.isEmpty()) return sealRecipe(gun);
        gun = enabled(false) ? findGun(holder, false) : ItemStack.EMPTY;
        if (gun.isEmpty()) return null;

        ItemStack output = gun.copy();
        CustomData.update(DataComponents.CUSTOM_DATA, output, tag -> tag.putInt(MARKER, VERSION));
        return GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(RECIPE)
                .input(ItemRecipeCapability.CAP, new SizedIngredient(new ExactStackIngredient(gun).toVanilla(), 1))
                .inputItems(plate, GTMaterials.Titanium, 2)
                .inputItems(plate, GTMaterials.Polytetrafluoroethylene, 1)
                .inputItems(CustomTags.EV_CIRCUITS, 1)
                .inputItems(GTItems.SENSOR_EV.get())
                .circuitMeta(CIRCUIT)
                .output(ItemRecipeCapability.CAP, new SizedIngredient(new ExactStackIngredient(output).toVanilla(), 1))
                .EUt(GTValues.VA[GTValues.EV])
                .duration(200)
                .build();
    }

    private static boolean enabled(boolean seal) {
        return seal ? TaczIntegration.enabled() && TaczPlatform.vacuumSeal() : TaczIntegration.retrofitEnabled();
    }

    private static GTRecipe sealRecipe(ItemStack gun) {
        ItemStack output = gun.copy();
        VacuumFire.seal(output);
        return GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(SEAL)
                .input(ItemRecipeCapability.CAP, new SizedIngredient(new ExactStackIngredient(gun).toVanilla(), 1))
                .inputItems(plate, GTMaterials.StainlessSteel, 2)
                .inputItems(ring, GTMaterials.Rubber, 2)
                .inputItems(CustomTags.HV_CIRCUITS, 1)
                .circuitMeta(SEAL_CIRCUIT)
                .output(ItemRecipeCapability.CAP, new SizedIngredient(new ExactStackIngredient(output).toVanilla(), 1))
                .EUt(GTValues.VA[GTValues.HV])
                .duration(200)
                .build();
    }

    private static ItemStack findGun(IRecipeCapabilityHolder holder, boolean seal) {
        ItemStack gun = ItemStack.EMPTY;
        boolean hasCircuit = false;
        var circuit = IntCircuitIngredient.circuit(seal ? SEAL_CIRCUIT : CIRCUIT);
        for (IO io : List.of(IO.IN, IO.BOTH)) {
            for (var handler : holder.getCapabilitiesFlat(io, ItemRecipeCapability.CAP)) {
                for (Object content : handler.getContents()) {
                    if (!(content instanceof ItemStack stack) || stack.isEmpty()) continue;
                    if (circuit.test(stack)) hasCircuit = true;
                    if (!TaczIntegration.isGun(stack)) continue;
                    if (!gun.isEmpty() || stack.getCount() != 1 || (seal ? VacuumFire.sealed(stack) : isRetrofitted(stack))) return ItemStack.EMPTY;
                    gun = stack;
                }
            }
        }
        return hasCircuit ? gun : ItemStack.EMPTY;
    }

    // GT permits some assemblers to void overflowing outputs. Always retain the gun until it can be inserted.
    private record NonVoidingHolder(IRecipeCapabilityHolder holder) implements IRecipeCapabilityHolder {
        @Override
        public Map<IO, List<RecipeHandlerList>> getCapabilitiesProxy() {
            return holder.getCapabilitiesProxy();
        }

        @Override
        public Map<IO, Map<RecipeCapability<?>, List<IRecipeHandler<?>>>> getCapabilitiesFlat() {
            return holder.getCapabilitiesFlat();
        }
    }
}
