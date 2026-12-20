package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.docking.DockContent;
import cn.minerealms.ImmersiveAstra.docking.DockLayout;
import cn.minerealms.ImmersiveAstra.docking.gt.DockMachines;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.fluids.FluidStack;

public final class DockRig {
    private DockRig() {}

    public static void build(ServerLevel world, BlockPos ctrl, int tier, Direction forward) {
        BlockPos origin = DockLayout.origin(ctrl, forward);
        for (int z = -12; z <= -8; z++) {
            for (int x = -1; x <= 1; x++) {
                for (int y = -1; y <= 1; y++) {
                    BlockPos local = new BlockPos(x, y, z);
                    world.setBlockAndUpdate(origin.offset(DockLayout.rotate(local, forward)), Blocks.AIR.defaultBlockState());
                }
            }
        }
        DockLayout.station().forEach((local, type) -> {
            BlockPos pos = origin.offset(DockLayout.rotate(local, forward));
            world.setBlockAndUpdate(pos, DockMachines.stationBlock(type, tier, forward));
            if ("energy".equals(type) && MetaMachine.getMachine(world, pos) instanceof EnergyHatchPartMachine hatch) {
                var input = hatch.energyContainer;
                input.addEnergy(input.getEnergyCanBeInserted());
                // Supply the stock hatch at its configured voltage and front-face amp rating.
                Direction side = forward.getOpposite();
                hatch.subscribeServerTick(() -> input.acceptEnergyFromNetwork(side,
                        input.getInputVoltage(), input.getInputAmperage()));
            }
        });
        DockMachines.ready(world, ctrl, tier);
    }

    /** Seed the directional GT buffers. The normal dock tick performs the actual handoff. */
    public static void prime(ServerLevel world, BlockPos ctrl, ServerLevel inner, BlockPos origin,
                             int tier, Direction forward) {
        require(DockMachines.ready(world, ctrl, tier), "station did not form");
        require(DockMachines.shipReady(inner, origin, tier), "ship ring did not form");
        require(DockMachines.portPowered(world, ctrl, tier), "station energy hatch is empty");
        BlockPos station = DockLayout.origin(ctrl, forward);
        putItem(bus(world, station, new BlockPos(2, 0, -12), forward), Items.IRON_INGOT, 9);
        putItem(bus(inner, origin, new BlockPos(-2, 0, -4), Direction.SOUTH), Items.GOLD_INGOT, 7);
        tank(world, station, new BlockPos(2, -1, -12), forward).tank.setFluidInTank(0, new FluidStack(Fluids.WATER, 333));
        tank(inner, origin, new BlockPos(-2, -1, -4), Direction.SOUTH).tank.setFluidInTank(0, new FluidStack(Fluids.LAVA, 271));
    }

    public static void verify(ServerLevel world, BlockPos ctrl, ServerLevel inner, BlockPos origin,
                              int tier, Direction forward) {
        require(DockMachines.ready(world, ctrl, tier), "station lost formation");
        require(DockMachines.shipReady(inner, origin, tier), "ship ring lost formation");
        BlockPos station = DockLayout.origin(ctrl, forward);
        require(count(bus(world, station, new BlockPos(2, 0, -12), forward), Items.IRON_INGOT) == 0, "station input retained iron");
        require(count(bus(inner, origin, new BlockPos(2, 0, -4), Direction.SOUTH), Items.IRON_INGOT) == 9, "ship input iron count");
        require(count(bus(inner, origin, new BlockPos(-2, 0, -4), Direction.SOUTH), Items.GOLD_INGOT) == 0, "ship output retained gold");
        require(count(bus(world, station, new BlockPos(-2, 0, -12), forward), Items.GOLD_INGOT) == 7, "station output gold count");
        require(amount(tank(world, station, new BlockPos(2, -1, -12), forward), Fluids.WATER) == 0, "station input retained water");
        require(amount(tank(inner, origin, new BlockPos(2, -1, -4), Direction.SOUTH), Fluids.WATER) == 333, "ship input water amount");
        require(amount(tank(inner, origin, new BlockPos(-2, -1, -4), Direction.SOUTH), Fluids.LAVA) == 0, "ship output retained lava");
        require(amount(tank(world, station, new BlockPos(-2, -1, -12), forward), Fluids.LAVA) == 271, "station output lava amount");
        var power = MetaMachine.getMachine(inner, origin.offset(0, 2, -4));
        require(power instanceof EnergyHatchPartMachine hatch && hatch.energyContainer.getEnergyStored() > 0, "ship GT grid was not supplied");
    }

    public static int recoveryStarter(ServerLevel level, BlockPos ctrl, boolean seed) {
        var input = bus(level, DockLayout.origin(ctrl, Direction.SOUTH), new BlockPos(2, 0, -12), Direction.SOUTH);
        var engine = DockContent.item("vessel_small_engine_mk1");
        if (seed) putItem(input, engine, 1);
        return count(input, engine);
    }

    public static void verifyPairDrop(ServerLevel world, BlockPos pos, boolean spent) {
        var state = world.getBlockState(pos);
        var original = state.getBlock().asItem();
        var salvage = DockContent.item("vessel_spent_pair");
        var drops = Block.getDrops(state, world, pos, world.getBlockEntity(pos), null, new ItemStack(Items.DIAMOND_PICKAXE));
        require(drops.stream().anyMatch(stack -> stack.is(spent ? salvage : original)), "missing expected pairing drop at " + pos);
        require(drops.stream().noneMatch(stack -> stack.is(spent ? original : salvage)), "unexpected pairing drop at " + pos);
    }

    static ItemBusPartMachine bus(ServerLevel world, BlockPos origin, BlockPos local, Direction forward) {
        return (ItemBusPartMachine) MetaMachine.getMachine(world, origin.offset(DockLayout.rotate(local, forward)));
    }

    private static FluidHatchPartMachine tank(ServerLevel world, BlockPos origin, BlockPos local, Direction forward) {
        return (FluidHatchPartMachine) MetaMachine.getMachine(world, origin.offset(DockLayout.rotate(local, forward)));
    }

    static void putItem(ItemBusPartMachine bus, Item item, int count) {
        require(bus.getInventory().insertItemInternal(0, new ItemStack(item, count), false).isEmpty(), "fixture could not seed GT input");
    }

    static int count(ItemBusPartMachine bus, Item item) {
        var handler = bus.getInventory();
        int count = 0;
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            ItemStack stack = handler.getStackInSlot(slot);
            if (stack.is(item)) count += stack.getCount();
        }
        return count;
    }

    private static int amount(FluidHatchPartMachine tank, Fluid fluid) {
        var stack = tank.tank.getFluidInTank(0);
        return stack.getFluid() == fluid ? stack.getAmount() : 0;
    }

    private static void require(boolean condition, String reason) {
        if (!condition) throw new IllegalStateException("Dock GT fixture: " + reason);
    }
}
