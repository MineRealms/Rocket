package cn.minerealms.ImmersiveAstra.elevator;

import cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes;
import cn.minerealms.ImmersiveAstra.AstraGTAddon;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.RotationState;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.multiblock.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.util.RelativeDirection;
import com.gregtechceu.gtceu.data.block.GTBlocks;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import com.gregtechceu.gtceu.data.tag.CustomTags;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import com.gregtechceu.gtceu.common.recipe.builder.GTRecipeBuilder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;


import static com.gregtechceu.gtceu.api.multiblock.Predicates.*;

public final class ElevatorTerminals {
    private static MultiblockMachineDefinition ground;
    private static MultiblockMachineDefinition orbit;
    private static MultiblockMachineDefinition heavyGround;
    private static MultiblockMachineDefinition heavyOrbit;

    private ElevatorTerminals() {}

    static void registerMachines() {
        ground = terminal("space_elevator_ground_terminal", "Space Elevator Ground Terminal", ElevatorTerminalLayout.GROUND);
        orbit = terminal("space_elevator_orbit_terminal", "Space Elevator Orbital Terminal", ElevatorTerminalLayout.ORBIT);
        heavyGround = terminal("heavy_space_elevator_ground_terminal", "Heavy Space Elevator Ground Terminal", ElevatorTerminalLayout.HEAVY_GROUND);
        heavyOrbit = terminal("heavy_space_elevator_orbit_terminal", "Heavy Space Elevator Orbital Terminal", ElevatorTerminalLayout.HEAVY_ORBIT);
    }

    private static MultiblockMachineDefinition terminal(String id, String name, ElevatorTerminalLayout layout) {
        return AstraGTAddon.REGISTRATE.multiblock(id, holder -> new ElevatorTerminalMachine(holder, layout))
                .langValue(name)
                .rotationState(RotationState.NON_Y_AXIS).allowFlip(false).allowExtendedFacing(false)
                .tier(layout.heavy ? GTValues.UHV : GTValues.UV)
                .pattern(definition -> {
                    var pattern = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
                    for (int z = 0; z < layout.depth; z++) pattern.aisle(layout.slice(z));
                    var steel = GTBlocks.CASING_STEEL_SOLID.get();
                    var stainless = GTBlocks.CASING_STAINLESS_CLEAN.get();
                    var base = layout.heavy ? heavyShell() : steel;
                    var interfaceBlock = layout.heavy ? heavyFrame() : stainless;
                    var casing = layout.heavy ? blocks(base) : blocks(steel, stainless);
                    var ports = blocks(interfaceBlock);
                    return pattern.where('S', controller(blocks(definition.get())))
                            .where('C', casing)
                            .where('R', blocks(interfaceBlock))
                            .where('P', ports.or(abilities(
                                    PartAbility.IMPORT_ITEMS, PartAbility.EXPORT_ITEMS,
                                    PartAbility.IMPORT_FLUIDS, PartAbility.EXPORT_FLUIDS,
                                    PartAbility.INPUT_ENERGY, PartAbility.OUTPUT_ENERGY)))
                            .where(' ', any()).build();
                })
                .simpleModel(ResourceLocation.parse("immersiveastra:block/machine/base/" + id)).register();
    }

