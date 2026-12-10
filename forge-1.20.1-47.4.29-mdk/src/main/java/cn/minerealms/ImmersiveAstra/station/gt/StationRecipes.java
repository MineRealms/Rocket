package cn.minerealms.ImmersiveAstra.station.gt;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.hv.HvContent;
import cn.minerealms.ImmersiveAstra.lunar.LunarContent;
import cn.minerealms.ImmersiveAstra.station.StationBlocks;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;

public final class StationRecipes {
    private StationRecipes() {}

    public static void register(Consumer<FinishedRecipe> provider) {
        int hv = GTValues.VA[GTValues.HV];

        assembler("s0_casing")
                .inputItems(plate, GTMaterials.Steel, 4)
                .inputItems(plate, GTMaterials.Aluminium, 2)
                .inputItems(HvContent.SEAL.get(), 2)
                .outputItems(StationBlocks.CASING_ITEM.get(), 4)
                .EUt(hv).duration(200)
                .save(provider);

        assembler("s0_floor")
                .circuitMeta(24)
                .inputItems(plate, GTMaterials.Steel, 3)
                .inputItems(plate, GTMaterials.Aluminium, 1)
                .outputItems(StationBlocks.FLOOR_ITEM.get(), 4)
                .EUt(hv).duration(200)
                .save(provider);

        assembler("s0_window")
                .inputItems(new ItemStack(Items.GLASS, 4))
                .inputItems(plate, GTMaterials.Steel, 2)
                .inputItems(HvContent.SEAL.get(), 2)
                .outputItems(StationBlocks.WINDOW_ITEM.get(), 4)
                .EUt(hv).duration(200)
                .save(provider);
    }

    public static void registerControllers(Consumer<FinishedRecipe> provider, MachineDefinition core) {
        int hv = GTValues.VA[GTValues.HV];

        assembler("s0_core")
                .inputItems(LunarContent.STATION_CORE.get())
                .inputItems(GTItems.INTEGRATED_CIRCUIT_HV.get(), 2)
                .inputItems(HvContent.SEAL.get(), 4)
                .inputItems(plate, GTMaterials.Steel, 4)
                .inputItems(GTItems.ELECTRIC_PUMP_HV.get())
                .outputItems(core)
                .EUt(hv).duration(600)
                .save(provider);
    }

    private static GTRecipeBuilder assembler(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "station/" + name);
        return GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id);
    }
}
