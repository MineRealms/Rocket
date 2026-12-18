package cn.minerealms.ImmersiveAstra.rocket;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.elevator.HeavyElevatorConstruction;
import cn.minerealms.ImmersiveAstra.freight.LoopFacility;
import cn.minerealms.ImmersiveAstra.launch.FoundationLayout;
import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexMachine;
import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexRegistration;
import cn.minerealms.ImmersiveAstra.station.StationData;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.registries.ForgeRegistries;

/** Operates the same launch controller actions and GT inventories available to a survival player. */
public final class S50CommissioningPad {
    private static final BlockPos ORIGIN = new BlockPos(256, 76, 256);
    private static final int TIER = GTValues.LuV;
    private static final int BATCH = 32;
    private final ServerLevel level;
    private final LaunchComplexMachine site;
    private RocketEntity craft;
    private int recovered;
    private boolean requested;

    public S50CommissioningPad(ServerLevel level, ServerPlayer owner) {
        this.level = level;
        for (int z = 15; z <= 19; z++) for (int x = 16; x <= 19; x++) level.setChunkForced(x, z, true);
        for (var cell : FoundationLayout.requiredCells()) {
            var block = switch (cell.symbol()) {
                case 'S' -> LaunchComplexRegistration.LAUNCH_COMPLEX.getBlock();
                case 'H' -> switch (cell.x()) {
                    case 48 -> GTMachines.ITEM_IMPORT_BUS[TIER].getBlock();
                    case 49 -> GTMachines.ITEM_EXPORT_BUS[TIER].getBlock();
                    case 50, 51 -> GTMachines.FLUID_IMPORT_HATCH[TIER].getBlock();
                    case 52 -> GTMachines.FLUID_EXPORT_HATCH[TIER].getBlock();
                    case 53 -> GTMachines.ENERGY_INPUT_HATCH[TIER].getBlock();
                    default -> GTBlocks.CASING_STEEL_SOLID.get();
                };
                default -> GTBlocks.CASING_STEEL_SOLID.get();
            };
            level.setBlock(ORIGIN.offset(cell.x(), cell.y(), cell.z()), block.defaultBlockState(), 2);
        }
        var controller = service(FoundationLayout.CONTROLLER_X);
        site = (LaunchComplexMachine) MetaMachine.getMachine(level, controller);
        LoopFacility.facing(site, Direction.NORTH);
        LoopFacility.claim(level, controller, owner);
        LoopFacility.form(site);
        check(site.foundationReady(), "S50 native GT launch foundation formed");
    }

    public boolean tick(StationData.Station route, ServerLevel orbit) {
        if (!site.commissioned()) return false;
        if (craft == null) {
            var bus = (ItemBusPartMachine) MetaMachine.getMachine(level, service(48));
            check(bus.getInventory().insertItemInternal(0, new ItemStack(IA.LAUNCH_VEHICLE_KIT.get()), false).isEmpty(),
                    "stocked one S50 kit");
            check(bus.getInventory().insertItemInternal(1, new ItemStack(HeavyElevatorConstruction.casingItem(), BATCH), false).isEmpty(),
                    "stocked physical construction casings");
            check(!site.workflowGroundCommand("assemble", java.util.UUID.randomUUID()).accepted(),
                    "another operator cannot assemble at the registered site");
            check(site.workflowGroundCommand("assemble", route.owner).accepted(), "workflow assembled the S50");
            craft = site.rocket();
            check(craft != null && bus.getInventory().getStackInSlot(0).isEmpty(), "controller assembled S50 and consumed the kit");
            fill(50, "gtceu:rocket_fuel", RocketEntity.GROUND_FUEL);
            fill(51, "gtceu:liquid_oxygen", RocketEntity.GROUND_OXIDIZER);
            check(site.workflowGroundCommand("fuel", route.owner).accepted(), "workflow started physical loading");
        } else if (!requested) {
            if (!craft.groundLoaded()) {
                var energy = (EnergyHatchPartMachine) MetaMachine.getMachine(level, service(53));
                energy.energyContainer.addEnergy(65_536);
                return false;
            }
            check(site.requestElevatorCargo(route.owner, route.id), "controller accepted and launched S50 construction freight");
            requested = true;
            LogUtils.getLogger().info("ASTRA_COMMISSIONING requested S50 flight {} after actual GT loading", recovered + 1);
        } else if (requested && craft.phase() != MissionPhase.PAD && craft.phase() != MissionPhase.COUNTDOWN) {
            for (int i = 0; i < 15 && !craft.isRemoved() && craft.phase() != MissionPhase.LANDED; i++) craft.tick();
            // Dimension transfer replaces the entity instance but preserves the launch site's UUID.
            if (craft.isRemoved()) craft = site.rocket();
            check(craft != null && !craft.isRemoved(), "S50 remained available through recovery");
            if (craft.phase() == MissionPhase.LANDED) {
                check(HeavyElevatorConstruction.signed(orbit, route.id, route.owner, craft.getUUID()),
                        "orbital terminal issued a receipt for the actual S50");
                check(site.workflowGroundCommand("recover", route.owner).accepted(), "workflow recovered the physical vehicle");
                check(site.rocket() == null, "ground controller recovered the returned S50");
                craft = null;
                requested = false;
                recovered++;
                check(HeavyElevatorConstruction.delivered(level, route) == recovered * BATCH, "exact cumulative casing count");
                LogUtils.getLogger().info("ASTRA_COMMISSIONING recovered S50 flight {} after {} delivered casings",
                        recovered, recovered * BATCH);
            }
        }
        return recovered * BATCH == HeavyElevatorConstruction.PRICE;
    }

    private void fill(int x, String id, int amount) {
        var hatch = (FluidHatchPartMachine) MetaMachine.getMachine(level, service(x));
        var fluid = ForgeRegistries.FLUIDS.getValue(ResourceLocation.parse(id));
        check(hatch.tank.fillInternal(new FluidStack(fluid, amount), FluidAction.EXECUTE) == amount, "filled S50 propellant " + id);
    }

    private static BlockPos service(int x) {
        return ORIGIN.offset(x, FoundationLayout.CONTROLLER_Y, FoundationLayout.CONTROLLER_Z);
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new IllegalStateException(reason);
    }
}
