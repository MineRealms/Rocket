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
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import com.gregtechceu.gtceu.data.recipe.VanillaRecipeHelper;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;

import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.pattern.Predicates.*;

public final class ElevatorTerminals {
    private static MultiblockMachineDefinition ground;
    private static MultiblockMachineDefinition orbit;

    private ElevatorTerminals() {}

    public static void init(IEventBus bus) {
        bus.addGenericListener(MachineDefinition.class, ElevatorTerminals::register);
        MinecraftForge.EVENT_BUS.addListener(ElevatorTerminals::checkGroundAnchors);
    }

    private static void register(GTCEuAPI.RegisterEvent<ResourceLocation, MachineDefinition> event) {
        ground = terminal("space_elevator_ground_terminal", "Space Elevator Ground Terminal", ElevatorTerminalLayout.GROUND);
        orbit = terminal("space_elevator_orbit_terminal", "Space Elevator Orbital Terminal", ElevatorTerminalLayout.ORBIT);
    }

    private static void checkGroundAnchors(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % 20 != 0) return;
        var stations = StationData.get(event.getServer());
        var level = event.getServer().overworld();
        Block expected = ground.getBlock();
        for (var station : stations.all()) {
            var anchor = station.elevatorGround();
            if (anchor != null && level.hasChunkAt(anchor) && !level.getBlockState(anchor).is(expected)) {
                stations.retireElevator(station);
            }
        }
    }

    private static MultiblockMachineDefinition terminal(String id, String name, ElevatorTerminalLayout layout) {
        return LaunchComplexRegistration.REGISTRATE.multiblock(id, holder -> new ElevatorTerminalMachine(holder, layout))
                .langValue(name)
                .rotationState(RotationState.NON_Y_AXIS).allowFlip(false).allowExtendedFacing(false)
                .tier(GTValues.UV)
                .pattern(definition -> {
                    var pattern = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
                    for (int z = 0; z < layout.depth; z++) pattern.aisle(layout.slice(z));
                    var steel = GTBlocks.CASING_STEEL_SOLID.get();
                    var stainless = GTBlocks.CASING_STAINLESS_CLEAN.get();
                    return pattern.where('S', controller(blocks(definition.getBlock())))
                            .where('C', blocks(steel, stainless))
                            .where('P', blocks(stainless).or(abilities(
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
    }

    private static void recipe(Consumer<FinishedRecipe> provider, String id, MachineDefinition machine,
                               net.minecraft.world.item.ItemStack mechanism) {
        VanillaRecipeHelper.addShapedRecipe(provider, ResourceLocation.fromNamespaceAndPath("immersiveastra", id),
                machine.asStack(), "CVC", "PHP", "CVC",
                'C', GTBlocks.CASING_STAINLESS_CLEAN.asStack(), 'V', CustomTags.UV_CIRCUITS,
                'P', mechanism, 'H', GTMachines.HULL[GTValues.UV].asStack());
    }
}
