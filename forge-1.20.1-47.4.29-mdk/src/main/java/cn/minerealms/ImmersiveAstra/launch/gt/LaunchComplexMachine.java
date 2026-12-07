package cn.minerealms.ImmersiveAstra.launch.gt;

import cn.minerealms.ImmersiveAstra.launch.FoundationLayout;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;

import java.util.List;

/** GT owns the actual structure and its hatches; presentation never consumes their blocks. */
public final class LaunchComplexMachine extends MultiblockControllerMachine implements IDisplayUIMachine {
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(LaunchComplexMachine.class,
            MultiblockControllerMachine.MANAGED_FIELD_HOLDER);

    @Persisted @DescSynced private long structureRevision;
    @DescSynced private int foundationBlocks;

    public LaunchComplexMachine(IMachineBlockEntity holder) { super(holder); }

    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }

    @Override public void onStructureFormed() {
        super.onStructureFormed();
        foundationBlocks = FoundationLayout.requiredCells().size();
        advanceRevision();
    }

    @Override public void onStructureInvalid() {
        super.onStructureInvalid();
        foundationBlocks = 0;
        advanceRevision();
    }

    @Override public void onPartUnload() {
        // A formed GT controller can remain flagged formed while a port chunk is absent.
        // Treat that lifecycle as invalid before any future model/collision activation.
        if (isFormed()) onStructureInvalid();
        super.onPartUnload();
    }

    private void advanceRevision() {
        structureRevision = structureRevision == Long.MAX_VALUE ? 0 : structureRevision + 1;
        onChanged();
    }

    public long structureRevision() { return structureRevision; }
    public boolean foundationReady() { return isFormed() && foundationBlocks > 0; }

    public BlockPos worldPosition(FoundationLayout.Cell cell) {
        Direction front = getFrontFacing();
        return getPos().relative(front.getClockWise(), cell.x() - FoundationLayout.CONTROLLER_X)
                .above(cell.y() - FoundationLayout.CONTROLLER_Y).relative(front.getOpposite(), cell.z());
    }

    @Override public void addDisplayText(List<Component> text) {
        text.add(Component.translatable("immersiveastra.launch.foundation",
                FoundationLayout.WIDTH, FoundationLayout.DEPTH, FoundationLayout.HEIGHT));
        text.add(Component.translatable(foundationReady()
                ? "immersiveastra.launch.assembled" : "gtceu.multiblock.invalid_structure"));
        if (foundationReady()) text.add(Component.translatable("immersiveastra.launch.commissioning"));
    }
}
