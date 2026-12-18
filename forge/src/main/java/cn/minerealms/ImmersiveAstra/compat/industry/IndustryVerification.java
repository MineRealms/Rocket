package cn.minerealms.ImmersiveAstra.compat.industry;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.core.progression.Tier;
import cn.minerealms.ImmersiveAstra.station.StationModule;
import cn.minerealms.ImmersiveAstra.station.StationModules;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.config.ConfigHolder;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Audits the actual loaded recipes after Forge and GT tags have been bound. */
public final class IndustryVerification {
    private static final Set<String> MATERIAL_BATCHES = Set.of("station_modules/vacuum_baffles",
            "station_modules/microgravity_substrate", "station_modules/cryogenic_manifolds", "station_engineering/brazed_blank");

    private static final Map<Tier, List<String>> MILESTONES = Map.of(
            Tier.LV, List.of("industry/lv/seal"),
            Tier.MV, List.of("hv/seal", "hv/tank_panel"),
            Tier.HV, List.of("hv/p01_kit", "hv/l10_kit", "lunar/c20_kit", "lunar/hv_eva_kit", "lunar/hv_thermal_shield",
                    "lunar/hv_thermal_shield_researched", "station/s0_core", "station/s0_floor", "station_modules/station_hv_workshop"),
            Tier.EV, List.of("industry/ev/pressure_laminate", "industry/ev/airlock_frames",
                    "station_modules/station_ev_workshop"),
            Tier.IV, List.of("industry/iv/vacuum_baffle", "industry/iv/bulk_station_casing", "station_modules/station_iv_orbital_assembly",
                    "station_modules/station_iv_gravity_chamber", "station_modules/mount", "station_modules/calibrated_rail",
                    "station_modules/load_ring", "station_modules/thermal_panel", "station_modules/bulkhead_batch"),
            Tier.LuV, List.of("industry/luv/launch_complex", "industry/luv/s50_kit", "industry/luv/cryogenic_manifold", "station_modules/station_luv_vacuum_chamber",
                    "station_modules/station_luv_orbital_materials", "station_modules/station_luv_gravity_control",
                    "station_engineering/brazed_blank", "station_modules/vacuum_baffles",
                    "station_modules/microgravity_substrate", "station_modules/cryogenic_manifolds"),
            Tier.ZPM, List.of("industry/zpm/linear_drive", "station_modules/station_zpm_cleanroom",
                    "station_modules/station_zpm_precision_assembly", "station_modules/precision_linear_drive"),
            Tier.UV, List.of("industry/uv/guidance_carriage", "elevator/space_elevator_ground_terminal",
                    "elevator/space_elevator_orbit_terminal", "elevator/elevator_orbital_assembler",
                    "elevator/elevator_orbital_extractor", "elevator/elevator_orbital_miner"),
            Tier.UHV, List.of("heavy_elevator/rail_laminate", "heavy_elevator/drive_mk_1", "heavy_elevator/drive_mk_2",
                    "heavy_elevator/drive_mk_3", "heavy_elevator/drive_mk_4", "elevator/heavy_space_elevator_ground_terminal",
                    "elevator/heavy_space_elevator_orbit_terminal", "heavy_elevator/heavy_elevator_orbital_assembler",
                    "heavy_elevator/heavy_elevator_orbital_extractor", "heavy_elevator/heavy_elevator_orbital_miner"));

    // Created by signed flight and research events.
    private static final Set<String> MISSION_INPUTS = Set.of("hv_ground_certificate", "hv_guidance_data",
            "hv_orbital_data", "hv_crew_certificate", "hv_vacuum_certificate", "lunar_sample", "lunar_data",
            "sealed_regolith_core");
    // These are acquired through the other mod's mining, altar or attunement mechanics.
    private static final Set<ResourceLocation> NON_GT_ITEMS = Set.of(
            ResourceLocation.parse("thaumcraft:fire_shard"), ResourceLocation.parse("thaumcraft:order_shard"),
            ResourceLocation.parse("astralsorcery:glass_lens"), ResourceLocation.parse("astralsorcery:rock_crystal"),
            ResourceLocation.parse("astralsorcery:attuned_rock_crystal"));
    private static final ResourceLocation LIGHTWELL_OUTPUT = ResourceLocation.parse("astralsorcery:liquid_starlight");

