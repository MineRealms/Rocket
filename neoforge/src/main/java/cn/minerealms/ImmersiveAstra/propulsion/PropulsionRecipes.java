package cn.minerealms.ImmersiveAstra.propulsion;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import com.gregtechceu.gtceu.common.recipe.builder.GTRecipeBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.fml.ModList;

import static com.gregtechceu.gtceu.api.tag.TagPrefix.plate;
import static com.gregtechceu.gtceu.api.tag.TagPrefix.ring;

/** Uses optional inputs only after both the mod and the registry entry have been checked. */
final class PropulsionRecipes {
    private static final int EV = GTValues.VA[GTValues.EV];
    private static final int IV = GTValues.VA[GTValues.IV];
    private PropulsionRecipes() {}

    public static void register(RecipeOutput provider) {
        assembler("seal").circuitMeta(5)
                .inputItems(plate, GTMaterials.Rubber, 2)
                .inputItems(ring, GTMaterials.Steel)
                .outputItems(Propulsion.SEAL.get(), 4).EUt(GTValues.VA[GTValues.MV]).duration(100).save(provider);
        assembler("tank_panel").circuitMeta(18).inputItems(plate, GTMaterials.Aluminium, 2)
                .inputItems(plate, GTMaterials.Steel).outputItems(Propulsion.TANK_PANEL.get(), 2)
                .EUt(GTValues.VA[GTValues.MV]).duration(160).save(provider);
        if (Propulsion.enabled(true)) thaumic(provider);
        if (Propulsion.enabled(false)) starlight(provider);
        if (Propulsion.alfheimEnabled()) {
            assembler("alfheim_skiff")
                    .inputItems(Propulsion.THAUMIC_IV.get()).inputItems(Propulsion.STARLIGHT_IV.get())
                    .inputItems(GTItems.FIELD_GENERATOR_IV.get()).inputItems(plate, GTMaterials.TungstenSteel, 8)
                    .outputItems(cn.minerealms.ImmersiveAstra.Astra.ALFHEIM_SKIFF_ITEM.get()).EUt(IV).duration(800).save(provider);
            mix("alfheim_charge").inputItems(net.minecraft.world.item.Items.AMETHYST_SHARD)
                    .inputFluids(new FluidStack(Propulsion.thaumicFuel(), 1000), new FluidStack(Propulsion.starlightFuel(), 1000))
                    .outputItems(cn.minerealms.ImmersiveAstra.Astra.ALFHEIM_CHARGE.get()).EUt(IV).duration(240).save(provider);
            Fluid resin = fluid("pollution:moonlight_resin");
            Item navigator = item("immersiveastra:alfheim_navigator");
            if (resin != null && navigator != null) assembler("alfheim_navigator")
                    .inputItems(Propulsion.THAUMIC_INJECTOR.get())
                    .inputItems(Propulsion.STARLIGHT_FOCUS.get())
                    .inputItems(GTItems.SENSOR_IV.get())
                    .inputItems(plate, GTMaterials.TungstenSteel, 2)
                    .inputFluids(new FluidStack(resin, 250))
                    .outputItems(navigator).EUt(IV).duration(500).save(provider);
        }
    }

