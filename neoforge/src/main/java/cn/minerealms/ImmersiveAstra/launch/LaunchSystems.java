package cn.minerealms.ImmersiveAstra.launch;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.AstraGTAddon;
import cn.minerealms.ImmersiveAstra.ground.GroundSystems;
import cn.minerealms.ImmersiveAstra.hv.*;
import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.RotationState;
import com.gregtechceu.gtceu.api.multiblock.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.util.RelativeDirection;
import com.gregtechceu.gtceu.data.block.GTBlocks;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import static com.gregtechceu.gtceu.api.multiblock.Predicates.*;

public final class LaunchSystems {
    static final DeferredItem<Item> HEAVY = Astra.ITEMS.registerSimpleItem("launch_vehicle_kit", new Item.Properties().stacksTo(1));
    private static MultiblockMachineDefinition complex, stand, analysis;
    private static final DeferredItem<Item> SAMPLE = Astra.ITEMS.registerSimpleItem("hv_thermal_sample");
    private static final java.util.EnumMap<HvVehicle, MultiblockMachineDefinition> PADS = new java.util.EnumMap<>(HvVehicle.class);

    private LaunchSystems() {}

    public static MultiblockMachineDefinition controller() { return complex; }

    public static void init(IEventBus bus) {
        cn.minerealms.ImmersiveAstra.rocket.HeavySystems.init(bus);
        bus.addListener(LaunchSystems::onRegister);
        NeoForge.EVENT_BUS.addListener(LaunchSystems::interact);
        NeoForge.EVENT_BUS.addListener(LaunchCargo::interact);
    }

    private static void onRegister(net.neoforged.neoforge.registries.RegisterEvent event) {
        if (complex != null) return;
        stand = laboratory("hv_test_stand", "HV Propulsion Test Stand", true);
        analysis = laboratory("hv_telemetry_station", "HV Telemetry Station", false);
        complex = register("launch_complex", "LuV Launch Complex", null);
        for (var vehicle : HvVehicle.values()) {
            var id = "gt_" + vehicle.assetDirectory + "_launch_pad";
            PADS.put(vehicle, register(id, vehicle.display + " Fueling Pad", vehicle));
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, path);
    }

    private static MultiblockMachineDefinition register(String id, String name, HvVehicle vehicle) {
        int tier = vehicle == null ? GTValues.EV : vehicle == HvVehicle.H40 ? GTValues.IV : GTValues.HV;
        return AstraGTAddon.REGISTRATE.multiblock(id, holder -> new LaunchComplexMachine(holder, vehicle))
                .langValue(name).rotationState(RotationState.NON_Y_AXIS)
                .allowFlip(false).allowExtendedFacing(false).tier(vehicle == null ? GTValues.LuV : tier)
                .pattern(definition -> {
                    var shape = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
                    if (vehicle == null) {
                        for (int z = 0; z < FoundationLayout.DEPTH; z++) shape.aisle(FoundationLayout.aisle(z));
                        shape.where('D', blocks(GTMachines.FLUID_EXPORT_HATCH[tier].getBlock())).where(' ', any());
                    } else {
                        var layout = HvLayout.pad(vehicle);
                        for (int z = 0; z < layout.depth(); z++) shape.aisle(layout.aisle(z));
                        shape.where(' ', air());
                    }
                    return shape.where('S', com.gregtechceu.gtceu.api.multiblock.Predicates.controller(blocks(definition.getBlock())))
                            .where('C', blocks(tier == GTValues.IV ? GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get() : GTBlocks.CASING_STEEL_SOLID.get()))
                            .where('E', blocks(GTMachines.ENERGY_INPUT_HATCH[tier].getBlock()))
                            .where('I', blocks(GTMachines.ITEM_IMPORT_BUS[tier].getBlock()))
                            .where('F', blocks(GTMachines.FLUID_IMPORT_HATCH[tier].getBlock()))
                            .where('O', blocks(GTMachines.ITEM_EXPORT_BUS[tier].getBlock())).build();
                }).simpleModel(id("block/machine/base/" + id)).register();
    }

    private static MultiblockMachineDefinition laboratory(String id, String name, boolean test) {
        var layout = test ? HvLayout.testStand() : HvLayout.telemetry();
        return AstraGTAddon.REGISTRATE.multiblock(id, holder -> new ResearchMachine(holder, test))
                .langValue(name).rotationState(RotationState.NON_Y_AXIS)
                .allowFlip(false).allowExtendedFacing(false).tier(GTValues.HV)
                .pattern(definition -> {
                    var shape = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
                    for (int z = 0; z < layout.depth(); z++) shape.aisle(layout.aisle(z));
                    if (test) shape.where('F', blocks(GTMachines.FLUID_IMPORT_HATCH[GTValues.HV].getBlock()));
                    return shape.where('S', com.gregtechceu.gtceu.api.multiblock.Predicates.controller(blocks(definition.getBlock())))
                            .where('C', blocks(GTBlocks.CASING_STEEL_SOLID.get()))
                            .where('E', blocks(GTMachines.ENERGY_INPUT_HATCH[GTValues.HV].getBlock()))
                            .where('I', blocks(GTMachines.ITEM_IMPORT_BUS[GTValues.HV].getBlock()))
                            .where('O', blocks(GTMachines.ITEM_EXPORT_BUS[GTValues.HV].getBlock()))
                            .where(' ', air()).build();
                }).simpleModel(id("block/machine/base/" + id)).register();
    }