    private IndustryVerification() {}

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        IaCommands.mount(event.getDispatcher(), IaCommands.admin()
                .then(Commands.literal("industry").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("verify").executes(context -> {
                            try {
                                return verify(context.getSource());
                            } catch (RuntimeException error) {
                                LogUtils.getLogger().error("ASTRA_INDUSTRY audit failed", error);
                                context.getSource().sendFailure(Component.literal("ASTRA_INDUSTRY FAIL " + error));
                                return 0;
                            }
                        }))));
    }

    private static boolean matchesMilestone(GTRecipe recipe, String path, Tier tier) {
        if (recipe == null) return false;
        var power = recipe.getInputEUt();
        if (MATERIAL_BATCHES.contains(path)) {
            return recipe.getType() == StationModules.recipes(StationModule.MATERIALS)
                    && power.amperage() == 4 && power.voltage() == Tier.IV.conventionalRecipeEuPerTick()
                    && power.getTotalEU() == tier.conventionalRecipeEuPerTick();
        }
        return power.voltage() == tier.conventionalRecipeEuPerTick()
                && (tier != Tier.LuV || recipe.getType() == GTRecipeTypes.ASSEMBLY_LINE_RECIPES);
    }

    // Only the LuV materials bay accepts these four-channel processes.
    private static int productionTier(GTRecipe recipe) {
        return recipe.getType() == StationModules.recipes(StationModule.MATERIALS)
                ? StationModule.MATERIALS.tier : RecipeHelper.getRecipeEUtTier(recipe);
    }

    private static int verify(CommandSourceStack source) {
        var server = source.getServer();
        List<GTRecipe> astra = new ArrayList<>();
        Map<String, GTRecipe> astraByPath = new HashMap<>();
        Map<Item, Integer> itemProducers = new HashMap<>();
        Map<Fluid, Integer> fluidProducers = new HashMap<>();
        List<String> failures = new ArrayList<>();
        for (Recipe<?> recipe : server.getRecipeManager().getRecipes()) {
            if (recipe instanceof GTRecipe gt) {
                if (owned(gt.getId())) {
                    String path = gt.getId().getPath();
                    astra.add(gt);
                    astraByPath.put(path.substring(path.indexOf('/') + 1), gt);
                    // A ground terminal or laminate cannot require its own orbital bay.
                    String type = gt.recipeType.registryName.getPath();
                    if (type.startsWith("elevator_orbital_") || type.startsWith("heavy_elevator_orbital_")) continue;
                }
                if (!gt.recipeType.getRecipesInCategory(gt.recipeCategory).contains(gt)) continue;
                int tier = productionTier(gt);
                for (var output : RecipeHelper.getOutputContents(gt, ItemRecipeCapability.CAP)) {
                    for (var stack : output.getItems()) {
                        if (!stack.isEmpty()) itemProducers.merge(stack.getItem(), tier, Math::min);
                    }
                }
                for (var output : RecipeHelper.getOutputContents(gt, FluidRecipeCapability.CAP)) {
                    for (var stack : output.getStacks()) {
                        if (!stack.isEmpty()) fluidProducers.merge(stack.getFluid(), tier, Math::min);
                    }
                }
            } else if (recipe instanceof CraftingRecipe || recipe instanceof AbstractCookingRecipe) {
                ItemStack output = recipe.getResultItem(server.registryAccess());
                if (!output.isEmpty()) itemProducers.merge(output.getItem(), 0, Math::min);
            }
        }
        boolean highTier = ConfigHolder.INSTANCE.machines.highTierContent;
        var tiers = new EnumMap<Tier, Integer>(Tier.class);
        for (var entry : MILESTONES.entrySet()) {
            Tier tier = entry.getKey();
            if (tier == Tier.UHV && !highTier) continue;
            for (String path : entry.getValue()) {
                GTRecipe recipe = astraByPath.get(path);
                if (!matchesMilestone(recipe, path, tier)) {
                    failures.add(path + " missing or wrong voltage for " + tier);
                } else {
                    tiers.merge(tier, 1, Integer::sum);
                }
            }
        }
        int batches = 0;
        boolean reportedBatchError = false;
        for (GTRecipe recipe : astra) {
            int before = failures.size();
            validate(recipe, itemProducers, fluidProducers, failures);
            if (failures.size() == before) {
                try {
                    IndustryBatchVerification.run(recipe);
                    batches++;
                } catch (RuntimeException error) {
                    if (!reportedBatchError) {
                        LogUtils.getLogger().error("First GT IO failure for {}", recipe.getId(), error);
                        reportedBatchError = true;
                    }
                    failures.add(recipe.getId() + " failed GT IO: " + error);
                }
            }
        }
        for (String failure : failures) {
            source.sendFailure(Component.literal("ASTRA_INDUSTRY " + failure));
        }
        String summary = "ASTRA_INDUSTRY " + (failures.isEmpty() ? "PASS" : "FAIL")
                + " recipes=" + astra.size() + " batches=" + batches + " tiers=" + tiers + " failures=" + failures.size();
        source.sendSuccess(() -> Component.literal(summary), false);
        return failures.isEmpty() ? 1 : 0;
    }

    private static void validate(GTRecipe recipe, Map<Item, Integer> items, Map<Fluid, Integer> fluids,
                                 List<String> failures) {
        String id = recipe.getId().toString();
        if (!recipe.recipeCategory.shouldRegisterDisplays()
                || !recipe.recipeType.getRecipesInCategory(recipe.recipeCategory).contains(recipe)) {
            failures.add(id + " missing from GT recipe browser category");
        }
        var itemInputs = RecipeHelper.getInputContents(recipe, ItemRecipeCapability.CAP);
        var fluidInputs = RecipeHelper.getInputContents(recipe, FluidRecipeCapability.CAP);
        var itemOutputs = RecipeHelper.getOutputContents(recipe, ItemRecipeCapability.CAP);
        var fluidOutputs = RecipeHelper.getOutputContents(recipe, FluidRecipeCapability.CAP);
        if (recipe.duration <= 0 || itemOutputs.isEmpty() && fluidOutputs.isEmpty()
                || itemInputs.size() > recipe.recipeType.getMaxInputs(ItemRecipeCapability.CAP)
                || fluidInputs.size() > recipe.recipeType.getMaxInputs(FluidRecipeCapability.CAP)
                || itemOutputs.size() > recipe.recipeType.getMaxOutputs(ItemRecipeCapability.CAP)
                || fluidOutputs.size() > recipe.recipeType.getMaxOutputs(FluidRecipeCapability.CAP)
                || itemOutputs.stream().anyMatch(output -> Arrays.stream(output.getItems()).allMatch(ItemStack::isEmpty))
                || fluidOutputs.stream().anyMatch(output -> Arrays.stream(output.getStacks()).allMatch(FluidStack::isEmpty))) {
            failures.add(id + " has an empty output, an invalid duration or too many IO slots");
        }
        int tier = productionTier(recipe);
        for (var input : itemInputs) {
            ItemStack[] choices = input.getItems();
            if (Arrays.stream(choices).noneMatch(stack -> !stack.isEmpty() && accessible(stack, tier, items))) {
                failures.add(id + " has no matching item producer at its tier for " + input.toJson());
            }
        }
        for (var input : fluidInputs) {
            if (Arrays.stream(input.getStacks()).noneMatch(stack -> !stack.isEmpty()
                    && (LIGHTWELL_OUTPUT.equals(ForgeRegistries.FLUIDS.getKey(stack.getFluid()))
                        || fluids.getOrDefault(stack.getFluid(), Integer.MAX_VALUE) <= tier))) {
                failures.add(id + " has no matching fluid producer at its tier for " + input.toJson());
            }
        }
    }

    private static boolean accessible(ItemStack stack, int tier, Map<Item, Integer> producers) {
        ResourceLocation item = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return item != null && (item.getNamespace().equals("minecraft")
                || NON_GT_ITEMS.contains(item) || owned(item) && MISSION_INPUTS.contains(item.getPath())
                || producers.getOrDefault(stack.getItem(), Integer.MAX_VALUE) <= tier);
    }

    private static boolean owned(ResourceLocation id) {
        return id.getNamespace().equals(IA.MODID);
    }
}
