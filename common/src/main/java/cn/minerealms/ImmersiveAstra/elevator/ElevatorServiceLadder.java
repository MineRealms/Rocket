package cn.minerealms.ImmersiveAstra.elevator;

import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.SoundType;

/** Station-installed, climbable hardware. Facing and the three-pixel depth match the mounting rail. */
final class ElevatorServiceLadder extends LadderBlock {
    ElevatorServiceLadder() {
        super(Properties.of().strength(3, 10).requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion());
    }
}
