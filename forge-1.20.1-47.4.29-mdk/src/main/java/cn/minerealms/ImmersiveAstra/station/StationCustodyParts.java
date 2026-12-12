package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes;
import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexRegistration;
import cn.minerealms.ImmersiveAstra.launch.gt.ServiceHatches.Role;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

public final class StationCustodyParts {
    private enum Part {
        ITEM_INPUT(Role.INPUT, IO.IN, false, GTMachines.ITEM_IMPORT_BUS, "Protected Item Import Bus"),
        ITEM_OUTPUT(Role.OUTPUT, IO.OUT, false, GTMachines.ITEM_EXPORT_BUS, "Protected Item Export Bus"),
        FLUID_INPUT(Role.FLUID_IN, IO.IN, true, GTMachines.FLUID_IMPORT_HATCH, "Protected Fluid Import Hatch");

        final Role role;
        final IO io;
        final boolean fluid;
        final MachineDefinition[] regular;
        final String name;
        final Map<Integer, MachineDefinition> machines = new LinkedHashMap<>();

        Part(Role role, IO io, boolean fluid, MachineDefinition[] regular, String name) {
            this.role = role;
            this.io = io;
            this.fluid = fluid;
            this.regular = regular;
            this.name = name;
        }
    }

    private StationCustodyParts() {}

    static void register() {
        for (var part : Part.values()) {
            for (int tier : part.fluid ? new int[]{GTValues.LuV} : new int[]{GTValues.IV, GTValues.LuV, GTValues.ZPM}) {
                String id = GTValues.VN[tier].toLowerCase(Locale.ROOT) + "_station_custody_"
                        + part.name().toLowerCase(Locale.ROOT);
                var model = ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID,
                        "block/station_custody_" + part.name().toLowerCase(Locale.ROOT));
                var machine = LaunchComplexRegistration.REGISTRATE.machine(id,
                                holder -> new StationCustodyHatch(holder, tier, part.fluid, part.io))
                        .tier(tier).langValue(GTValues.VN[tier] + " " + part.name).simpleModel(model).register();
                part.machines.put(tier, machine);
            }
        }
    }

    static Map<Role, List<Block>> alternatives(StationModule module) {
        var result = new EnumMap<Role, List<Block>>(Role.class);
        if (!module.isProcessor()) return result;
        for (var part : Part.values()) {
            if (part.fluid && module != StationModule.MATERIALS) continue;
            var blocks = part.machines.entrySet().stream().filter(entry -> entry.getKey() >= module.tier)
                    .map(entry -> entry.getValue().getBlock()).toList();
            result.put(part.role, blocks);
        }
        return result;
    }

    static boolean accepts(StationModule module, Block block) {
        return alternatives(module).values().stream().anyMatch(blocks -> blocks.contains(block));
    }

    public static void recipes(Consumer<FinishedRecipe> provider) {
        for (var part : Part.values()) {
            part.machines.forEach((tier, machine) -> {
                var circuit = switch (tier) {
                    case GTValues.IV -> CustomTags.IV_CIRCUITS;
                    case GTValues.LuV -> CustomTags.LuV_CIRCUITS;
                    default -> CustomTags.ZPM_CIRCUITS;
                };
                var recipe = tier == GTValues.LuV
                        ? AstraIndustryRecipes.luvLine(machine.getId(), part.regular[tier].asStack(), 300)
                        : GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(machine.getId()).duration(300).EUt(GTValues.VA[tier]);
                recipe
                        .inputItems(part.regular[tier].asStack()).inputItems(circuit, 1)
                        .inputItems(cn.minerealms.ImmersiveAstra.freight.FreightBlocks.PROCESSOR.get().asItem())
                        .outputItems(machine.asStack()).save(provider);
            });
        }
    }
}
