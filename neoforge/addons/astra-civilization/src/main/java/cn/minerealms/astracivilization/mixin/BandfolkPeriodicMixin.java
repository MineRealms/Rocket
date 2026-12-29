package cn.minerealms.astracivilization.mixin;

import cn.minerealms.astracivilization.bandfolk.WorldCheckpoint;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
abstract class BandfolkPeriodicMixin {
    @Shadow private int ticksUntilAutosave;

    @Inject(method="tickServer",at=@At("HEAD"))
    private void bandfolk$prepare(BooleanSupplier spare,CallbackInfo ci) {
        WorldCheckpoint.prepare((MinecraftServer)(Object)this,ticksUntilAutosave,spare);
    }

    // Only the normal automatic save call, never a command, backup, pause or shutdown.
    @Inject(method="tickServer",at=@At(value="INVOKE",target="Lnet/minecraft/server/MinecraftServer;saveEverything(ZZZ)Z"))
    private void bandfolk$begin(BooleanSupplier spare,CallbackInfo ci) {
        WorldCheckpoint.begin((MinecraftServer)(Object)this);
    }

    @Inject(method="tickServer",at=@At(value="INVOKE",target="Lnet/minecraft/server/MinecraftServer;saveEverything(ZZZ)Z",shift=At.Shift.AFTER))
    private void bandfolk$end(BooleanSupplier spare,CallbackInfo ci) {
        WorldCheckpoint.end();
    }
}
