package cn.minerealms.ImmersiveAstra.hv;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** A local operator panel for a launch pad controller sharing a face with the console. */
final class MissionControlConsole extends Block {
    MissionControlConsole(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                 BlockHitResult hit) {
        if (!net.minecraftforge.fml.ModList.get().isLoaded("gtceu")) return InteractionResult.PASS;
        if (player instanceof ServerPlayer pilot) cn.minerealms.ImmersiveAstra.hv.gt.MissionControlUI.open(pos, pilot);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