    public static void addRecipes(RecipeOutput provider) {
        GTRecipeBuilder.of(recipeId("elevator_cabin_panel"), GTRecipeTypes.ASSEMBLY_LINE_RECIPES)
                .inputItems(GTBlocks.CASING_STAINLESS_CLEAN.asStack(4))
                .inputItems(GTItems.SENSOR_UV.asStack())
                .inputItems(CustomTags.UV_CIRCUITS, 2)
                .inputItems(AstraIndustryRecipes.GUIDANCE_CARRIAGE.get())
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(576))
                .outputItems(ElevatorSystems.PANEL_ITEM.get(), 8).EUt(GTValues.VA[GTValues.UV]).duration(1200).save(provider);
        recipe(provider, "space_elevator_ground_terminal", ground, GTItems.ELECTRIC_MOTOR_UV.asStack());
        recipe(provider, "space_elevator_orbit_terminal", orbit, GTItems.FIELD_GENERATOR_UV.asStack());
        if (heavyGround != null && heavyRecipesEnabled()) {
            heavyRecipe(provider, "heavy_space_elevator_ground_terminal", heavyGround, GTItems.ELECTRIC_MOTOR_UV.asStack());
            heavyRecipe(provider, "heavy_space_elevator_orbit_terminal", heavyOrbit, GTItems.FIELD_GENERATOR_UV.asStack());
        }
    }

    public static boolean heavyRecipesEnabled() {
        return BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse("gtceu:uhv_machine_hull"))
                && GTMachines.HULL[GTValues.UHV] != null;
    }

    static Block orbitPart(char symbol, int x, int y, int z) {
        if (symbol == 'S') return heavyOrbit.getBlock();
        if (symbol == 'C') return heavyShell();
        if (symbol == 'P' && z == 0 && x == 1) {
            var buses = y == 2 ? GTMachines.ITEM_IMPORT_BUS : GTMachines.ITEM_EXPORT_BUS;
            var bus = buses[GTValues.UHV] != null ? buses[GTValues.UHV] : buses[GTValues.UV];
            return bus.getBlock();
        }
        return heavyFrame();
    }

    static boolean existingPort(Block block) {
        if (block == heavyFrame()) return true;
        for (var ability : new PartAbility[]{PartAbility.IMPORT_ITEMS, PartAbility.EXPORT_ITEMS,
                PartAbility.IMPORT_FLUIDS, PartAbility.EXPORT_FLUIDS, PartAbility.INPUT_ENERGY, PartAbility.OUTPUT_ENERGY})
            if (ability.isApplicable(block)) return true;
        return false;
    }

    public static Block heavyShell() {
        return addonBlock("gtca", "space_elevator_support_structure", GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get());
    }

    public static Block heavyFrame() {
        return addonBlock("gtnn", "component_assline_casing_uhv", GTBlocks.CASING_HSSE_STURDY.get());
    }

    private static Block addonBlock(String mod, String name, Block fallback) {
        var id = ResourceLocation.fromNamespaceAndPath(mod, name);
        var block = BuiltInRegistries.BLOCK.get(id);
        return block == null || block == Blocks.AIR ? fallback : block;
    }

    private static void heavyRecipe(RecipeOutput provider, String id, MultiblockMachineDefinition machine,
                                    ItemStack mechanism) {
        GTRecipeBuilder.of(recipeId(id), GTRecipeTypes.ASSEMBLY_LINE_RECIPES)
                .inputItems(GTMachines.HULL[GTValues.UHV].asStack(4))
                .inputItems(new ItemStack(heavyShell(), 16))
                .inputItems(new ItemStack(heavyFrame(), 8))
                .inputItems(mechanism.copyWithCount(16))
                .inputItems(CustomTags.UHV_CIRCUITS, 4)
                .inputItems(HeavyElevatorModules.railLaminate(16))
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(2304))
                .inputFluids(GTMaterials.Polybenzimidazole.getFluid(1152))
                .outputItems(machine.asStack()).EUt(GTValues.VA[GTValues.UHV]).duration(7200).save(provider);
    }

    private static void recipe(RecipeOutput provider, String id, MachineDefinition machine,
                               ItemStack mechanism) {
        GTRecipeBuilder.of(recipeId(id), GTRecipeTypes.ASSEMBLY_LINE_RECIPES)
                .inputItems(GTMachines.HULL[GTValues.UV].asStack())
                .inputItems(GTBlocks.CASING_STAINLESS_CLEAN.asStack(4))
                .inputItems(mechanism.copyWithCount(2))
                .inputItems(CustomTags.UV_CIRCUITS, 2)
                .inputItems(AstraIndustryRecipes.GUIDANCE_CARRIAGE.get(), 2)
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(576))
                .outputItems(machine.asStack()).EUt(GTValues.VA[GTValues.UV]).duration(2400).save(provider);
    }

    private static ResourceLocation recipeId(String name) {
        return ResourceLocation.fromNamespaceAndPath("immersiveastra", "elevator/" + name);
    }
}
