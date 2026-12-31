package cn.minerealms.astracivilization.mixin;

import cn.minerealms.astracivilization.bandfolk.WorldCheckpoint;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=MinecraftServer.class, remap=false)
abstract class ServerCheckpointMixin {
    @Inject(method={"saveEverything","m_195514_"}, at=@At("HEAD"))
    private void bandfolk$start(boolean silent, boolean flush, boolean force, CallbackInfoReturnable<Boolean> ci) {
        MinecraftServer server=(MinecraftServer)(Object)this;
        WorldCheckpoint.enter(silent && !flush && !force && server.isSameThread()
                && server.getTickCount()>0 && server.getTickCount()%6000==0);
    }

    @Inject(method={"saveAllChunks","m_129885_"}, at=@At("HEAD"))
    private void bandfolk$worlds(boolean silent, boolean flush, boolean force, CallbackInfoReturnable<Boolean> ci) {
        WorldCheckpoint.worlds();
    }

    @Inject(method={"saveEverything","m_195514_"}, at=@At("RETURN"))
    private void bandfolk$end(boolean silent, boolean flush, boolean force, CallbackInfoReturnable<Boolean> ci) {
        WorldCheckpoint.leave();
    }
}
