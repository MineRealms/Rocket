package cn.minerealms.ImmersiveAstra.space;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.frontier.europa.Europa;
import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import cn.minerealms.ImmersiveAstra.dimension.SpaceDimension;
import cn.minerealms.ImmersiveAstra.environment.PlanetClimate;
import cn.minerealms.ImmersiveAstra.environment.PlanetClimate.Regime;
import net.minecraft.world.level.biome.Biome;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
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

@Mod.EventBusSubscriber(modid = IA.MODID)
public final class SpaceEnvironment {
    private static final Map<ServerLevel, LongLinkedOpenHashSet> PENDING_CHUNKS = new HashMap<>();

    private static final Map<ServerLevel, ScanProgress> ACTIVE_SCANS = new HashMap<>();
    private static final int READ_BUDGET = 8192;
    private static final int CHANGE_BUDGET = 128;

    private record ScanProgress(long chunk, int section, int cell) {}

    private SpaceEnvironment() {}

    public static boolean inSpace(Level level) {
        return SpaceDimension.SPACE_DIMENSION.equals(level.dimension()) || PlanetRegistry.weightless(level);
    }

    public static boolean offworld(Level level) {
        if (level == null || Level.OVERWORLD.equals(level.dimension())) return false;
        String namespace = level.dimension().location().getNamespace();
        return namespace.equals("gcyr") || namespace.equals("immersiveastra");
    }

    public static Biome.Precipitation precipitation(Level level, Biome.Precipitation kind) {
        return kind == Biome.Precipitation.SNOW && offworld(level) ? Biome.Precipitation.NONE : kind;
    }

    public static boolean supportsHeating(Level level) {
        return inSpace(level) || PlanetClimate.waterClimate(level) == Regime.COLD;
    }

    private static boolean thawable(BlockState state) {
        return state.is(Blocks.ICE) || state.is(Blocks.PACKED_ICE)
                || state.is(Blocks.BLUE_ICE) || state.is(Blocks.FROSTED_ICE);
    }

    public static BlockState climateState(Level level, BlockPos pos, BlockState state) {
        if (!sensitive(state) && !thawable(state)) return state;
        return climateState(level, pos, state, inSpace(level), PlanetClimate.waterClimate(level));
    }

    private static BlockState climateState(Level level, BlockPos pos, BlockState state, boolean orbit, Regime climate) {
        if (thawable(state) && climate == Regime.HOT) {
            return level.dimensionType().ultraWarm() ? Blocks.AIR.defaultBlockState() : Blocks.WATER.defaultBlockState();
        }
        boolean freezes = state.is(Blocks.WATER) && climate != Regime.HOT && (orbit || climate == Regime.COLD)
                && !Europa.inOcean(level, pos.getY());
        if (freezes && level instanceof ServerLevel server
                && cn.minerealms.ImmersiveAstra.environment.industry.Biosphere.liquid(server, pos)) return state;
        boolean vacuumSensitive = orbit && !state.is(Blocks.WATER) && sensitive(state);
        return (freezes || vacuumSensitive) && !SpaceFields.heated(level, pos) ? coldState(state) : state;
    }

    private static boolean scans(BlockState state, boolean orbit, Regime climate) {
        return orbit && sensitive(state) || climate == Regime.COLD && state.is(Blocks.WATER)
                || climate == Regime.HOT && thawable(state);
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
        if (!(level instanceof ServerLevel server) || !supportsHeating(level)) return;
        // Large fields share the bounded chunk queue with world loads. Never request an unloaded chunk.
        if (field.width() != 8) {
            var queue = PENDING_CHUNKS.computeIfAbsent(server, key -> new LongLinkedOpenHashSet());
            field.sections(key -> queue.add(ChunkPos.asLong(SectionPos.x(key), SectionPos.z(key))));
            return;
        }
        for (BlockPos pos : BlockPos.betweenClosed(field.min(), field.max())) {
            if (server.isOutsideBuildHeight(pos)) continue;
            var chunk = server.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk != null) reconcile(server, pos, chunk.getBlockState(pos), inSpace(level), PlanetClimate.waterClimate(level));
        }
    }

    @SubscribeEvent public static void chunkLoaded(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) return;
        if (inSpace(level) || offworld(level)) {
            PENDING_CHUNKS.computeIfAbsent(level, ignored -> new LongLinkedOpenHashSet()).add(chunk.getPos().toLong());
        }
    }

    @SubscribeEvent public static void levelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        ScanProgress progress = ACTIVE_SCANS.remove(level);
        if (progress == null) {
            var pending = PENDING_CHUNKS.get(level);
            if (pending == null || pending.isEmpty()) return;
            progress = new ScanProgress(pending.removeFirstLong(), 0, 0);
            if (pending.isEmpty()) PENDING_CHUNKS.remove(level);
        }
        boolean orbit = inSpace(level);
        Regime climate = PlanetClimate.waterClimate(level);
        if (!orbit && climate == Regime.TEMPERATE) return;
        var chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(progress.chunk()), ChunkPos.getZ(progress.chunk()));
        if (chunk == null) return;

        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        var cursor = new BlockPos.MutableBlockPos();
        int inspected = 0;
        int changed = 0;
        for (int index = progress.section(); index < chunk.getSectionsCount(); index++) {
            var section = chunk.getSection(index);
            int minY = chunk.getSectionYFromSectionIndex(index) << 4;
            if (climate == Regime.COLD && !orbit
                    && Europa.inOcean(level, minY + 15)) continue;
            if (!section.maybeHas(state -> scans(state, orbit, climate))) continue;
            for (int cell = index == progress.section() ? progress.cell() : 0; cell < 4096; cell++) {
                if (inspected == READ_BUDGET || changed == CHANGE_BUDGET) {
                    ACTIVE_SCANS.put(level, new ScanProgress(progress.chunk(), index, cell));
                    return;
                }
                int x = cell & 15, z = (cell >> 4) & 15, y = cell >> 8;
                var state = section.getBlockState(x, y, z);
                inspected++;
                if (scans(state, orbit, climate)
                        && reconcile(level, cursor.set(minX + x, minY + y, minZ + z), state, orbit, climate)) changed++;
            }
        }
    }

    @SubscribeEvent public static void levelUnloaded(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            PENDING_CHUNKS.remove(level);
            ACTIVE_SCANS.remove(level);
        }
    }

    private static boolean reconcile(ServerLevel level, BlockPos pos, BlockState state, boolean orbit, Regime climate) {
        BlockState next = climateState(level, pos, state, orbit, climate);
        return next != state && level.setBlock(pos, next, Block.UPDATE_ALL);
    }
}
