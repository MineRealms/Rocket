package cn.minerealms.ImmersiveAstra.space;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import cn.minerealms.ImmersiveAstra.dimension.SpaceDimension;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
public final class SpaceEnvironment {
    private static final Map<ServerLevel, LongLinkedOpenHashSet> PENDING_CHUNKS = new HashMap<>();

    private SpaceEnvironment() {}

    public static boolean inSpace(Level level) {
        return SpaceDimension.SPACE_DIMENSION.equals(level.dimension()) || PlanetRegistry.weightless(level);
    }

    public static boolean unheated(Level level, BlockPos pos) {
        return inSpace(level) && !SpaceFields.heated(level, pos);
    }

    public static boolean openFlame(BlockState state) {
        return (state.getBlock() instanceof CampfireBlock || state.getBlock() instanceof AbstractCandleBlock)
                && state.hasProperty(BlockStateProperties.LIT);
    }

    public static boolean sensitive(BlockState state) {
        return state.is(Blocks.WATER) || state.getBlock() instanceof BaseFireBlock
                || state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED)
                || openFlame(state) && state.getValue(BlockStateProperties.LIT);
    }

    public static BlockState coldState(BlockState state) {
        if (state.is(Blocks.WATER)) return Blocks.ICE.defaultBlockState();
        if (state.getBlock() instanceof BaseFireBlock) return Blocks.AIR.defaultBlockState();
        if (state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED)) {
            state = state.setValue(BlockStateProperties.WATERLOGGED, false);
        }
        if (openFlame(state)) state = state.setValue(BlockStateProperties.LIT, false);
        return state;
    }

    static void exposeField(Level level, SpaceFields.Field field) {
        if (!(level instanceof ServerLevel server) || !inSpace(level)) return;
        // Large fields share the bounded chunk queue with world loads. Never request an unloaded chunk.
        if (field.width() != 8) {
            var queue = PENDING_CHUNKS.computeIfAbsent(server, key -> new LongLinkedOpenHashSet());
            field.sections(key -> queue.add(ChunkPos.asLong(SectionPos.x(key), SectionPos.z(key))));
            return;
        }
        for (BlockPos pos : BlockPos.betweenClosed(field.min(), field.max())) {
            if (server.isOutsideBuildHeight(pos)) continue;
            var chunk = server.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk != null) reconcile(server, pos, chunk.getBlockState(pos));
        }
    }

    @SubscribeEvent public static void chunkLoaded(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) return;
        if (inSpace(level) || isGcyrOrbit(level.dimension())) {
            PENDING_CHUNKS.computeIfAbsent(level, ignored -> new LongLinkedOpenHashSet()).add(chunk.getPos().toLong());
        }
    }

    private static boolean isGcyrOrbit(ResourceKey<Level> dimension) {
        // Spawn chunks can load before the compatibility catalog has been built.
        var id = dimension.location();
        return id.getNamespace().equals("gcyr") && id.getPath().endsWith("_orbit");
    }

    @SubscribeEvent public static void levelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        var pending = PENDING_CHUNKS.get(level);
        if (pending == null || pending.isEmpty()) return;
        long next = pending.removeFirstLong();
        if (pending.isEmpty()) PENDING_CHUNKS.remove(level);
        if (!inSpace(level)) return;
        var chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(next), ChunkPos.getZ(next));
        if (chunk == null) return;

        // Heater block entities have joined the level before this tick. Palette checks skip empty/inert sections.
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        var cursor = new BlockPos.MutableBlockPos();
        for (int i = 0; i < chunk.getSectionsCount(); i++) {
            var section = chunk.getSection(i);
            if (!section.maybeHas(SpaceEnvironment::sensitive)) continue;
            int minY = chunk.getSectionYFromSectionIndex(i) << 4;
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        reconcile(level, cursor.set(minX + x, minY + y, minZ + z), section.getBlockState(x, y, z));
                    }
                }
            }
        }
    }

    @SubscribeEvent public static void levelUnloaded(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) PENDING_CHUNKS.remove(level);
    }

    private static void reconcile(ServerLevel level, BlockPos pos, BlockState state) {
        if (sensitive(state) && !SpaceFields.heated(level, pos)) level.setBlock(pos, coldState(state), Block.UPDATE_ALL);
    }
}
