package cn.minerealms.ImmersiveAstra.elevator;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.LinkedHashMap;
import java.util.Map;

/** Preflight the entire access kit before changing any cell. */
final class ElevatorAccessPlan {
    private ElevatorAccessPlan() {}

    static boolean apply(ServerLevel level, Map<BlockPos, BlockState> plan, BlockState deck,
                         BlockState support, BlockState panel) {
        // Only a previously installed bank of consoles and matching shaft identify a legacy kit.
        boolean legacy = plan.entrySet().stream().filter(e -> e.getValue() == panel)
                .allMatch(e -> level.getBlockState(e.getKey()) == panel)
                && plan.entrySet().stream().anyMatch(e -> oldRung(level.getBlockState(e.getKey()), e.getValue()));
        var changes = new LinkedHashMap<BlockPos, BlockState>();
        for (var entry : plan.entrySet()) {
            var pos = entry.getKey();
            var target = entry.getValue();
            if (level.isOutsideBuildHeight(pos)) return false;
            var current = level.getBlockState(pos);
            if (current == target) continue;
            if (current.isAir()) {
                if (level.players().stream().anyMatch(p -> p.getBoundingBox().intersects(new AABB(pos)))) return false;
            } else if (!legacy || !(oldRung(current, target)
                    || target == deck && current.is(Blocks.POLISHED_DEEPSLATE)
                    || target == support && current.is(Blocks.IRON_BLOCK))) {
                if (target == panel || target.getBlock() instanceof ElevatorServiceLadder) return false;
                continue; // A hatch, structural casing or player build already fills this cell.
            }
            changes.put(pos, target);
        }
        changes.forEach((pos, state) -> level.setBlock(pos, state, Block.UPDATE_CLIENTS));
        return true;
    }

    static boolean oldRung(BlockState current, BlockState target) {
        return target.getBlock() instanceof ElevatorServiceLadder && current.is(Blocks.LADDER)
                && current.getValue(LadderBlock.FACING) == target.getValue(LadderBlock.FACING)
                && !current.getValue(LadderBlock.WATERLOGGED);
    }
}
