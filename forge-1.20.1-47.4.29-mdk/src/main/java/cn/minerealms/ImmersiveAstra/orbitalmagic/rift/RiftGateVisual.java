package cn.minerealms.ImmersiveAstra.orbitalmagic.rift;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Locates the client effect in the world. The gate's LIT property carries its state. */
public final class RiftGateVisual extends BlockEntity {
    public RiftGateVisual(BlockPos pos, BlockState state) {
        super(OrbitalRift.GATE_VISUAL.get(), pos, state);
    }

    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition).inflate(0.85, 0, 0.85).expandTowards(0, 1.5, 0);
    }
}
