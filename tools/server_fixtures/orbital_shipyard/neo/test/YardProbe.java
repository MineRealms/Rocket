package test;

import cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyardMachine;
import cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyardTier;
import cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyards;
import cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.IEnergyContainer;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.lang.reflect.Method;

import static com.gregtechceu.gtceu.api.material.ChemicalHelper.getBlock;
import static com.gregtechceu.gtceu.api.material.ChemicalHelper.get;
import static com.gregtechceu.gtceu.api.tag.TagPrefix.frameGt;
import static com.gregtechceu.gtceu.api.tag.TagPrefix.plate;
import static net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;

import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.tag.CustomTags;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import com.gregtechceu.gtceu.data.block.GTBlocks;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.gregtechceu.gtceu.data.material.GTMaterials;

public final class YardProbe {
    public static void run(MinecraftServer server) throws Exception {
        var level = server.getLevel(cn.minerealms.ImmersiveAstra.space.SpaceRuntime.host());
        var pilot = FakePlayerFactory.getMinecraft(level);
        for (var tier : OrbitalShipyardTier.values()) {
            var center = tier == OrbitalShipyardTier.ASSEMBLY_RACK ? stationYard(level, pilot)
                    : new BlockPos(96 + tier.ordinal() * 112, 96, 128);
            var facing = switch (tier) {
                case ASSEMBLY_RACK -> Direction.NORTH;
                case LAUNCH_PORT -> Direction.EAST;
                case DRY_DOCK -> Direction.SOUTH;
            };
            var machine = build(level, tier, center, facing);
            require(machine.checkPatternWithLock(), tier + " invalid structure " + machine.getMultiblockState().error);
            if (!machine.isFormed() || machine.getParts().isEmpty()) machine.onStructureFormed();
            require(machine.isFormed(), tier + " did not form");
            var parts = machine.getParts();
            require(parts.stream().filter(ItemBusPartMachine.class::isInstance).count() == 1, tier + " item input");
            require(parts.stream().filter(EnergyHatchPartMachine.class::isInstance).count() == 1, tier + " energy input");
            require(parts.stream().filter(FluidHatchPartMachine.class::isInstance).count() == 2, tier + " two fluid inputs");
            require(machine.getEnergyContainer().getEnergyCapacity() > 0, tier + " energy handler");
            BlockPos obstruction = machine.cell(0, 1, tier.length() - 2);
            level.setBlock(obstruction, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            require(!machine.checkPatternWithLock(), tier + " formed through blocked corridor");
            level.removeBlock(obstruction, false);
            require(machine.checkPatternWithLock(), tier + " could not recover after removing blocked corridor");
            if (!machine.isFormed()) machine.onStructureFormed();
            System.out.println("IA_60_YARD_FORMED " + tier + " " + facing + " parts=" + parts.size());
            if (tier == OrbitalShipyardTier.ASSEMBLY_RACK) cycle(level, pilot, machine);
        }
    }

    private static BlockPos stationYard(ServerLevel level, ServerPlayer pilot) throws Exception {
        var indexType = Class.forName("cn.minerealms.ImmersiveAstra.station.StationIndex");
        var get = indexType.getDeclaredMethod("get", ServerLevel.class);
        var allocate = indexType.getDeclaredMethod("allocate", ServerLevel.class);
        var claim = indexType.getDeclaredMethod("claim", java.util.UUID.class, BlockPos.class);
        get.setAccessible(true);
        allocate.setAccessible(true);
        claim.setAccessible(true);
        var index = get.invoke(null, level);
        var anchor = (BlockPos) allocate.invoke(index, level);
        require((boolean) claim.invoke(index, pilot.getUUID(), anchor), "Station allocation");
        var station = cn.minerealms.ImmersiveAstra.station.StationSystems.claimAt(level, anchor);
        var backbone = station.getClass().getDeclaredField("backbone");
        backbone.setAccessible(true);
        backbone.setBoolean(station, true);
        return anchor.offset(112, 0, 112);
    }

    private static void cycle(ServerLevel level, ServerPlayer pilot, OrbitalShipyardMachine machine) throws Exception {
        var interact = OrbitalShipyardMachine.class.getDeclaredMethod("interact", ServerPlayer.class);
        var operate = OrbitalShipyardMachine.class.getDeclaredMethod("operate");
        interact.setAccessible(true);
        operate.setAccessible(true);
        var inventory = ((ItemBusPartMachine) MetaMachine.getMachine(level, machine.cell(-2, 0, 0))).getInventory();
        var first = ((FluidHatchPartMachine) MetaMachine.getMachine(level, machine.cell(2, 0, 0))).tank;
        var second = ((FluidHatchPartMachine) MetaMachine.getMachine(level, machine.cell(3, 0, 0))).tank;
        var energy = machine.getEnergyContainer();
        int voltage = machine.yard().voltageTier();
        long draw = GTValues.VA[voltage];
        pilot.setPos(machine.getPos().getX() + .5, machine.getPos().getY(), machine.getPos().getZ() - 2);
        interact.invoke(machine, pilot);
        require(machine.hull() == OrbitalShipyardTier.Hull.PROBE, "Probe construction order");
        var clock = level.getServer().getWorldData().overworldData();
        long previousTime = clock.getGameTime();
        clock.setGameTime(previousTime - previousTime % 10);
        try {
            require(energy.addEnergy(draw) == draw, "EV hatch could not accept one tick of power");
            inventory.setStackInSlot(0, get(plate, GTMaterials.Titanium, 13));
            operate.invoke(machine);
            require(inventory.getStackInSlot(0).getCount() == 13 && machine.constructionProgress() == 0
                    && energy.getEnergyStored() == draw, "Partial supplies were charged. Plates="
                    + inventory.getStackInSlot(0).getCount() + ", energy=" + energy.getEnergyStored()
                    + ", progress=" + machine.constructionProgress());
            first.fillInternal(GTMaterials.SolderingAlloy.getFluid(145), EXECUTE);
            operate.invoke(machine);
            require(inventory.getStackInSlot(0).getCount() == 1 && first.getFluidInTank(0).getAmount() == 1
                    && energy.getEnergyStored() == 0 && machine.constructionProgress() > 0, "Frame inputs and EU");
            energy.removeEnergy(energy.getEnergyStored());
            double progress = machine.constructionProgress();
            operate.invoke(machine);
            require(machine.constructionProgress() == progress, "Construction advanced without EU");
            powerForTicks(machine, operate, energy, draw, 239);
            require(machine.constructionProgress() == 1.0 / 3 && inventory.getStackInSlot(0).getCount() == 1
                    && first.getFluidInTank(0).getAmount() == 1, "Frame did not resume once supplied");
            var circuit = level.registryAccess().registryOrThrow(Registries.ITEM).getTag(CustomTags.CIRCUITS_ARRAY[voltage])
                    .orElseThrow().iterator().next().value();
            inventory.setStackInSlot(0, new ItemStack(circuit, 2));
            inventory.setStackInSlot(1, new ItemStack(GTItems.SENSOR_EV.get()));
            inventory.setStackInSlot(2, get(plate, GTMaterials.Polybenzimidazole, 2));
            powerForTicks(machine, operate, energy, draw, 360);
            require(machine.constructionProgress() == 2.0 / 3 && inventory.getStackInSlot(0).isEmpty()
                    && inventory.getStackInSlot(1).isEmpty() && inventory.getStackInSlot(2).isEmpty(), "Systems inputs");
            first.drainInternal(first.getFluidInTank(0).copy(), EXECUTE);
            first.fillInternal(GTMaterials.Nitrogen.getFluid(1001), EXECUTE);
            second.fillInternal(GTMaterials.Oxygen.getFluid(501), EXECUTE);
            powerForTicks(machine, operate, energy, draw, 120);
            require(machine.constructionProgress() == 1 && first.getFluidInTank(0).getAmount() == 1
                    && second.getFluidInTank(0).getAmount() == 1, "Fuel and oxygen inputs");
            var exit = machine.cell(0, machine.yard().height() / 2, machine.yard().length() + 2);
            level.getChunkAt(exit);
            level.setBlockAndUpdate(exit, Blocks.STONE.defaultBlockState());
            interact.invoke(machine, pilot);
            require(!machine.isDeparting(), "Departure ignored blocked exit");
            level.removeBlock(exit, false);
            level.getChunkAt(machine.cell(0, 0, machine.yard().length() + 6));
            var previous = OrbitalVessels.at(level, machine.getPos()).size();
            interact.invoke(machine, pilot);
            require(machine.isDeparting(), "Clear departure failed to start");
            for (int i = 0; i < OrbitalShipyardTier.DEPARTURE_TICKS + 2; i++) operate.invoke(machine);
            var vessels = OrbitalVessels.at(level, machine.getPos());
            require(machine.hull() == null && vessels.size() == previous + 1
                    && vessels.stream().allMatch(v -> v.phase() == OrbitalVessels.Phase.IN_SERVICE), "Probe service registration");
        } finally {
            clock.setGameTime(previousTime);
        }
        System.out.println("IA_60_EV_CYCLE ordered, charged each stage, resumed after power loss, blocked and launched");
    }

    private static void powerForTicks(OrbitalShipyardMachine machine, Method operate, IEnergyContainer energy,
                                      long draw, int ticks) throws Exception {
        for (int i = 0; i < ticks; i++) {
            require(energy.addEnergy(draw) == draw, "EV hatch lost power input at " + machine.constructionProgress());
            operate.invoke(machine);
            require(energy.getEnergyStored() == 0, "EV hull did not draw power at " + machine.constructionProgress());
        }
    }

    private static OrbitalShipyardMachine build(ServerLevel level, OrbitalShipyardTier tier, BlockPos center, Direction facing) {
        var frame = getBlock(frameGt, switch (tier) {
            case ASSEMBLY_RACK -> GTMaterials.Titanium;
            case LAUNCH_PORT -> GTMaterials.TungstenSteel;
            case DRY_DOCK -> GTMaterials.HSSE;
        });
        require(frame != Blocks.AIR, tier + " has no registered frame");
        int voltage = tier.voltageTier();
        for (int z = 0; z < tier.length(); z++) {
            for (int y = 0; y < tier.height(); y++) {
                for (int x = 0; x < tier.width(); x++) {
                    var pos = center.relative(facing.getClockWise(), x - tier.width() / 2)
                            .above(y).relative(facing.getOpposite(), z);
                    if (y == 0) level.getChunkAt(pos);
                    Block block = switch (tier.symbol(x, y, z)) {
                        case 'T' -> frame;
                        case 'I' -> GTMachines.ITEM_IMPORT_BUS[voltage].getBlock();
                        case 'E' -> GTMachines.ENERGY_INPUT_HATCH[voltage].getBlock();
                        case 'F' -> GTMachines.FLUID_IMPORT_HATCH[voltage].getBlock();
                        case 'C' -> GTBlocks.CASING_TITANIUM_STABLE.get();
                        case 'S' -> OrbitalShipyards.machine(tier).getBlock();
                        case 'A' -> Blocks.AIR;
                        default -> null;
                    };
                    if (block == null) continue;
                    level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
                    if (MetaMachine.getMachine(level, pos) instanceof OrbitalShipyardMachine controller) {
                        var lock = controller.getPatternLock();
                        lock.lock();
                        try { controller.setFrontFacing(facing); }
                        finally { lock.unlock(); }
                    }
                }
            }
        }
        return (OrbitalShipyardMachine) MetaMachine.getMachine(level, center);
    }

    private static void require(boolean test, String message) {
        if (!test) throw new AssertionError(message);
    }
}