    private static void thaumic(RecipeOutput provider) {
        Item thaumium = item("thaumcraft:thaumium_ingot"), salts = item("thaumcraft:salis_mundus");
        Item fireShard = item("thaumcraft:fire_shard"), orderShard = item("thaumcraft:order_shard");
        if (thaumium != null && salts != null) {
            assembler("thaumic_injector").inputItems(thaumium, 2).inputItems(salts)
                    .inputItems(plate, GTMaterials.StainlessSteel, 2).inputItems(Propulsion.SEAL.get(), 2)
                    .outputItems(Propulsion.THAUMIC_INJECTOR.get()).EUt(EV).duration(240).save(provider);
            engineEv("thaumic_engine_ev", Propulsion.THAUMIC_INJECTOR.get(), Propulsion.THAUMIC_EV.get(), provider);
            assembler("thaumic_engine_iv")
                    .inputItems(Propulsion.THAUMIC_EV.get())
                    .inputItems(thaumium, 2).inputItems(GTItems.ELECTRIC_PUMP_IV.get())
                    .inputItems(plate, GTMaterials.TungstenSteel, 2)
                    .outputItems(Propulsion.THAUMIC_IV.get()).EUt(IV).duration(600).save(provider);
        }
        if (salts != null && fireShard != null && orderShard != null)
            mix("thaumic_propellant").inputItems(salts).inputItems(fireShard).inputItems(orderShard)
                    .inputFluids(GTMaterials.Ethanol.getFluid(2000))
                    .outputFluids(new FluidStack(Propulsion.thaumicFuel(), 2000)).EUt(EV).duration(200).save(provider);
        if (ModList.get().isLoaded("pollution") && fireShard != null) {
            Fluid potentia = fluid("pollution:infused_energy"), order = fluid("pollution:infused_order");
            // Three fluid inputs need a large chemical reactor.
            if (potentia != null && order != null) GTRecipeBuilder.of(id("thaumic_propellant_essentia"),
                    GTRecipeTypes.LARGE_CHEMICAL_RECIPES).inputItems(fireShard)
                    .inputFluids(GTMaterials.Ethanol.getFluid(2000), new FluidStack(potentia, 576), new FluidStack(order, 288))
                    .outputFluids(new FluidStack(Propulsion.thaumicFuel(), 2000)).EUt(EV).duration(200).save(provider);
        }
    }

    private static void starlight(RecipeOutput provider) {
        Item lens = item("astralsorcery:glass_lens"), crystal = item("astralsorcery:rock_crystal");
        Item attuned = item("astralsorcery:attuned_rock_crystal");
        Fluid starlight = fluid("astralsorcery:liquid_starlight");
        Item industrialLens = ModList.get().isLoaded("pollution") ? item("pollution:astral_lens_basic") : null;
        if (lens != null && crystal != null) assembler("starlight_focus").inputItems(lens).inputItems(crystal)
                .inputItems(plate, GTMaterials.Silver, 2)
                .outputItems(Propulsion.STARLIGHT_FOCUS.get()).EUt(EV).duration(240).save(provider);
        if (industrialLens != null && crystal != null) assembler("starlight_focus_industrial").inputItems(industrialLens).inputItems(crystal)
                    .outputItems(Propulsion.STARLIGHT_FOCUS.get()).EUt(EV).duration(200).save(provider);
        if (crystal != null && (lens != null || industrialLens != null)) {
            engineEv("starlight_engine_ev", Propulsion.STARLIGHT_FOCUS.get(), Propulsion.STARLIGHT_EV.get(), provider);
            if (attuned != null) assembler("starlight_engine_iv")
                .inputItems(Propulsion.STARLIGHT_EV.get())
                .inputItems(attuned).inputItems(GTItems.SENSOR_IV.get())
                .inputItems(plate, GTMaterials.TungstenSteel, 2)
                .outputItems(Propulsion.STARLIGHT_IV.get()).EUt(IV).duration(600).save(provider);
        }
        if (starlight != null) mix("starlight_propellant").inputFluids(new FluidStack(starlight, 1000), GTMaterials.DistilledWater.getFluid(1000))
                .outputFluids(new FluidStack(Propulsion.starlightFuel(), 2000)).EUt(EV).duration(200).save(provider);
    }

    private static void engineEv(String name, Item component, Item propulsion, RecipeOutput provider) {
        assembler(name).inputItems(component).inputItems(GTItems.ELECTRIC_PUMP_EV.get())
                .inputItems(GTItems.SENSOR_EV.get()).inputItems(Propulsion.TANK_PANEL.get(), 2)
                .outputItems(propulsion).EUt(EV).duration(500).save(provider);
    }

    private static GTRecipeBuilder assembler(String name) { return GTRecipeBuilder.of(id(name), GTRecipeTypes.ASSEMBLER_RECIPES); }
    private static GTRecipeBuilder mix(String name) { return GTRecipeBuilder.of(id(name), GTRecipeTypes.MIXER_RECIPES); }
    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("immersiveastra", "arcane/"+path); }
    private static Item item(String id) { return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElse(null); }
    private static Fluid fluid(String id) { return BuiltInRegistries.FLUID.getOptional(ResourceLocation.parse(id)).orElse(null); }
}
