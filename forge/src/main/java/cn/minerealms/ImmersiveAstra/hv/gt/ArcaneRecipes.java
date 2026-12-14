package cn.minerealms.ImmersiveAstra.hv.gt;

import cn.minerealms.ImmersiveAstra.hv.ArcaneContent;
import cn.minerealms.ImmersiveAstra.hv.HvContent;
import cn.minerealms.ImmersiveAstra.hv.HvPropulsion;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;

/** Uses optional inputs only after both the mod and the registry entry have been checked. */
public final class ArcaneRecipes {
    private static final int EV=GTValues.VA[GTValues.EV];
    private static final int IV=GTValues.VA[GTValues.IV];
    private ArcaneRecipes() {}

    public static void register(Consumer<FinishedRecipe> provider) {
        if(ArcaneContent.enabled(HvPropulsion.THAUMIC_EV_V1))thaumic(provider);
        if(ArcaneContent.enabled(HvPropulsion.STARLIGHT_EV_V1))starlight(provider);
        if(ArcaneContent.alfheimEnabled()){
            assembler("alfheim_skiff")
                    .inputItems(ArcaneContent.engine(HvPropulsion.THAUMIC_IV_V1))
                    .inputItems(ArcaneContent.engine(HvPropulsion.STARLIGHT_IV_V1))
                    .inputItems(GTItems.FIELD_GENERATOR_IV.get())
                    .inputItems(plate,GTMaterials.TungstenSteel,8)
                    .outputItems(ArcaneContent.ALFHEIM_SKIFF_ITEM.get()).EUt(IV).duration(800).save(provider);
            mix("alfheim_charge").inputItems(Items.AMETHYST_SHARD)
                    .inputFluids(new FluidStack(ArcaneContent.thaumicFuel(),1000),
                            new FluidStack(ArcaneContent.starlightFuel(),1000))
                    .outputItems(ArcaneContent.ALFHEIM_CHARGE.get()).EUt(IV).duration(240).save(provider);
            Fluid resin=fluid("pollution:moonlight_resin");
            if(resin!=null)assembler("alfheim_navigator")
                    .inputItems(ArcaneContent.THAUMIC_INJECTOR.get())
                    .inputItems(ArcaneContent.STARLIGHT_FOCUS.get())
                    .inputItems(GTItems.SENSOR_IV.get())
                    .inputItems(plate,GTMaterials.TungstenSteel,2)
                    .inputFluids(new FluidStack(resin,250))
                    .outputItems(ArcaneContent.ALFHEIM_NAVIGATOR.get()).EUt(IV).duration(500).save(provider);
        }
    }

    private static void thaumic(Consumer<FinishedRecipe> provider) {
        Item thaumium=item("thaumcraft:thaumium_ingot"), salts=item("thaumcraft:salis_mundus");
        Item fireShard=item("thaumcraft:fire_shard"), orderShard=item("thaumcraft:order_shard");
        if(thaumium!=null&&salts!=null){
            assembler("thaumic_injector").inputItems(thaumium,2).inputItems(salts)
                    .inputItems(plate,GTMaterials.StainlessSteel,2).inputItems(HvContent.SEAL.get(),2)
                    .outputItems(ArcaneContent.THAUMIC_INJECTOR.get()).EUt(EV).duration(240).save(provider);
            assembler("thaumic_engine_iv")
                    .inputItems(ArcaneContent.engine(HvPropulsion.THAUMIC_EV_V1))
                    .inputItems(thaumium,2).inputItems(GTItems.ELECTRIC_PUMP_IV.get())
                    .inputItems(plate,GTMaterials.TungstenSteel,2)
                    .outputItems(ArcaneContent.engine(HvPropulsion.THAUMIC_IV_V1)).EUt(IV).duration(600).save(provider);
        }
        engineEv("thaumic_engine_ev",ArcaneContent.THAUMIC_INJECTOR.get(),HvPropulsion.THAUMIC_EV_V1,provider);
        if(salts!=null&&fireShard!=null&&orderShard!=null)
            mix("thaumic_propellant").inputItems(salts).inputItems(fireShard).inputItems(orderShard)
                    .inputFluids(GTMaterials.Ethanol.getFluid(2000))
                    .outputFluids(new FluidStack(ArcaneContent.thaumicFuel(),2000)).EUt(EV).duration(200).save(provider);
        if(ModList.get().isLoaded("pollution")&&fireShard!=null){
            Fluid potentia=fluid("pollution:infused_energy"), order=fluid("pollution:infused_order");
            if(potentia!=null&&order!=null)GTRecipeTypes.CHEMICAL_RECIPES
                    .recipeBuilder(id("thaumic_propellant_essentia")).inputItems(fireShard)
                    .inputFluids(GTMaterials.Ethanol.getFluid(2000),new FluidStack(potentia,576),new FluidStack(order,288))
                    .outputFluids(new FluidStack(ArcaneContent.thaumicFuel(),2000)).EUt(EV).duration(200).save(provider);
        }
    }

