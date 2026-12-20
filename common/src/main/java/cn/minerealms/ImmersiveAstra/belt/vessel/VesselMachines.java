package cn.minerealms.ImmersiveAstra.belt.vessel;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gregtechceu.gtceu.api.pattern.MultiblockWorldSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.HashSet;

/** GT controllers hold dimension-local caches and live references to hatches.
 * Never transplant them. Only the machine's persistent state moves. */
final class VesselMachines {
    private VesselMachines() {}

    private static boolean inside(BlockPos pos, BlockPos min, BlockPos max) {
        return pos.getX() >= min.getX() && pos.getX() <= max.getX()
                && pos.getY() >= min.getY() && pos.getY() <= max.getY()
                && pos.getZ() >= min.getZ() && pos.getZ() <= max.getZ();
    }

    // Ordinary casing blocks have no BE. Consult the chunk index once per move,
    // never scan all controllers in the dimension or load a distant controller.
    static boolean containsStructures(ServerLevel level, BlockPos min, BlockPos max) {
        var data = MultiblockWorldSavedData.getOrCreate(level);
        var seen = new HashSet<MultiblockState>();
        for (int x = min.getX() >> 4; x <= max.getX() >> 4; x++) {
            for (int z = min.getZ() >> 4; z <= max.getZ() >> 4; z++) {
                for (var state : data.getControllersInChunk(new ChunkPos(x, z))) {
                    if (!seen.add(state)) continue;
                    var controller = state.lastController;
                    if (controller == null || !contained(state, controller, min, max)) return false;
                }
            }
        }
        return true;
    }

    private static boolean contained(MultiblockState state, IMultiController controller, BlockPos min, BlockPos max) {
        var lock = controller.getPatternLock();
        if (!lock.tryLock()) return false; // an asynchronous pattern search is in flight
        try {
            if (state.cache == null || state.cache.isEmpty()) return false;
            boolean aboard = inside(state.controllerPos, min, max);
            // Bound work by the selection volume even next to a very large factory.
            int volume = (max.getX() - min.getX() + 1) * (max.getY() - min.getY() + 1) * (max.getZ() - min.getZ() + 1);
            if (state.cache.size() > volume) {
                if (aboard) return false;
                for (var pos : BlockPos.betweenClosed(min, max)) {
                    if (state.isPosInCache(pos)) return false;
                }
                return true;
            }
            var positions = state.cache.iterator();
            while (positions.hasNext()) {
                var pos = BlockPos.of(positions.nextLong());
                if (inside(pos, min, max) != aboard) return false;
            }
            return !aboard || !state.hasError();
        } finally {
            lock.unlock();
        }
    }

    static boolean portable(BlockEntity be, ServerPlayer player, BlockPos min, BlockPos max) {
        if (!(be instanceof IMachineBlockEntity holder)) return true;
        var machine = holder.getMetaMachine();
        if (machine == null || be.isRemoved()) return false;
        var owner = machine.getOwnerUUID();
        if (owner != null && !owner.equals(player.getUUID())) return false;
        if (machine instanceof IMultiController controller && controller.isFormed()) {
            if (!contained(controller.getMultiblockState(), controller, min, max)) return false;
        }
        if (machine instanceof IMultiPart part && part.isFormed()) {
            if (part.getControllers().isEmpty()) return false;
            for (var controller : part.getControllers()) {
                if (!inside(controller.self().getPos(), min, max)) return false;
            }
        }
        return true;
    }

    // The complete hull has already been saved. Invalidating a GT controller
    // earlier would clear its recipe or detach another hatch before its snapshot.
    static void beforeRemoval(BlockEntity be) {
        if (!(be instanceof IMachineBlockEntity holder) || !(be.getLevel() instanceof ServerLevel level)
                || !(holder.getMetaMachine() instanceof IMultiController controller)) return;
        var data = MultiblockWorldSavedData.getOrCreate(level);
        data.removeAsyncLogic(controller);
        var lock = controller.getPatternLock();
        lock.lock();
        try {
            var state = controller.getMultiblockState();
            if (data.mapping.get(be.getBlockPos()) == state) data.removeMapping(state);
            if (controller.isFormed()) controller.onStructureInvalid();
        } finally {
            lock.unlock();
        }
    }

    static void afterPlacement(BlockEntity be) {
        if (!(be instanceof IMachineBlockEntity holder) || !(be.getLevel() instanceof ServerLevel level)
                || !(holder.getMetaMachine() instanceof IMultiController controller)) return;
        // Forge and NeoForge can enqueue onLoad until the next level tick. Form
        // after GT has registered the machine, so there is only one async entry.
        class Reconnect implements Runnable {
            TickableSubscription task;
            @Override public void run() {
                if (be.isRemoved() || level.getBlockEntity(be.getBlockPos()) != be) {
                    task.unsubscribe();
                    return;
                }
                var data = MultiblockWorldSavedData.getOrCreate(level);
                var lock = controller.getPatternLock();
                if (!lock.tryLock()) return; // leave this one-shot subscription for the next tick
                task.unsubscribe();
                try {
                    var state = controller.getMultiblockState();
                    if (controller.isFormed() && !state.hasError() && data.mapping.get(be.getBlockPos()) == state) {
                        data.removeAsyncLogic(controller);
                        return;
                    }
                    // Unfinished machines stay in GT's normal async search queue.
                    if (!controller.checkPattern()) return;
                    controller.self().setFlipped(state.isNeededFlip());
                    controller.onStructureFormed();
                    data.addMapping(state);
                    data.removeAsyncLogic(controller);
                    be.setChanged();
                } finally {
                    lock.unlock();
                }
            }
        }
        var reconnect = new Reconnect();
        reconnect.task = controller.self().subscribeServerTick(reconnect);
    }
}
