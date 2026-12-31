package cn.minerealms.ImmersiveAstra.compat.tacz;

import cn.minerealms.ImmersiveAstra.IA;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.IRecipeCapabilityHolder;
import com.gregtechceu.gtceu.api.capability.recipe.IRecipeHandler;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeHandlerList;
import com.gregtechceu.gtceu.api.recipe.ActionResult;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.crafting.CraftingHelper;
import net.minecraftforge.fml.ModList;

import java.util.List;
import java.util.Map;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.ring;

public final class TaczRetrofit {
    private static final ResourceLocation RECIPE = ResourceLocation.fromNamespaceAndPath(IA.MODID, "tacz/space_retrofit");
    private static final ResourceLocation ASSEMBLER_RECIPE = RECIPE.withPrefix("assembler/");
    private static final String MARKER = "immersiveastra:tacz_space_retrofit";
    private static final int VERSION = 1;
    private static final int CIRCUIT = 31;
    private static final ResourceLocation SEAL = ResourceLocation.fromNamespaceAndPath(IA.MODID, "tacz/vacuum_seal");
    private static final ResourceLocation ASSEMBLER_SEAL = SEAL.withPrefix("assembler/");
    private static final int SEAL_CIRCUIT = 30;

    private TaczRetrofit() {}

    public static void init() {
        // Register even without TaCZ so GT can decode a saved recipe after TaCZ is removed.
        CraftingHelper.register(ExactStackIngredient.TYPE, ExactStackIngredient.SERIALIZER);
        if (ModList.get().isLoaded("tacz")) {
            GTRecipeTypes.ASSEMBLER_RECIPES.addCustomRecipeLogic(TaczRetrofit::createRecipe);
        }
    }

    public static boolean isRetrofitted(ItemStack stack) {
        return stack.hasTag() && stack.getTag().contains(MARKER, Tag.TAG_INT)
                && stack.getTag().getInt(MARKER) >= VERSION;
    }

    public static boolean isRetrofitRecipe(GTRecipe recipe) {
        return recipe != null && (ASSEMBLER_RECIPE.equals(recipe.getId()) || ASSEMBLER_SEAL.equals(recipe.getId()));
    }

    public static boolean canStart(GTRecipe recipe, IRecipeCapabilityHolder holder) {
        boolean seal = ASSEMBLER_SEAL.equals(recipe.getId());
        if (!enabled(seal) || recipe.getTotalRuns() != 1) return false;
        ItemStack gun = findGun(holder, seal);
        var inputs = recipe.getInputContents(ItemRecipeCapability.CAP);
        var outputs = recipe.getOutputContents(ItemRecipeCapability.CAP);
        return !gun.isEmpty() && inputs.size() == (seal ? 5 : 6) && outputs.size() == 1
                && inputs.get(0).content instanceof SizedIngredient input && input.getAmount() == 1
                && input.getInner() instanceof ExactStackIngredient exact && exact.test(gun)
                && outputs.get(0).content instanceof SizedIngredient result && result.getAmount() == 1
                && result.getInner() instanceof ExactStackIngredient;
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
        output.getOrCreateTag().putInt(MARKER, VERSION);
        return GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(RECIPE)
                .input(ItemRecipeCapability.CAP, SizedIngredient.create(new ExactStackIngredient(gun), 1))
                .inputItems(plate, GTMaterials.Titanium, 2)
                .inputItems(plate, GTMaterials.Polytetrafluoroethylene, 1)
                .inputItems(CustomTags.EV_CIRCUITS, 1)
                .inputItems(GTItems.SENSOR_EV.get())
                .circuitMeta(CIRCUIT)
                .output(ItemRecipeCapability.CAP, SizedIngredient.create(new ExactStackIngredient(output), 1))
                .EUt(GTValues.VA[GTValues.EV])
                .duration(200)
                .buildRawRecipe();
    }

    private static boolean enabled(boolean seal) {
        return seal ? TaczIntegration.enabled() && TaczPlatform.vacuumSeal() : TaczIntegration.retrofitEnabled();
    }

    private static GTRecipe sealRecipe(ItemStack gun) {
        ItemStack output = gun.copy();
        VacuumFire.seal(output);
        return GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(SEAL)
                .input(ItemRecipeCapability.CAP, SizedIngredient.create(new ExactStackIngredient(gun), 1))
                .inputItems(plate, GTMaterials.StainlessSteel, 2)
                .inputItems(ring, GTMaterials.Rubber, 2)
                .inputItems(CustomTags.HV_CIRCUITS, 1)
                .circuitMeta(SEAL_CIRCUIT)
                .output(ItemRecipeCapability.CAP, SizedIngredient.create(new ExactStackIngredient(output), 1))
                .EUt(GTValues.VA[GTValues.HV])
                .duration(200)
                .buildRawRecipe();
    }

    private static ItemStack findGun(IRecipeCapabilityHolder holder, boolean seal) {
        ItemStack gun = ItemStack.EMPTY;
        boolean hasCircuit = false;
        var circuit = IntCircuitIngredient.of(seal ? SEAL_CIRCUIT : CIRCUIT);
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
