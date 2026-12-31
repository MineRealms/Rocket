package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.multiblock.MultiblockState;
import com.gregtechceu.gtceu.api.multiblock.error.PatternError;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** Optional GregTech integration. Only invoked when GTCEu is loaded. */
final class GregTechInspection {
    private GregTechInspection() {}

    static boolean isController(ServerLevel level, BlockPos pos) {
        return MetaMachine.getMachine(level, pos) instanceof MultiblockControllerMachine;
    }

    static @Nullable Component inspect(ServerLevel level, BlockPos pos) {
        if (!(MetaMachine.getMachine(level, pos) instanceof MultiblockControllerMachine controller))
            return Component.translatable("bandfolk.terrain.inspect_invalid");
        var lock = controller.getPatternLock();
        if (!lock.tryLock()) return null;
        try {
            var pattern = controller.getPattern();
            var state = new MultiblockState(level, pos);
            if (pattern != null && pattern.checkPatternAt(state, false))
                return Component.translatable("bandfolk.terrain.inspect_pass", controller.getBlockState().getBlock().getName());

            var error = state.error;
            if (error == MultiblockState.UNLOAD_ERROR) return Component.translatable("bandfolk.terrain.inspect_unloaded");
            if (error == null || error == MultiblockState.UNINIT_ERROR || state.getPos() == null)
                return Component.translatable("bandfolk.terrain.inspect_unknown");

            var fault = state.getPos();
            return Component.translatable("bandfolk.terrain.inspect_fault", fault.getX(), fault.getY(), fault.getZ(),
                    level.getBlockState(fault).getBlock().getName(), describe(error, state));
        } finally {
            lock.unlock();
        }
    }

    private static Component describe(PatternError error, MultiblockState state) {
        if (error.getClass() != PatternError.class) return error.getErrorInfo();
        if (state.predicate == null) return Component.translatable("bandfolk.terrain.inspect_unknown");
        var options = error.getCandidates().stream().flatMap(List::stream).filter(stack -> !stack.isEmpty())
                .map(ItemStack::getHoverName).distinct().limit(4).toList();
        if (options.isEmpty()) return error.getErrorInfo();
        var names = Component.empty().append(options.get(0));
        for (int i = 1; i < options.size(); i++) names.append(" / ").append(options.get(i));
        return Component.translatable("bandfolk.terrain.inspect_expected", names);
    }
}
