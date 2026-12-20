package cn.minerealms.ImmersiveAstra.gcyr;

import argent_matter.gcyr.data.recipe.builder.RocketFuelRecipeBuilder;
import com.mojang.logging.LogUtils;
import java.util.function.Consumer;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.registries.ForgeRegistries;

/** Loaded only when the legacy Pollution hook and GCYR codec builder are both present. */
public final class PollutionFuels {
    private PollutionFuels() {}

    public static void register(Consumer<FinishedRecipe> recipes) {
        // GCYR rocket fuel uses 13.0. Keep both magical upgrades above it, with a capped advantage.
        add(recipes,"infernal_blaze_propellant",14f);
        add(recipes,"dragon_pulse_fuel",19f);
    }

    private static void add(Consumer<FinishedRecipe> recipes,String name,float energy) {
        for(String namespace:new String[]{"pollution","gtceu"}){
            var id=ResourceLocation.fromNamespaceAndPath(namespace,name);
            var fluid=ForgeRegistries.FLUIDS.getValue(id);
            if(fluid==null || fluid==Fluids.EMPTY)continue;
            RocketFuelRecipeBuilder.rocketFuel(fluid,energy,1).save(recipes,
                    ResourceLocation.fromNamespaceAndPath("immersiveastra","pollution/"+name));
            return;
        }
        LogUtils.getLogger().warn("[Immersive Astra] Missing optional Pollution propellant {}",name);
    }
}
