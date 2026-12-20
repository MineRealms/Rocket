package cn.minerealms.ImmersiveAstra.docking.gt;

import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import com.gregtechceu.gtceu.api.capability.IEnergyContainer;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.WorkableTieredMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** Routes a bounded share of the onboard supply through the connected hull frame. */
final class DockGrid {
    private static final int PORTS_PER_CYCLE = 24;
    private static final Direction[] SIDES = Direction.values();
    private static final BlockPos ENERGY = new BlockPos(0, 2, -4);
    private List<Connector> ports = List.of();
    private long lastScan = Long.MIN_VALUE;
    private long lastPulse = Long.MIN_VALUE;
    private int cursor;

    void invalidate() {
        lastScan = Long.MIN_VALUE;
    }

    long frameAmps(long available) {
        // Preserve at least half the rated output for the ordinary cable face.
        return ports.isEmpty() ? 0 : available / 2;
    }

    void feed(ServerLevel level, BlockPos origin, DockController core, List<BlockPos> candidates) {
        if (!(DockMachines.part(core, "energy") instanceof EnergyHatchPartMachine hatch)
                || !hatch.isWorkingEnabled() || hatch.getControllers().size() != 1
                || !hatch.getControllers().contains(core)) return;
        IEnergyContainer source = hatch.energyContainer;
        long voltage = source.getOutputVoltage();
        if (voltage <= 0) return;
        long tick = level.getGameTime();
        if (lastScan == Long.MIN_VALUE || tick - lastScan >= 100) {
            ports = scan(level, origin, core.tier, candidates, voltage);
            lastScan = tick;
            cursor = 0;
        }
        if (ports.isEmpty() || lastPulse != Long.MIN_VALUE && tick - lastPulse < 5) return;
        lastPulse = tick;

        long amps = frameAmps(source.getOutputAmperage());
        if (amps <= 0) return;
        int attempts = Math.min(PORTS_PER_CYCLE, ports.size());
        while (amps > 0 && attempts-- > 0) {
            Connector connection = ports.get(cursor);
            cursor = (cursor + 1) % ports.size();
            amps -= deliver(level, origin, core, source, connection, voltage, amps);
        }
    }

    private static long deliver(ServerLevel level, BlockPos origin, DockController core, IEnergyContainer source,
                                Connector connection, long voltage, long amps) {
        BlockPos machinePos = origin.offset(connection.local());
        if (!level.hasChunkAt(machinePos)) return 0;
        MetaMachine machine = MetaMachine.getMachine(level, machinePos);
        if (!consumer(machine)) return 0;
        for (Direction face : SIDES) {
            if ((connection.faces() & 1 << face.ordinal()) == 0 || !conductor(level, machinePos.relative(face))) continue;
            IEnergyContainer target = GTCapabilityHelper.getEnergyContainer(level, machinePos, face);
            if (target == null || target == source || !target.inputsEnergy(face) || target.getInputVoltage() < voltage) continue;
            long requested = Math.min(amps, Math.min(target.getInputAmperage(), target.getEnergyCanBeInserted() / voltage));
            if (requested <= 0) continue;

            // The normal GT port keeps its short cable buffer ahead of the frame branch.
            long cableReserve = voltage * source.getOutputAmperage() * 2;
            long fromFrame = Math.min(requested, core.gridStored() / voltage);
            long fromHatch = Math.min(requested - fromFrame, Math.max(0, source.getEnergyStored() - cableReserve) / voltage);
            long charged = core.spendGrid(fromFrame * voltage);
            long extracted = source.removeEnergy(fromHatch * voltage);
            long supplied = (charged + extracted) / voltage;
            if (supplied <= 0) {
                core.acceptShore(charged);
                source.addEnergy(extracted);
                return 0;
            }
            long received = Math.max(0, Math.min(supplied, target.acceptEnergyFromNetwork(face, voltage, supplied)));
            long used = received * voltage;
            if (used < charged) core.acceptShore(charged - used);
            source.addEnergy(extracted - Math.max(0, used - charged));
            if (received > 0) return received;
        }
        return 0;
    }

    private static List<Connector> scan(ServerLevel level, BlockPos origin, int tier, List<BlockPos> candidates, long voltage) {
        if (candidates.isEmpty()) return List.of();
        HashSet<BlockPos> connected = new HashSet<>();
        ArrayDeque<BlockPos> search = new ArrayDeque<>();
        search.add(ENERGY);
        int radius = 5 + 2 * tier;
        int front = 1 + 6 * tier;
        while (!search.isEmpty()) {
            BlockPos point = search.removeFirst();
            for (Direction side : SIDES) {
                BlockPos next = point.relative(side);
                if (Math.abs(next.getX()) > radius || Math.abs(next.getY()) > radius
                        || next.getZ() < -6 || next.getZ() > front || connected.contains(next)) continue;
                if (conductor(level, origin.offset(next))) {
                    connected.add(next);
                    search.addLast(next);
                }
            }
        }

        ArrayList<Connector> found = new ArrayList<>();
        for (BlockPos candidate : candidates) {
            if (candidate.equals(ENERGY)) continue;
            BlockPos pos = origin.offset(candidate);
            if (!level.hasChunkAt(pos) || !consumer(MetaMachine.getMachine(level, pos))) continue;
            int faces = 0;
            for (Direction face : SIDES) {
                if (!connected.contains(candidate.relative(face))) continue;
                IEnergyContainer target = GTCapabilityHelper.getEnergyContainer(level, pos, face);
                if (target != null && target.inputsEnergy(face) && target.getInputVoltage() >= voltage) {
                    faces |= 1 << face.ordinal();
                }
            }
            if (faces != 0) found.add(new Connector(candidate.immutable(), faces));
        }
        return found;
    }

    private static boolean consumer(MetaMachine machine) {
        return machine instanceof WorkableTieredMachine
                || machine instanceof EnergyHatchPartMachine hatch && hatch.isWorkingEnabled();
    }

    private static boolean conductor(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return false;
        var key = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock());
        return key.getNamespace().equals("immersiveastra")
                && (key.getPath().startsWith("vessel_frame_mk") || key.getPath().startsWith("vessel_shell_mk"));
    }

    private record Connector(BlockPos local, int faces) {}
}
