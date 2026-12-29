package cn.minerealms.ImmersiveAstra.elevator;

import cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes;
import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexRegistration;
import cn.minerealms.ImmersiveAstra.station.StationData;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.config.ConfigHolder;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.pattern.Predicates.*;

public final class ElevatorTerminals {
    private static final PartAbility[] PORTS = {PartAbility.IMPORT_ITEMS, PartAbility.EXPORT_ITEMS,
            PartAbility.IMPORT_FLUIDS, PartAbility.EXPORT_FLUIDS, PartAbility.INPUT_ENERGY, PartAbility.OUTPUT_ENERGY};
    private static MultiblockMachineDefinition ground;
    private static MultiblockMachineDefinition orbit;
    private static MultiblockMachineDefinition heavyGround;
    private static MultiblockMachineDefinition heavyOrbit;

    private ElevatorTerminals() {}

    public static void init(IEventBus bus) {
        bus.addGenericListener(MachineDefinition.class, ElevatorTerminals::register);
        MinecraftForge.EVENT_BUS.addListener(ElevatorTerminals::checkGroundAnchors);
    }

    private static void register(GTCEuAPI.RegisterEvent<ResourceLocation, MachineDefinition> event) {
        ground = terminal("space_elevator_ground_terminal", "Space Elevator Ground Terminal", ElevatorTerminalLayout.GROUND);
        orbit = terminal("space_elevator_orbit_terminal", "Space Elevator Orbital Terminal", ElevatorTerminalLayout.ORBIT);
        // Keep placed terminals resolvable when the GT tier configuration changes.
        heavyGround = terminal("heavy_space_elevator_ground_terminal", "Heavy Space Elevator Ground Terminal", ElevatorTerminalLayout.HEAVY_GROUND);
        heavyOrbit = terminal("heavy_space_elevator_orbit_terminal", "Heavy Space Elevator Orbital Terminal", ElevatorTerminalLayout.HEAVY_ORBIT);
    }

    private static void checkGroundAnchors(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % 20 != 0) return;
        var stations = StationData.get(event.getServer());
        var level = event.getServer().overworld();
        for (var station : stations.all()) {
            var anchor = station.elevatorGround();
            var expected = station.isHeavyElevator() ? heavyGround : ground;
            if (expected != null && anchor != null && level.hasChunkAt(anchor)
                    && !level.getBlockState(anchor).is(expected.getBlock())) {
                if (station.status == StationData.Status.READY) {
                    station.status = StationData.Status.DAMAGED;
                    station.revision++;
                    stations.setDirty();
                }
            } else if (anchor != null && level.hasChunkAt(anchor) && station.status == StationData.Status.DAMAGED
                    && com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level, anchor)
                    instanceof ElevatorTerminalMachine terminal && terminal.isFormed()
                    && terminal.layout().heavy == station.isHeavyElevator()) {
                station.status = StationData.Status.READY;
                station.revision++;
                stations.setDirty();
            }
        }
    }

    private static MultiblockMachineDefinition terminal(String id, String name, ElevatorTerminalLayout layout) {
        return LaunchComplexRegistration.REGISTRATE.multiblock(id, holder -> new ElevatorTerminalMachine(holder, layout))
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
                    if (layout == ElevatorTerminalLayout.ORBIT) {
                        var frame = cn.minerealms.ImmersiveAstra.station.airlock.AirlockBlocks.FRAME.get();
                        var airlock = cn.minerealms.ImmersiveAstra.station.airlock.AirlockBlocks.CONTROLLER.get();
                        casing = casing.or(blocks(frame, airlock));
                        ports = ports.or(blocks(frame, airlock));
                    }
                    return pattern.where('S', controller(blocks(definition.getBlock())))
                            .where('C', casing)
                            .where('R', blocks(interfaceBlock))
                            .where('P', ports.or(abilities(PORTS)))
                            .where(' ', any()).build();
                })
                .workableCasingModel(ResourceLocation.parse("gtceu:block/casings/solid/machine_casing_solid_steel"),
                        ResourceLocation.parse("gtceu:block/multiblock/assembly_line"))
                .register();
    }

    public static void addRecipes(Consumer<FinishedRecipe> provider) {
        recipe(provider, "space_elevator_ground_terminal", ground, GTItems.ELECTRIC_MOTOR_UV.asStack());
        recipe(provider, "space_elevator_orbit_terminal", orbit, GTItems.FIELD_GENERATOR_UV.asStack());
        if (heavyGround != null && heavyRecipesEnabled()) {
            heavyRecipe(provider, "heavy_space_elevator_ground_terminal", heavyGround, GTItems.ELECTRIC_MOTOR_UV.asStack());
            heavyRecipe(provider, "heavy_space_elevator_orbit_terminal", heavyOrbit, GTItems.FIELD_GENERATOR_UV.asStack());
        }
    }

    public static boolean heavyRecipesEnabled() {
        return ConfigHolder.INSTANCE.machines.highTierContent
                && ForgeRegistries.ITEMS.containsKey(ResourceLocation.parse("gtceu:uhv_machine_hull"))
                && GTMachines.HULL[GTValues.UHV] != null;
    }

    static boolean acceptsExistingPort(ElevatorTerminalLayout layout, Block block) {
        if (block == (layout.heavy ? heavyFrame() : GTBlocks.CASING_STAINLESS_CLEAN.get())) return true;
        for (var ability : PORTS) if (ability.isApplicable(block)) return true;
        return layout == ElevatorTerminalLayout.ORBIT
                && (block == cn.minerealms.ImmersiveAstra.station.airlock.AirlockBlocks.FRAME.get()
                || block == cn.minerealms.ImmersiveAstra.station.airlock.AirlockBlocks.CONTROLLER.get());
    }

    static Block orbitalControllerBlock(boolean heavy) {
        var definition = heavy ? heavyOrbit : orbit;
        return definition == null ? Blocks.AIR : definition.getBlock();
    }

    static boolean groundPresent(StationData.Station route, net.minecraft.server.MinecraftServer server) {
        var anchor = route.elevatorGround();
        var definition = route.isHeavyElevator() ? heavyGround : ground;
        var level = server.overworld();
        return anchor != null && definition != null
                && (!level.hasChunkAt(anchor) || level.getBlockState(anchor).is(definition.getBlock()));
    }

    public static Block heavyShell() {
        return addonBlock("gtca", "space_elevator_support_structure", GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get());
    }

    public static Block heavyFrame() {
        return addonBlock("gtnn", "component_assline_casing_uhv", GTBlocks.CASING_HSSE_STURDY.get());
    }

    private static Block addonBlock(String mod, String name, Block fallback) {
        var id = ResourceLocation.fromNamespaceAndPath(mod, name);
        var block = ForgeRegistries.BLOCKS.getValue(id);
        return block == null || block == Blocks.AIR ? fallback : block;
    }

    private static void heavyRecipe(Consumer<FinishedRecipe> provider, String id, MultiblockMachineDefinition machine,
                                    ItemStack mechanism) {
        GTRecipeTypes.ASSEMBLY_LINE_RECIPES.recipeBuilder(recipeId(id))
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

    private static void recipe(Consumer<FinishedRecipe> provider, String id, MachineDefinition machine,
                               ItemStack mechanism) {
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(recipeId(id))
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
