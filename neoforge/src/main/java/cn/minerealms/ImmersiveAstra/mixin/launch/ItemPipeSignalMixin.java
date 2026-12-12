package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.workflow.SignalPipeCover;
import com.gregtechceu.gtceu.common.blockentity.ItemPipeBlockEntity;
import com.gregtechceu.gtceu.common.pipelike.item.ItemRoutePath;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** GT routes directly to the consumer. Observe the committed remainder at the selected outlet. */
@Pseudo
@Mixin(targets = "com.gregtechceu.gtceu.common.pipelike.item.ItemNetHandler", remap = false)
abstract class ItemPipeSignalMixin {
    @Shadow @Final private ItemPipeBlockEntity pipe;
    @Shadow @Final private Direction facing;

    @Inject(method = "insertItem", at = @At("HEAD"), cancellable = true)
    private void astra$blockCachedInlet(int slot, ItemStack offered, boolean simulate, CallbackInfoReturnable<ItemStack> result) {
        if (SignalPipeCover.pipeBlocked(pipe, facing)) result.setReturnValue(offered);
    }

    @Inject(method = "insertIntoTarget", at = @At("RETURN"))
    private void astra$meterOutlet(ItemRoutePath route, ItemStack offered, boolean simulate, boolean ignoreLimits,
                                  CallbackInfoReturnable<ItemStack> result) {
        if (!simulate) SignalPipeCover.meterOutlet(route.getTargetPipe(), route.getTargetFacing(),
                offered, offered.getCount() - result.getReturnValue().getCount());
    }
}