    public static void addRecipes(RecipeOutput out) {
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("launch/hv_test_stand"))
                .inputItems(com.gregtechceu.gtceu.api.tag.TagPrefix.plate, com.gregtechceu.gtceu.data.material.GTMaterials.Steel, 6)
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.get(), 2).inputItems(GTItems.INTEGRATED_CIRCUIT_HV.get(), 2)
                .outputItems(stand.asStack()).EUt(GTValues.VA[GTValues.HV]).duration(600).save(out);
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("launch/hv_telemetry_station"))
                .inputItems(GroundSystems.CONSOLE.get().asItem()).inputItems(GTItems.SENSOR_HV.get())
                .outputItems(analysis.asStack()).EUt(GTValues.VA[GTValues.HV]).duration(200).save(out);

        for (var vehicle : HvVehicle.values()) {
            GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("launch/fueling_" + vehicle.assetDirectory))
                    .inputItems(GroundSystems.controller(vehicle).asItem())
                    .inputItems(GroundSystems.CONSOLE.get().asItem()).inputItems(vehicle == HvVehicle.H40 ? GTItems.ELECTRIC_PUMP_IV.get() : GTItems.ELECTRIC_PUMP_HV.get(), vehicle == HvVehicle.H40 ? 4 : 2)
                    .outputItems(PADS.get(vehicle).asStack()).EUt(GTValues.VA[vehicle == HvVehicle.H40 ? GTValues.IV : GTValues.HV]).duration(vehicle == HvVehicle.H40 ? 480 : 320).save(out);
        }
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("industry/luv/s50_kit"))
                .inputItems(com.gregtechceu.gtceu.api.tag.TagPrefix.plate, GTMaterials.HSSE, 24)
                .inputItems(com.gregtechceu.gtceu.data.tag.CustomTags.LuV_CIRCUITS, 4)
                .inputItems(GTItems.ELECTRIC_PUMP_LuV.get(), 4)
                .inputItems(cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 16)
                .inputItems(cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes.ORBITAL_THERMAL_PANEL.get(), 8)
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(576))
                .outputItems(HEAVY.get()).EUt(GTValues.VA[GTValues.LuV]).duration(1800).save(out);
    }

    public static boolean isController(Level level, BlockPos pos) {
        if (!level.isLoaded(pos)) return false;
        var block = level.getBlockState(pos).getBlock();
        return complex != null && (block == complex.getBlock() || PADS.values().stream().anyMatch(d -> d.getBlock() == block));
    }

    private static void interact(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !event.getItemStack().isEmpty()
                || !isController(event.getLevel(), event.getPos())) return;
        if (!(MetaMachine.getMachine(event.getLevel(), event.getPos()) instanceof LaunchComplexMachine site)
                || !site.isFormed()) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        if (event.getEntity() instanceof ServerPlayer player) execute(player, event.getPos(), -1, MissionControl.OPEN);
    }

    public static boolean execute(ServerPlayer player, BlockPos pos, int entity, int mode) {
        return execute(player, pos, entity, mode, null);
    }

    public static boolean execute(ServerPlayer player, BlockPos pos, int entity, int mode, java.util.UUID route) {
        var level = player.serverLevel();
        if (level.dimension() != Level.OVERWORLD || !player.isAlive() || player.isSpectator() || !player.mayBuild()
                || player.distanceToSqr(pos.getCenter()) > 36 || !level.mayInteract(player, pos)
                || !isController(level, pos) || !(MetaMachine.getMachine(level, pos) instanceof LaunchComplexMachine machine)
                || !machine.isFormed()) return false;
        return machine.action(player, entity, mode, route);
    }

    public static boolean routeProof(FlightRocket ship, ItemStack proof) {
        var site = LaunchComplexMachine.site(ship);
        boolean delivered = site != null && site.export(proof, false);
        if (ship.vehicle() == HvVehicle.P01 && ship.landed() && ship.level() instanceof net.minecraft.server.level.ServerLevel world) {
            var sample = new ItemStack(SAMPLE.get());
            if (site == null || !site.export(sample, false)) {
                var owner = world.getServer().getPlayerList().getPlayer(ship.owner());
                if (owner == null || !owner.addItem(sample)) ship.spawnAtLocation(sample);
            }
        }
        return delivered;
    }
}