    private static void starlight(Consumer<FinishedRecipe> provider) {
        Item lens=item("astralsorcery:glass_lens"), crystal=item("astralsorcery:rock_crystal");
        Item attuned=item("astralsorcery:attuned_rock_crystal");
        Fluid starlight=fluid("astralsorcery:liquid_starlight");
        if(lens!=null&&crystal!=null)assembler("starlight_focus").inputItems(lens).inputItems(crystal)
                .inputItems(plate,GTMaterials.Silver,2)
                .outputItems(ArcaneContent.STARLIGHT_FOCUS.get()).EUt(EV).duration(240).save(provider);
        if(ModList.get().isLoaded("pollution")&&crystal!=null){
            Item industrialLens=item("pollution:astral_lens_basic");
            if(industrialLens!=null)assembler("starlight_focus_industrial").inputItems(industrialLens).inputItems(crystal)
                    .outputItems(ArcaneContent.STARLIGHT_FOCUS.get()).EUt(EV).duration(200).save(provider);
        }
        engineEv("starlight_engine_ev",ArcaneContent.STARLIGHT_FOCUS.get(),HvPropulsion.STARLIGHT_EV_V1,provider);
        if(attuned!=null)assembler("starlight_engine_iv")
                .inputItems(ArcaneContent.engine(HvPropulsion.STARLIGHT_EV_V1))
                .inputItems(attuned).inputItems(GTItems.SENSOR_IV.get())
                .inputItems(plate,GTMaterials.TungstenSteel,2)
                .outputItems(ArcaneContent.engine(HvPropulsion.STARLIGHT_IV_V1)).EUt(IV).duration(600).save(provider);
        if(starlight!=null)mix("starlight_propellant").inputFluids(new FluidStack(starlight,1000),GTMaterials.DistilledWater.getFluid(1000))
                .outputFluids(new FluidStack(ArcaneContent.starlightFuel(),2000)).EUt(EV).duration(200).save(provider);
    }

    private static void engineEv(String name,Item component,HvPropulsion propulsion,Consumer<FinishedRecipe> provider) {
        assembler(name).inputItems(component).inputItems(GTItems.ELECTRIC_PUMP_EV.get())
                .inputItems(GTItems.SENSOR_EV.get()).inputItems(HvContent.TANK_PANEL.get(),2)
                .outputItems(ArcaneContent.engine(propulsion)).EUt(EV).duration(500).save(provider);
    }

    private static GTRecipeBuilder assembler(String name){return GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id(name));}
    private static GTRecipeBuilder mix(String name){return GTRecipeTypes.MIXER_RECIPES.recipeBuilder(id(name));}
    private static ResourceLocation id(String path){return ResourceLocation.fromNamespaceAndPath("immersiveastra","arcane/"+path);}
    private static Item item(String id){var item=ForgeRegistries.ITEMS.getValue(ResourceLocation.parse(id));return item==Items.AIR?null:item;}
    private static Fluid fluid(String id){var fluid=ForgeRegistries.FLUIDS.getValue(ResourceLocation.parse(id));return fluid==Fluids.EMPTY?null:fluid;}
}
