package cn.minerealms.ImmersiveAstra.civilization.gt;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.civilization.Civilization;
import cn.minerealms.ImmersiveAstra.civilization.ExpeditionMaterials;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;
import java.util.function.Consumer;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;

public final class ExpeditionRecipes {
    public static void register(Consumer<FinishedRecipe> output) {
        if (!ModList.get().isLoaded("gcyr")) return;
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "expedition/etched_resonance_plate"))
                .notConsumable(Civilization.STANDARD.get())
                .inputItems(ExpeditionMaterials.GROUND_OPTICAL_GLASS.get(), 2)
                .inputItems(ExpeditionMaterials.SINTERED_REGOLITH_BINDER.get())
                .inputItems(plate, GTMaterials.StainlessSteel, 1)
                .outputItems(ExpeditionMaterials.ETCHED_RESONANCE_PLATE.get())
                .EUt(GTValues.VA[GTValues.EV]).duration(240).save(output);
    }

    private ExpeditionRecipes() {}
}
