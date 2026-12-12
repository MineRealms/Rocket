package cn.minerealms.ImmersiveAstra.frontier.agriculture;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.frontier.proxima.ProximaFrontier;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import java.util.function.Consumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import static cn.minerealms.ImmersiveAstra.frontier.agriculture.MartianAgriculture.*;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;

public final class FarmRecipes {
    private FarmRecipes() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "frontier/" + path);
    }

    // GTMFO 0.0.9 registers through GTRecipeTypes.register. Its machines use the GT namespace.
    private static GTRecipeType machine(String name) {
        var type = BuiltInRegistries.RECIPE_TYPE.get(ResourceLocation.fromNamespaceAndPath("gtceu", name));
        return type instanceof GTRecipeType gt ? gt : null;
    }

    public static void register(Consumer<FinishedRecipe> out) {
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("hydroponic_beds"))
                .inputItems(MARL.get().asItem(), 4).inputItems(plate, GTMaterials.StainlessSteel, 4)
                .inputItems(plate, GTMaterials.Polyethylene, 4).inputItems(GTItems.ELECTRIC_PUMP_MV.get())
                .inputItems(CustomTags.MV_CIRCUITS, 1).inputFluids(GTMaterials.Water.getFluid(1000))
                .outputItems(BED.get().asItem(), 4).duration(200).EUt(GTValues.VA[GTValues.MV]).save(out);
        if (!ModList.get().isLoaded("gtmfo")) return;

        var house = machine("greenhouse");
        if (house != null) {
            house.recipeBuilder(id("lantern_harvest")).inputItems(SEED.get()).circuitMeta(4)
                    .inputFluids(GTMaterials.Water.getFluid(2000)).outputItems(SEED.get())
                    .outputItems(FRUIT.get(), 6).duration(1000).EUt(120).save(out);
            house.recipeBuilder(id("tuber_harvest")).inputItems(TUBER.get()).circuitMeta(5)
                    .inputFluids(GTMaterials.Water.getFluid(2000)).outputItems(TUBER.get(), 7)
                    .duration(1200).EUt(120).save(out);
        }
        var slicer = machine("slicer");
        if (slicer != null) slicer.recipeBuilder(id("tuber_slices")).inputItems(TUBER.get())
                .outputItems(CHIPS.get(), 3).duration(40).EUt(16).save(out);

        var cooker = machine("multicooker");
        if (cooker != null) {
            cooker.recipeBuilder(id("cavern_stew")).inputItems(CHIPS.get(), 3).inputItems(Items.BOWL, 2)
                    .inputItems(ProximaFrontier.CAP.get(), 2).inputItems(FRUIT.get(), 2)
                    .inputFluids(GTMaterials.Water.getFluid(500)).outputItems(STEW.get()).outputItems(STEW.get())
                    .duration(160).EUt(30).save(out);
            cooker.recipeBuilder(id("dusk_preserve")).inputItems(ProximaFrontier.BERRY.get(), 3)
                    .inputItems(FRUIT.get(), 3).inputItems(Items.SUGAR)
                    .outputItems(PRESERVE.get(), 4).duration(240).EUt(30).save(out);
        }
        var kitchen = machine("cuisine_assembler");
        var bun = ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("gtmfo:bun_sliced"));
        if (kitchen != null && bun != null && bun != Items.AIR) {
            kitchen.recipeBuilder(id("lantern_pita")).inputItems(bun, 2).inputItems(BAKED.get())
                    .inputItems(FRUIT.get()).inputItems(ProximaFrontier.CAP.get())
                    .outputItems(POCKET.get(), 2).duration(100).EUt(30).save(out);
        }
    }
}
