package cn.minerealms.ImmersiveAstra.elevator;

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
import com.gregtechceu.gtceu.config.ConfigHolder;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import com.gregtechceu.gtceu.data.recipe.VanillaRecipeHelper;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.pattern.Predicates.*;

public final class ElevatorTerminals {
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
        if (ConfigHolder.INSTANCE.machines.highTierContent && ModList.get().isLoaded("gtca") && ModList.get().isLoaded("gtnn")) {
            heavyGround = terminal("heavy_space_elevator_ground_terminal", "Heavy Space Elevator Ground Terminal", ElevatorTerminalLayout.HEAVY_GROUND);
            heavyOrbit = terminal("heavy_space_elevator_orbit_terminal", "Heavy Space Elevator Orbital Terminal", ElevatorTerminalLayout.HEAVY_ORBIT);
        }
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
                stations.retireElevator(station);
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
                            .where('P', ports.or(abilities(
                                    PartAbility.IMPORT_ITEMS, PartAbility.EXPORT_ITEMS,
                                    PartAbility.IMPORT_FLUIDS, PartAbility.EXPORT_FLUIDS,
                                    PartAbility.INPUT_ENERGY, PartAbility.OUTPUT_ENERGY)))
                            .where(' ', any()).build();
                })
                .workableCasingModel(ResourceLocation.parse("gtceu:block/casings/solid/machine_casing_solid_steel"),
                        ResourceLocation.parse("gtceu:block/multiblock/assembly_line"))
                .register();
    }

    public static void addRecipes(Consumer<FinishedRecipe> provider) {
        recipe(provider, "space_elevator_ground_terminal", ground, GTItems.ELECTRIC_MOTOR_UV.asStack());
        recipe(provider, "space_elevator_orbit_terminal", orbit, GTItems.FIELD_GENERATOR_UV.asStack());
        if (heavyGround != null && ConfigHolder.INSTANCE.machines.highTierContent && GTItems.ELECTRIC_MOTOR_UHV != null
                && GTItems.FIELD_GENERATOR_UHV != null && GTMachines.HULL[GTValues.UHV] != null) {
            heavyRecipe(provider, "heavy_space_elevator_ground_terminal", heavyGround, GTItems.ELECTRIC_MOTOR_UHV.asStack());
            heavyRecipe(provider, "heavy_space_elevator_orbit_terminal", heavyOrbit, GTItems.FIELD_GENERATOR_UHV.asStack());
        }
    }

    public static Block heavyShell() {
        return addonBlock("gtca", "space_elevator_support_structure");
    }

    public static Block heavyFrame() {
        return addonBlock("gtnn", "component_assline_casing_uhv");
    }

    private static Block addonBlock(String mod, String name) {
        var id = ResourceLocation.fromNamespaceAndPath(mod, name);
        var block = ForgeRegistries.BLOCKS.getValue(id);
        if (block == null || block == net.minecraft.world.level.block.Blocks.AIR) {
            throw new IllegalStateException("Missing heavy elevator construction block " + id);
        }
        return block;
    }

    private static void heavyRecipe(Consumer<FinishedRecipe> provider, String id, MultiblockMachineDefinition machine,
                                    net.minecraft.world.item.ItemStack mechanism) {
        VanillaRecipeHelper.addShapedRecipe(provider, ResourceLocation.fromNamespaceAndPath("immersiveastra", id),
                machine.asStack(), "CVC", "PHP", "RVR",
                'C', heavyShell(), 'R', heavyFrame(), 'V', CustomTags.UHV_CIRCUITS,
                'P', mechanism, 'H', GTMachines.HULL[GTValues.UHV].asStack());
    }

    private static void recipe(Consumer<FinishedRecipe> provider, String id, MachineDefinition machine,
                               net.minecraft.world.item.ItemStack mechanism) {
        VanillaRecipeHelper.addShapedRecipe(provider, ResourceLocation.fromNamespaceAndPath("immersiveastra", id),
                machine.asStack(), "CVC", "PHP", "CVC",
                'C', GTBlocks.CASING_STAINLESS_CLEAN.asStack(), 'V', CustomTags.UV_CIRCUITS,
                'P', mechanism, 'H', GTMachines.HULL[GTValues.UV].asStack());
    }
}
