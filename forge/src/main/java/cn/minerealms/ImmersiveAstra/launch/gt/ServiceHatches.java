package cn.minerealms.ImmersiveAstra.launch.gt;

import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.common.data.GTMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import static com.gregtechceu.gtceu.api.pattern.Predicates.blocks;

public final class ServiceHatches {
    public enum Role {
        INPUT(GTMachines.ITEM_IMPORT_BUS), OUTPUT(GTMachines.ITEM_EXPORT_BUS),
        FLUID_IN(GTMachines.FLUID_IMPORT_HATCH), FLUID_OUT(GTMachines.FLUID_EXPORT_HATCH),
        POWER_IN(GTMachines.ENERGY_INPUT_HATCH), POWER_OUT(GTMachines.ENERGY_OUTPUT_HATCH);

        private final MachineDefinition[] tiers;
        Role(MachineDefinition[] tiers) { this.tiers = tiers; }

        TraceabilityPredicate required(int voltage, int count, List<Block> additional) {
            Block[] options = java.util.stream.Stream.concat(Arrays.stream(tiers).skip(voltage).filter(Objects::nonNull)
                    .map(MachineDefinition::getBlock), additional.stream()).toArray(Block[]::new);
            return blocks(options).setExactLimit(count).setPreviewCount(count);
        }

        public boolean matches(Block block, int voltage) {
            for (int tier = voltage; tier < tiers.length; tier++) {
                if (tiers[tier] != null && tiers[tier].getBlock() == block) return true;
            }
            return false;
        }

        public List<MetaMachine> installed(Iterable<? extends IMultiPart> parts, int voltage) {
            var matches = new java.util.ArrayList<MetaMachine>();
            for (var part : parts) {
                if (part instanceof MetaMachine machine
                        && Arrays.stream(tiers).skip(voltage).anyMatch(def -> def == machine.getDefinition())) matches.add(machine);
            }
            matches.sort(Comparator.comparing(MetaMachine::getPos));
            return matches;
        }
    }

    private ServiceHatches() {}

    /** Called after GT has matched the structure and selected its real multiblock parts. */
    public static long[] positions(Iterable<? extends IMultiPart> parts, int voltage) {
        var positions = java.util.stream.LongStream.builder();
        for (var part : parts) {
            if (!(part instanceof MetaMachine machine)) continue;
            var block = machine.getDefinition().getBlock();
            if (Arrays.stream(Role.values()).anyMatch(role -> role.matches(block, voltage))) {
                positions.add(machine.getPos().asLong());
            }
        }
        return positions.build().sorted().toArray();
    }

    public static TraceabilityPredicate ports(Block casing, int voltage, Role... roles) {
        return ports(casing, voltage, java.util.Map.of(), roles);
    }

    public static TraceabilityPredicate ports(Block casing, int voltage, java.util.Map<Role, List<Block>> alternatives,
                                              Role... roles) {
        var result = blocks(casing);
        for (var role : Role.values()) {
            int count = (int) Arrays.stream(roles).filter(candidate -> candidate == role).count();
            if (count > 0) result = result.or(role.required(voltage, count, alternatives.getOrDefault(role, List.of())));
        }
        return result;
    }

    public static boolean legacyFront(Level level, BlockPos controller, Direction front, int left, int right,
                                      int down, Block casing) {
        if (level == null) return false;
        var edge = controller.below(down);
        var first = edge.relative(front.getClockWise(), -left);
        var last = edge.relative(front.getClockWise(), right);
        return level.hasChunkAt(first) && level.hasChunkAt(last)
                && level.getBlockState(first).is(casing) && level.getBlockState(last).is(casing);
    }
}
