package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.workflow.SignalPipeCover;
import com.gregtechceu.gtceu.common.blockentity.FluidPipeBlockEntity;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** GT's Forge fluid capability uses its sided tank list directly, before cover handler wrappers. */
@Pseudo
@Mixin(targets = "com.gregtechceu.gtceu.common.pipelike.fluidpipe.PipeTankList", remap = false)
abstract class FluidPipeSignalMixin {
    @Shadow @Final private FluidPipeBlockEntity pipe;
    @Shadow @Final private Direction facing;

    @Inject(method = "fill(Lnet/neoforged/neoforge/fluids/FluidStack;Lnet/neoforged/neoforge/fluids/capability/IFluidHandler$FluidAction;)I", at = @At("HEAD"), cancellable = true)
    private void astra$checkFill(FluidStack resource, FluidAction action, CallbackInfoReturnable<Integer> result) {
        if (SignalPipeCover.pipeBlocked(pipe, facing)) result.setReturnValue(0);
    }

    @Inject(method = "fill(Lnet/neoforged/neoforge/fluids/FluidStack;Lnet/neoforged/neoforge/fluids/capability/IFluidHandler$FluidAction;)I", at = @At("RETURN"))
    private void astra$meterFill(FluidStack resource, FluidAction action, CallbackInfoReturnable<Integer> result) {
        if (action.execute()) SignalPipeCover.meterFluid(pipe, facing, resource, result.getReturnValueI(), true);
    }

    @Inject(method = "drain(Lnet/neoforged/neoforge/fluids/FluidStack;Lnet/neoforged/neoforge/fluids/capability/IFluidHandler$FluidAction;)Lnet/neoforged/neoforge/fluids/FluidStack;",
            at = @At("HEAD"), cancellable = true)
    private void astra$checkDrain(FluidStack resource, FluidAction action, CallbackInfoReturnable<FluidStack> result) {
        if (SignalPipeCover.pipeBlocked(pipe, facing)) result.setReturnValue(FluidStack.EMPTY);
    }

    @Inject(method = "drain(ILnet/neoforged/neoforge/fluids/capability/IFluidHandler$FluidAction;)Lnet/neoforged/neoforge/fluids/FluidStack;",
            at = @At("HEAD"), cancellable = true)
    private void astra$checkDrainAmount(int amount, FluidAction action, CallbackInfoReturnable<FluidStack> result) {
        if (SignalPipeCover.pipeBlocked(pipe, facing)) result.setReturnValue(FluidStack.EMPTY);
    }

    @Inject(method = "drain(Lnet/neoforged/neoforge/fluids/FluidStack;Lnet/neoforged/neoforge/fluids/capability/IFluidHandler$FluidAction;)Lnet/neoforged/neoforge/fluids/FluidStack;",
            at = @At("RETURN"))
    private void astra$meterDrain(FluidStack resource, FluidAction action, CallbackInfoReturnable<FluidStack> result) {
        var moved = result.getReturnValue();
        if (action.execute()) SignalPipeCover.meterFluid(pipe, facing, moved, moved.getAmount(), false);
    }

    @Inject(method = "drain(ILnet/neoforged/neoforge/fluids/capability/IFluidHandler$FluidAction;)Lnet/neoforged/neoforge/fluids/FluidStack;",
            at = @At("RETURN"))
    private void astra$meterDrainAmount(int amount, FluidAction action, CallbackInfoReturnable<FluidStack> result) {
        var moved = result.getReturnValue();
        if (action.execute()) SignalPipeCover.meterFluid(pipe, facing, moved, moved.getAmount(), false);
    }
}
