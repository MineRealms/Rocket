package cn.minerealms.ImmersiveAstra.elevator;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.multiblock.MultiblockWorldSavedData;
import net.minecraft.server.level.ServerLevel;

/** Formation touches multiple chunks, so the elevator worker routes checks to the server thread. */
final class ElevatorFormation {
    private ElevatorFormation() {}

    static boolean tryForm(MultiblockControllerMachine machine) {
        if (!(machine.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()) return false;
        if (machine instanceof WarpMachine warp && !warp.loaded(level)) return false;
        var lock = machine.getPatternLock();
        if (!lock.tryLock()) return false;
        try {
            if (!machine.checkPattern()) return false;
            machine.setFlipped(machine.getMultiblockState().isNeededFlip());
            machine.onStructureFormed();
            var data = MultiblockWorldSavedData.getOrCreate(level);
            data.addMapping(machine.getMultiblockState());
            data.removeAsyncLogic(machine);
            return true;
        } finally {
            lock.unlock();
        }
    }

    static void schedule(MultiblockControllerMachine machine, long period) {
        if (!(machine.getLevel() instanceof ServerLevel level)
                || (machine.getHolder().getOffset() + period) % 4 != 0
                || machine.isFormed() && !machine.getMultiblockState().hasError()) return;
        level.getServer().execute(() -> {
            if (level.hasChunkAt(machine.getPos()) && MetaMachine.getMachine(level,machine.getPos()) == machine
                    && (!machine.isFormed() || machine.getMultiblockState().hasError())) tryForm(machine);
        });
    }
}
