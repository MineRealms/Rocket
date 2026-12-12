package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.compat.AstralFocalChunks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.level.ChunkEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "hellfirepvp.astralsorcery.common.focal.FocalPointManager", remap = false)
abstract class AstralFocalChunkMixin {
    // The original execute() runs inline on the server thread. The focal scan
    // then asks the chunk source to finish the same chunk that posted the event.
    @Redirect(method = "onChunkLoad(Lnet/minecraftforge/event/level/ChunkEvent$Load;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/server/MinecraftServer;execute(Ljava/lang/Runnable;)V"),
            require = 0)
    private static void immersiveastra$afterChunkLoad(MinecraftServer server, Runnable scan, ChunkEvent.Load event) {
        ServerLevel level = (ServerLevel) event.getLevel();
        LevelChunk chunk = (LevelChunk) event.getChunk();
        server.execute(() -> AstralFocalChunks.defer(level, chunk, scan));
    }
}
