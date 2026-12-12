package cn.minerealms.ImmersiveAstra.environment.equipment;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes;
import cn.minerealms.ImmersiveAstra.hv.HvContent;
import cn.minerealms.ImmersiveAstra.lunar.LunarContent;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;

/** Called by Rocket's GT addon only when the optional host is available. */
final class HabitatEquipmentRecipes {
    private HabitatEquipmentRecipes() {}

    static void add(Consumer<FinishedRecipe> provider) {
        assembler("exoskeleton", GTValues.EV, 360)
                .inputItems(GTItems.ELECTRIC_PISTON_EV.get(), 2)
                .inputItems(AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 3)
                .inputItems(GTItems.BATTERY_HV_LITHIUM.get())
                .inputItems(CustomTags.EV_CIRCUITS, 1)
                .outputItems(HabitatEquipment.FRAME.get()).save(provider);

        assembler("expedition_helmet", GTValues.HV, 260)
                .inputItems(plate, GTMaterials.Aluminium, 3)
                .inputItems(HvContent.SEAL.get(), 2)
                .inputItems(GTItems.BATTERY_HV_LITHIUM.get())
                .inputItems(new ItemStack(Items.GLASS_PANE))
                .outputItems(HabitatEquipment.HELMET.get()).save(provider);

        assembler("monitor", GTValues.HV, 180)
                .inputItems(GTItems.SENSOR_HV.get())
                .inputItems(new ItemStack(Items.COMPASS))
                .inputItems(HvContent.TANK_PANEL.get())
                .outputItems(HabitatEquipment.MONITOR.get()).save(provider);

        assembler("emergency_air", GTValues.HV, 160)
                .inputItems(LunarContent.SUPPLY_CARTRIDGE.get())
                .inputItems(HvContent.SEAL.get())
                .outputItems(HabitatEquipment.RESCUE_AIR.get(), 3).save(provider);

        assembler("pulse_defender", GTValues.EV, 280)
                .inputItems(GTItems.EMITTER_EV.get())
                .inputItems(GTItems.BATTERY_HV_LITHIUM.get())
                .inputItems(AstraIndustryRecipes.PRESSURE_LAMINATE.get())
                .inputItems(new ItemStack(Items.AMETHYST_SHARD, 4))
                .outputItems(HabitatEquipment.PULSE.get()).save(provider);

        assembler("rescue_tether", GTValues.HV, 250)
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.get())
                .inputItems(HvContent.TANK_PANEL.get(), 2)
                .inputItems(GTItems.BATTERY_HV_LITHIUM.get())
                .inputItems(new ItemStack(Items.CHAIN, 2))
                .outputItems(HabitatEquipment.TETHER.get()).save(provider);

        assembler("rescue_flare", GTValues.HV, 100)
                .inputItems(plate, GTMaterials.Copper, 1)
                .inputItems(new ItemStack(Items.GLOWSTONE_DUST, 2))
                .inputItems(new ItemStack(Items.REDSTONE))
                .outputItems(new ItemStack(HabitatEquipment.FLARE.get(), 4)).save(provider);
    }

    private static GTRecipeBuilder assembler(String name, int tier, int duration) {
        return GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(
                ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "habitat_gear/" + name))
                .EUt(GTValues.VA[tier]).duration(duration);
    }
}
