package cn.minerealms.ImmersiveAstra.station;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import com.gregtechceu.gtceu.data.tag.CustomTags;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import cn.minerealms.ImmersiveAstra.AstraGTAddon;

public final class StationCustodyParts {
    private enum Part {
        ITEM_INPUT(IO.IN, false, GTMachines.ITEM_IMPORT_BUS, "Protected Item Import Bus"),
        ITEM_OUTPUT(IO.OUT, false, GTMachines.ITEM_EXPORT_BUS, "Protected Item Export Bus"),
        FLUID_INPUT(IO.IN, true, GTMachines.FLUID_IMPORT_HATCH, "Protected Fluid Import Hatch");

        final IO io;
        final boolean fluid;
        final MachineDefinition[] regular;
        final String name;
        final Map<Integer, MachineDefinition> machines = new LinkedHashMap<>();

        Part(IO io, boolean fluid, MachineDefinition[] regular, String name) {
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
                var model = ResourceLocation.fromNamespaceAndPath("immersiveastra",
                        "block/station_custody_" + part.name().toLowerCase(Locale.ROOT));
                var machine = AstraGTAddon.REGISTRATE.machine(id,
                                holder -> new StationCustodyHatch(holder, tier, part.fluid, part.io))
                        .tier(tier).langValue(GTValues.VN[tier] + " " + part.name).simpleModel(model).register();
                part.machines.put(tier, machine);
            }
        }
    }

    static Block[] alternatives(StationModule module, char port) {
        var blocks = new java.util.ArrayList<Block>();
        blocks.add(StationMachines.part(module, port));
        if (module.isProcessor()) {
            Part part = switch(port) {
                case 'I' -> Part.ITEM_INPUT;
                case 'O' -> Part.ITEM_OUTPUT;
                case 'L' -> module == StationModule.MATERIALS ? Part.FLUID_INPUT : null;
                default -> null;
            };
            if (part != null) part.machines.forEach((tier, machine) -> {
                if (tier >= module.tier) blocks.add(machine.getBlock());
            });
        }
        return blocks.toArray(Block[]::new);
    }

    static boolean accepts(StationModule module, char port, Block block) {
        return module != null && "IOL".indexOf(port) >= 0
                && java.util.Arrays.asList(alternatives(module,port)).contains(block);
    }

    public static void recipes(RecipeOutput provider) {
        for (var part : Part.values()) {
            part.machines.forEach((tier, machine) -> {
                var circuit = switch (tier) {
                    case GTValues.IV -> CustomTags.IV_CIRCUITS;
                    case GTValues.LuV -> CustomTags.LuV_CIRCUITS;
                    default -> CustomTags.ZPM_CIRCUITS;
                };
                var recipe = tier == GTValues.LuV
                        ? StationEngineering.line(machine.getId().getPath(), tier, 300).scannerResearch(part.regular[tier].asStack())
                        : GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(machine.getId()).duration(300).EUt(GTValues.VA[tier]);
                recipe
                        .inputItems(part.regular[tier].asStack()).inputItems(circuit, 1)
                        .inputItems(cn.minerealms.ImmersiveAstra.freight.FreightBlocks.PROCESSOR.get().asItem())
                        .outputItems(machine.asStack()).save(provider);
            });
        }
    }
}
