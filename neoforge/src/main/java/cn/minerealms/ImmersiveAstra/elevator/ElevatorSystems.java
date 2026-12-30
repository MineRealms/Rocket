package cn.minerealms.ImmersiveAstra.elevator;

import cn.minerealms.ImmersiveAstra.mining.SpaceMining;
import cn.minerealms.ImmersiveAstra.Astra;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.registries.DeferredItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.RegisterEvent;

public final class ElevatorSystems {
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, "immersiveastra");
    public static final DeferredHolder<EntityType<?>, EntityType<cn.minerealms.ImmersiveAstra.freight.OrbitalFerry>> ORBITAL_FERRY =
            TYPES.register("orbital_ferry", () -> EntityType.Builder.<cn.minerealms.ImmersiveAstra.freight.OrbitalFerry>of(
                    cn.minerealms.ImmersiveAstra.freight.OrbitalFerry::new, MobCategory.MISC).sized(3.8f, 2f)
                    .clientTrackingRange(12).updateInterval(1).noSummon().noSave().fireImmune().build("immersiveastra:orbital_ferry"));
    public static final DeferredHolder<EntityType<?>, EntityType<ElevatorCabinEntity>> CABIN =
            TYPES.register("elevator_cabin", () -> EntityType.Builder.of(ElevatorCabinEntity::new, MobCategory.MISC)
                    .sized(2, 4).noSave().noSummon().fireImmune().clientTrackingRange(14).updateInterval(1)
                    .build("immersiveastra:elevator_cabin"));

    static final DeferredBlock<Block> SERVICE_LADDER = Astra.BLOCKS.register("elevator_service_ladder",
            ElevatorServiceLadder::new);
    static final DeferredBlock<Block> PANEL = Astra.BLOCKS.registerSimpleBlock("elevator_cabin_panel",
            BlockBehaviour.Properties.of().strength(4, 12).lightLevel(state -> 8));
    static final DeferredItem<BlockItem> PANEL_ITEM = Astra.ITEMS.registerSimpleBlockItem(PANEL);

    static final java.util.Map<MultiblockControllerMachine, Boolean> CLIENT_MACHINES =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    public static void track(MultiblockControllerMachine machine) {
        if (machine.getLevel() != null && machine.getLevel().isClientSide) CLIENT_MACHINES.put(machine, true);
    }

    private ElevatorSystems() {}

    public static void init(IEventBus bus) {
        var warpBlocks = net.neoforged.neoforge.registries.DeferredRegister.create(net.minecraft.core.registries.Registries.BLOCK,"immersiveastra");
        var warpItems = net.neoforged.neoforge.registries.DeferredRegister.create(net.minecraft.core.registries.Registries.ITEM,"immersiveastra");
        WarpParts.register(warpBlocks::register,warpItems::register);
        warpBlocks.register(bus);
        warpItems.register(bus);
        TYPES.register(bus);
        bus.addListener(ElevatorSystems::register);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(ElevatorRoutes::interact);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(ElevatorRoutes::commands);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(ElevatorRelay::interact);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(ElevatorRoutes::tick);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(ElevatorRoutes::login);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(ElevatorRoutes::logout);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(ElevatorRoutes::mount);
    }

    private static boolean registered;
    private static void register(RegisterEvent event) {
        if (registered) return;
        registered = true;
        SpaceMining.registerMachines();
        cn.minerealms.ImmersiveAstra.environment.industry.TreatmentMachines.registerMachines();
        cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyards.registerMachines();
        cn.minerealms.ImmersiveAstra.docking.gt.DockMachines.registerMachines();
        ElevatorTerminals.registerMachines();
        HeavyElevatorModules.registerMachines();
    }

    public static void addRecipes(RecipeOutput out) {
        SpaceMining.addRecipes(out);
        cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyards.addRecipes(out);
        ElevatorTerminals.addRecipes(out);
        HeavyElevatorModules.addRecipes(out);
    }

    public static boolean supplyLight(ServerLevel level, BlockPos pos, int eu) {
        if (eu <= 0) return false;
        boolean ground = level.dimension() == net.minecraft.world.level.Level.OVERWORLD;
        if (!ground && !cn.minerealms.ImmersiveAstra.space.SpaceRuntime.inSpace(level)) return false;
        for (var route : ElevatorRoutes.get(level).routes) {
            if (route.ground() == null) continue;
            var controller = ground ? route.ground() : route.orbit();
            if (!controller.closerThan(pos, route.heavy() ? 320 : 48)) continue;
            var terminal = ElevatorRoutes.terminal(level, controller, ground, route.heavy(), false);
            if (terminal == null || !ElevatorRelay.wall(terminal, pos)) continue;
            for (var part : terminal.getParts()) {
                if (part instanceof com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine hatch
                        && hatch.isWorkingEnabled() && hatch.energyContainer.getInputVoltage() > 0
                        && hatch.energyContainer.getEnergyStored() >= eu) {
                    long removed = hatch.energyContainer.removeEnergy(eu);
                    if (removed == eu) return true;
                    if (removed > 0) hatch.energyContainer.addEnergy(removed);
                }
            }
        }
        return false;
    }

    static boolean connected(ServerLevel level, BlockPos pos, boolean heavy) {
        return ElevatorRoutes.connected(level, pos, heavy);
    }
}
