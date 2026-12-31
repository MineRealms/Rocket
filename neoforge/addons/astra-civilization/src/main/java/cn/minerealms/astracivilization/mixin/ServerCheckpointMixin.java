package cn.minerealms.astracivilization.mixin;

import cn.minerealms.astracivilization.bandfolk.WorldCheckpoint;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=MinecraftServer.class, remap=false)
abstract class ServerCheckpointMixin {
    @Shadow private int ticksUntilAutosave;
    @Unique private boolean bandfolk$automatic;

    @Inject(method="tickServer", at=@At("HEAD"))
    private void bandfolk$countdown(BooleanSupplier spare, CallbackInfo ci) {
        WorldCheckpoint.schedule(ticksUntilAutosave);
    }

    // Only the normal automatic save, never a command, backup, pause or shutdown.
    @Inject(method="tickServer", at=@At(value="INVOKE", target="Lnet/minecraft/server/MinecraftServer;saveEverything(ZZZ)Z"))
    private void bandfolk$automatic(BooleanSupplier spare, CallbackInfo ci) {
        bandfolk$automatic=true;
    }

    @Inject(method="saveEverything", at=@At("HEAD"))
    private void bandfolk$start(boolean silent, boolean flush, boolean force, CallbackInfoReturnable<Boolean> ci) {
        WorldCheckpoint.enter(bandfolk$automatic);
        bandfolk$automatic=false;
    }

    @Inject(method="saveAllChunks", at=@At("HEAD"))
    private void bandfolk$worlds(boolean silent, boolean flush, boolean force, CallbackInfoReturnable<Boolean> ci) {
        WorldCheckpoint.worlds();
    }

    @Inject(method="saveEverything", at=@At("RETURN"))
    private void bandfolk$end(boolean silent, boolean flush, boolean force, CallbackInfoReturnable<Boolean> ci) {
        WorldCheckpoint.leave();
    }
}
