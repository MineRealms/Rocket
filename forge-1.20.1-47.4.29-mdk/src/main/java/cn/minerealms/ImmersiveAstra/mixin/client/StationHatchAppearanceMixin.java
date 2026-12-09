package cn.minerealms.ImmersiveAstra.mixin.client;

import cn.minerealms.ImmersiveAstra.client.render.StationHatchFinish;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.gregtechceu.gtceu.api.block.MetaMachineBlock", remap = false)
abstract class StationHatchAppearanceMixin {
    @Inject(method = "getAppearance", at = @At("RETURN"), cancellable = true, remap = false)
    private void astra$connectCasing(BlockState state, BlockAndTintGetter level, BlockPos pos, Direction side,
                                    BlockState neighbor, BlockPos neighborPos, CallbackInfoReturnable<BlockState> result) {
        BlockState finish = StationHatchFinish.find(level, pos, MetaMachine.getMachine(level, pos));
        if (finish != null) result.setReturnValue(finish);
    }
}
