package cn.minerealms.ImmersiveAstra.environment.industry;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.multiblock.part.MultiblockPartMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The pinned NeoForge GT build occasionally supplies a different part's controller positions.
 * Index only the physical sockets of loaded client plants. Never change a server link or scan chunks.
 */
public final class NeoTreatmentMachine extends TreatmentMachine {
    private static final ConcurrentHashMap<BlockPos, NeoTreatmentMachine> SOCKETS = new ConcurrentHashMap<>();
    private final List<BlockPos> indexed = new ArrayList<>();
    private final TreatmentPlant plant;
    private final SortedSet<IMultiController> visualOwner;
    private Direction indexedFacing;

    NeoTreatmentMachine(IMachineBlockEntity holder, TreatmentPlant plant) {
        super(holder, plant);
        this.plant = plant;
        var single = new TreeSet<IMultiController>(Comparator.comparing(c -> c.self().getPos()));
        single.add(this);
        visualOwner = Collections.unmodifiableSortedSet(single);
    }

    @Override public void onLoad() {
        super.onLoad();
        indexSockets();
    }

    @Override protected void onPartsUpdated(BlockPos[] current, BlockPos[] previous) {
        super.onPartsUpdated(current, previous);
        indexSockets();
    }

    private void indexSockets() {
        if (getLevel() == null || !getLevel().isClientSide() || plant == null) return;
        var facing = getFrontFacing();
        if (facing == null || indexedFacing == facing) return;
        forgetSockets();
        indexedFacing = facing;
        for (int x=0; x<plant.width; x++) for (int z=0; z<plant.depth; z++) {
            if (plant.symbol(x,0,z) != 'H') continue;
            var pos = plant.cell(getPos(), facing, x, 0, z).immutable();
            indexed.add(pos);
            SOCKETS.put(pos, this);
        }
    }

    private void forgetSockets() {
        for (var pos : indexed) SOCKETS.remove(pos, this);
        indexed.clear();
        indexedFacing = null;
    }

    @Override public void onUnload() {
        forgetSockets();
        super.onUnload();
    }

    public static SortedSet<IMultiController> visualOwners(MultiblockPartMachine part, SortedSet<IMultiController> actual) {
        if (SOCKETS.isEmpty() || part.getLevel() == null || !part.getLevel().isClientSide()) return actual;
        var t = SOCKETS.get(part.getPos());
        if (t == null || t.getLevel() != part.getLevel() || !t.isFormed() || t.isInValid()
                || t.getFrontFacing() != t.indexedFacing || actual.contains(t)) return actual;
        return t.visualOwner;
    }
}
