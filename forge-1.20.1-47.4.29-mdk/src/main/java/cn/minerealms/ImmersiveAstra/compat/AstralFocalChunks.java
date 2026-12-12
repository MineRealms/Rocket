package cn.minerealms.ImmersiveAstra.compat;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Runs Astral Sorcery's focal scans outside the chunk promotion callback. */
@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
public final class AstralFocalChunks {
    private record Scan(LevelChunk chunk, Runnable action) {}
    private static final Map<ServerLevel, Map<Long, Scan>> PENDING = new IdentityHashMap<>();

    private AstralFocalChunks() {}

    public static void defer(ServerLevel level, LevelChunk chunk, Runnable scan) {
        PENDING.computeIfAbsent(level, unused -> new LinkedHashMap<>())
                .put(chunk.getPos().toLong(), new Scan(chunk, scan));
    }

    @SubscribeEvent
    public static void afterLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        var scans = PENDING.remove(level);
        if (scans == null) return;
        for (Scan scan : scans.values()) {
            var pos = scan.chunk().getPos();
            // Avoid forcing an unloaded chunk or applying a stale scan after a reload.
            if (level.getChunkSource().getChunkNow(pos.x, pos.z) == scan.chunk()) scan.action().run();
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) PENDING.remove(level);
    }
}
